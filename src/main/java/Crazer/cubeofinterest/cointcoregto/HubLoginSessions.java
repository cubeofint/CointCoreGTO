package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraftforge.event.entity.player.PlayerNegotiationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/** One authenticated account per hub group. Pending logins and vanished players count too. */
final class HubLoginSessions {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:HubSessions");
    private static final String BUSY = "Этот аккаунт уже подключён к GTO. Выйдите из игры на другом клиенте.";
    private static final String UNAVAILABLE = "Не удалось подтвердить сессию GTO. Повторите вход позже.";
    static final long LOCAL_LIMIT = TimeUnit.SECONDS.toNanos(60);
    static final long RENEW_INTERVAL = TimeUnit.SECONDS.toNanos(10);
    static final long HANDOFF = TimeUnit.SECONDS.toNanos(8);
    private static final long RETRY = TimeUnit.MILLISECONDS.toNanos(500);

    private final MinecraftServer server;
    private final HubConfig.Settings settings;
    private final HubStore store;
    private final Map<Connection, Admission> entries = new ConcurrentHashMap<>();
    private final BiConsumer<UUID, HubStore.ExpertGrant> publishGrant;
    private final ScheduledExecutorService sql = worker("Coint-HubSessions");
    private final ScheduledExecutorService watchdog = worker("Coint-HubSessions-Watchdog");
    private long nextWarning;
    private long retryDatabase;
    private volatile long lastTick = System.nanoTime();
    private volatile boolean stopped;

    private static ScheduledExecutorService worker(String name) {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    private static final class Admission {
        final HubLoginStore.Key key;
        final CompletableFuture<Void> gate = new CompletableFuture<>();
        final long created = System.nanoTime();
        volatile boolean left;
        volatile long deadline;
        volatile String failure;
        // Only the SQL thread writes these. Publishing the deadline also publishes the grant.
        HubStore.ExpertGrant grant;
        long next;
        boolean attempted;
        Admission(UUID player) { key = new HubLoginStore.Key(player); }
    }

    HubLoginSessions(MinecraftServer server, ClusterConfig cluster, HubConfig.Settings settings,
                     BiConsumer<UUID, HubStore.ExpertGrant> publishGrant) {
        this.server = server;
        this.settings = settings;
        this.store = new HubStore(cluster, settings);
        this.publishGrant = publishGrant;
        sql.scheduleWithFixedDelay(this::poll, 0, 100, TimeUnit.MILLISECONDS);
        watchdog.scheduleWithFixedDelay(this::guard, 1, 1, TimeUnit.SECONDS);
        LOG.info("Single login enabled on {} in group {}", settings.node(), settings.hub());
    }

    void negotiate(PlayerNegotiationEvent event) {
        UUID player = event.getProfile() == null ? null : event.getProfile().getId();
        Connection network = event.getConnection();
        if (stopped || player == null) {
            deny(network, player == null ? "Не удалось подтвердить профиль Gravit." : UNAVAILABLE);
            return;
        }
        Admission entry = entries.computeIfAbsent(network, ignored -> new Admission(player));
        if (!entry.key.player().equals(player)) {
            deny(network, UNAVAILABLE);
            return;
        }
        event.enqueueWork(entry.gate);
    }

    static void deny(Connection network, String reason) {
        if (!network.isConnected()) return;
        Component text = Component.literal(reason);
        if (network.getPacketListener() instanceof ServerLoginPacketListenerImpl login) login.disconnect(text);
        else if (network.getPacketListener() instanceof ServerGamePacketListenerImpl play) play.disconnect(text);
        else network.disconnect(text);
    }

    boolean owns(ServerPlayer player) {
        Admission entry = entries.get(player.connection.connection);
        return entry != null && entry.key.player().equals(player.getUUID()) && entry.gate.isDone()
                && entry.failure == null && !entry.left && entry.deadline != 0 && System.nanoTime() < entry.deadline;
    }

    /** Server thread. Logout events fire before vanilla finishes saving and removing a player. */
    void tick() {
        long now = System.nanoTime();
        lastTick = now;
        entries.forEach((network, entry) -> {
            if (entry.left) return;
            if (!network.isConnected()) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.key.player());
                if (player != null && player.connection != null && player.connection.connection == network) return;
                entry.left = true;
                entry.gate.complete(null);
                return;
            }
            long deadline = entry.deadline;
            if (deadline != 0 && now >= deadline) entry.failure = UNAVAILABLE;
            if (deadline == 0 && now - entry.created > TimeUnit.SECONDS.toNanos(15)) entry.failure = UNAVAILABLE;
            if (entry.failure != null) {
                deny(network, entry.failure);
                entry.gate.complete(null);
            } else if (deadline != 0 && !entry.gate.isDone()) {
                if (entry.grant != null) publishGrant.accept(entry.key.player(), entry.grant);
                entry.gate.complete(null);
            }
        });
    }

    // Never touch world state here, even when either the SQL thread or the server thread stalls.
    private void guard() {
        long now = System.nanoTime();
        entries.forEach((network, entry) -> {
            long deadline = entry.deadline;
            if (deadline != 0 && now >= deadline && !entry.left && network.isConnected()) {
                entry.failure = UNAVAILABLE;
                network.channel().close();
            }
        });
    }

    private void poll() {
        if (entries.isEmpty() || stopped) return;
        long now = System.nanoTime();
        if (now - lastTick > RENEW_INTERVAL * 2 || (retryDatabase != 0 && now < retryDatabase)) return;
        var due = new ArrayList<Map.Entry<Connection, Admission>>();
        for (var pair : entries.entrySet()) {
            Admission entry = pair.getValue();
            if (entry.left && !entry.attempted) {
                entries.remove(pair.getKey(), entry);
            } else if (entry.left || (entry.failure == null && (entry.next == 0 || now >= entry.next))) {
                due.add(pair);
            }
        }
        if (due.isEmpty()) return;
        try (var db = store.open()) {
            for (var pair : due) {
                Admission entry = pair.getValue();
                if (entry.left) {
                    HubLoginStore.release(db, settings.hub(), entry.key);
                    entries.remove(pair.getKey(), entry);
                } else if (!stopped && entry.failure == null) {
                    try {
                        refresh(db, entry);
                    } catch (HubStore.Unavailable denied) {
                        entry.failure = denied.getMessage();
                    }
                }
            }
        } catch (SQLException | RuntimeException | LinkageError failure) {
            // A transient failure cannot extend ownership. New connections fail closed.
            retryDatabase = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            for (var pair : due) {
                Admission entry = pair.getValue();
                if (entry.deadline == 0 && entry.failure == null) entry.failure = UNAVAILABLE;
            }
            if (System.currentTimeMillis() >= nextWarning) {
                nextWarning = System.currentTimeMillis() + 30000;
                LOG.warn("Single login database unavailable on {} ({})", settings.node(), failure.getClass().getSimpleName());
            }
        }
    }

    private void refresh(java.sql.Connection db, Admission entry) throws SQLException, HubStore.Unavailable {
        long started = System.nanoTime();
        if (entry.deadline == 0) {
            entry.attempted = true;
            var claim = HubLoginStore.acquire(db, store, settings, entry.key);
            if (!claim.acquired()) {
                entry.attempted = false;
                if (started - entry.created >= HANDOFF) entry.failure = BUSY;
                else entry.next = started + RETRY;
                return;
            }
            entry.grant = claim.grant();
        } else if (started >= entry.deadline || !HubLoginStore.renew(db, settings.hub(), entry.key)
                || System.nanoTime() >= entry.deadline) {
            entry.failure = UNAVAILABLE;
            return;
        }
        entry.deadline = started + LOCAL_LIMIT;
        entry.next = started + RENEW_INTERVAL;
    }

    /** Called after player data and worlds have been saved. Serialize with in-flight acquisitions. */
    void shutdown() {
        stopped = true;
        watchdog.shutdownNow();
        for (Admission entry : entries.values()) entry.gate.complete(null);
        sql.execute(() -> {
            if (entries.isEmpty()) return;
            try (var db = store.open()) {
                for (Admission entry : entries.values()) HubLoginStore.release(db, settings.hub(), entry.key);
            } catch (SQLException | RuntimeException | LinkageError failure) {
                LOG.warn("Unable to release all GTO sessions, remaining leases will expire");
            }
        });
        sql.shutdown();
        try {
            if (!sql.awaitTermination(3, TimeUnit.SECONDS)) LOG.warn("Waiting for session cleanup timed out");
        } catch (InterruptedException stoppedWaiting) {
            Thread.currentThread().interrupt();
        }
    }
}
