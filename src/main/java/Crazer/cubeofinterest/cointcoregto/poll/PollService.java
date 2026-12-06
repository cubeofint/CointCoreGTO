package Crazer.cubeofinterest.cointcoregto.poll;

import Crazer.cubeofinterest.cointcoregto.ClusterConfig;
import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PollService {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:Polls");
    private static final long REFRESH_NS = TimeUnit.SECONDS.toNanos(5);
    private static final long MAX_AGE_NS = TimeUnit.SECONDS.toNanos(20);
    private static volatile Session session;

    private PollService() {}

    @FunctionalInterface
    interface Operation<T> {
        T run(PollStore store) throws Exception;
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        session = new Session(event.getServer(), PollConfig.storage());
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        Session old = session;
        if (old == null || old.server != event.getServer()) return;
        session = null;
        old.executor.shutdown();
        // Drain already accepted votes before shutting down; storage never runs on the tick thread.
        try {
            if (!old.executor.awaitTermination(15, TimeUnit.SECONDS)) {
                LOGGER.warn("Poll storage is still finishing queued operations during shutdown");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        Session current = session;
        if (current != null) current.nextRefresh = 0;
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        Session current = session;
        if (current != null && event.getEntity() instanceof ServerPlayer player) {
            Connection connection = player.connection.connection;
            current.offered.remove(connection);
            current.nextVote.remove(connection);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        Session current = session;
        if (event.phase != TickEvent.Phase.END || current == null || current.refreshing) return;
        long now = System.nanoTime();
        if (now < current.nextRefresh) return;
        current.nextRefresh = now + REFRESH_NS;
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer player : current.server.getPlayerList().getPlayers()) {
            if (PollNetwork.supports(player)) online.add(player.getUUID());
        }
        if (online.isEmpty()) {
            current.current = List.of();
            current.checked = Set.of();
            current.offered.clear();
            return;
        }
        current.refreshing = true;
        current.submit(store -> {
            // Count DB/queue latency against both the deadline and the client lease.
            long started = System.nanoTime();
            return new Refresh(store.snapshot(online), started);
        }, refresh -> {
            current.refreshing = false;
            current.apply(refresh, online);
        }, () -> current.refreshing = false);
    }

    static <T> void query(Operation<T> operation, Consumer<T> success, Runnable failure) {
        Session current = session;
        if (current == null) {
            failure.run();
            return;
        }
        current.submit(operation, success, failure);
    }

    static void refreshSoon() {
        Session current = session;
        if (current != null) current.nextRefresh = 0;
    }

    static void vote(ServerPlayer player, String id, int choice) {
        Session current = session;
        if (current == null || !PollNetwork.supports(player)) return;
        Connection connection = player.connection.connection;
        // A refresh or a duplicate packet must not replace a window while its answer is being saved.
        if (current.writing.contains(player.getUUID())) return;
        long now = System.nanoTime();
        PollStore.Poll poll = current.find(id);
        if (poll == null || !current.fresh(now) || poll.timeLeftMillis() <= current.elapsed(now)
                || !id.equals(current.offered.get(connection))
                || !PollEligibility.eligible(player, poll.tier())) {
            PollNetwork.reply(player, id, PollNetwork.Outcome.CLOSED);
            current.offered.remove(connection, id);
            current.nextRefresh = 0;
            current.offer(player, now);
            return;
        }
        if (choice < 0 || choice >= poll.definition().answers().size()) {
            PollNetwork.reply(player, id, PollNetwork.Outcome.RETRY);
            return;
        }
        if (now < current.nextVote.getOrDefault(connection, 0L) || !current.writing.add(player.getUUID())) return;
        current.nextVote.put(connection, now + TimeUnit.SECONDS.toNanos(1));
        current.submit(store -> store.vote(id, player.getUUID(), choice),
                saved -> current.finish(player, connection, id,
                        saved ? PollNetwork.Outcome.SAVED : PollNetwork.Outcome.CLOSED),
                () -> current.finish(player, connection, id, PollNetwork.Outcome.RETRY));
    }

    private record Refresh(List<PollStore.Snapshot> snapshots, long startedAt) {}

    private static final class Session {
        final MinecraftServer server;
        final Path file;
        final PollConfig.Storage mode;
        final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(128), runnable -> {
                    Thread thread = new Thread(runnable, "CointCoreGTO-Polls");
                    thread.setDaemon(true);
                    return thread;
                });
        final Map<Connection, String> offered = new HashMap<>();
        final Map<Connection, Long> nextVote = new HashMap<>();
        final Set<UUID> writing = new HashSet<>();
        // A refresh may have started before the durable vote was acknowledged. Do not offer it again.
        final Map<UUID, Set<String>> acknowledged = new HashMap<>();
        PollStore store; // Accessed only by the storage executor.
        List<PollStore.Snapshot> current = List.of();
        Set<UUID> checked = Set.of();
        long nextRefresh, confirmedAt, nextErrorLog;
        boolean refreshing;

        Session(MinecraftServer server, PollConfig.Storage mode) {
            this.server = server;
            this.mode = mode;
            this.file = server.getWorldPath(LevelResource.ROOT).resolve("data/cointcoregto-polls.json");
        }

        private PollStore store() throws Exception {
            if (store == null) {
                boolean mysql = mode == PollConfig.Storage.MYSQL;
                ClusterConfig cluster = null;
                if (mode != PollConfig.Storage.LOCAL) {
                    cluster = ClusterConfig.load();
                    if (mode == PollConfig.Storage.AUTO) mysql = cluster.enabled();
                }
                store = mysql ? new MysqlPollStore(cluster) : new LocalPollStore(file);
                LOGGER.info("Poll storage: {}", mysql ? "shared MySQL" : "local world file");
            }
            return store;
        }

        <T> void submit(Operation<T> operation, Consumer<T> success, Runnable failure) {
            try {
                executor.execute(() -> {
                    try {
                        T result = operation.run(store());
                        callback(() -> success.accept(result));
                    } catch (Exception error) {
                        long now = System.nanoTime();
                        if (now >= nextErrorLog) {
                            nextErrorLog = now + TimeUnit.SECONDS.toNanos(60);
                            LOGGER.warn("Poll storage operation failed; votes will not fall back to another backend", error);
                        }
                        callback(failure);
                    }
                });
            } catch (RejectedExecutionException full) {
                failure.run();
            }
        }

        private void callback(Runnable callback) {
            if (session != this) return;
            server.execute(() -> {
                if (session == this) callback.run();
            });
        }

        void apply(Refresh refresh, Set<UUID> checked) {
            long now = System.nanoTime();
            confirmedAt = refresh.startedAt;
            this.checked = Set.copyOf(checked);
            current = fresh(now) ? refresh.snapshots.stream()
                    .filter(snapshot -> snapshot.poll().timeLeftMillis() > elapsed(now)).toList() : List.of();
            acknowledged.entrySet().removeIf(entry -> {
                if (server.getPlayerList().getPlayer(entry.getKey()) == null && !writing.contains(entry.getKey())) return true;
                entry.getValue().removeIf(id -> current.stream().noneMatch(snapshot ->
                        snapshot.poll().definition().id().equals(id) && !snapshot.voted().contains(entry.getKey())));
                return entry.getValue().isEmpty();
            });
            Set<Connection> connected = new HashSet<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!PollNetwork.supports(player)) continue;
                connected.add(player.connection.connection);
                offer(player, now);
            }
            offered.keySet().retainAll(connected);
            nextVote.keySet().retainAll(connected);
        }

        boolean fresh(long now) {
            return now - confirmedAt < MAX_AGE_NS;
        }

        long elapsed(long now) {
            return Math.max(0, TimeUnit.NANOSECONDS.toMillis(now - confirmedAt));
        }

        PollStore.Poll find(String id) {
            if (id == null) return null;
            for (PollStore.Snapshot snapshot : current)
                if (id.equals(snapshot.poll().definition().id())) return snapshot.poll();
            return null;
        }

        void offer(ServerPlayer player, long now) {
            Connection connection = player.connection.connection;
            String previous = offered.get(connection);
            if (writing.contains(player.getUUID())) {
                // Keep the saving screen until the write acknowledgement; never jump to another poll.
                PollStore.Poll pending = find(previous);
                if (pending != null && fresh(now) && pending.timeLeftMillis() > elapsed(now))
                    PollNetwork.prompt(player, pending.definition(), pending.timeLeftMillis() - elapsed(now));
                return;
            }
            PollStore.Poll next = fresh(now) && checked.contains(player.getUUID())
                    ? PollQueue.next(current, player.getUUID(), previous,
                            acknowledged.getOrDefault(player.getUUID(), Set.of()), elapsed(now),
                            poll -> PollEligibility.eligible(player, poll.tier())) : null;
            if (previous != null && (next == null || !previous.equals(next.definition().id()))) {
                offered.remove(connection);
                nextVote.remove(connection);
                PollNetwork.reply(player, previous, PollNetwork.Outcome.CLOSED);
            }
            if (next != null) {
                PollNetwork.prompt(player, next.definition(), next.timeLeftMillis() - elapsed(now));
                offered.put(connection, next.definition().id());
            }
        }

        void finish(ServerPlayer player, Connection connection, String id, PollNetwork.Outcome outcome) {
            writing.remove(player.getUUID());
            if (outcome == PollNetwork.Outcome.SAVED)
                acknowledged.computeIfAbsent(player.getUUID(), ignored -> new HashSet<>()).add(id);
            else if (outcome == PollNetwork.Outcome.CLOSED)
                current = current.stream().filter(snapshot -> !id.equals(snapshot.poll().definition().id())).toList();
            nextRefresh = 0;
            if (outcome != PollNetwork.Outcome.RETRY) {
                offered.remove(connection, id);
                // The next question can be answered immediately, without throttling a legitimate fast vote.
                nextVote.remove(connection);
            }
            if (server.getPlayerList().getPlayer(player.getUUID()) == player
                    && player.connection.connection == connection && PollNetwork.supports(player)) {
                PollNetwork.reply(player, id, outcome);
                if (outcome != PollNetwork.Outcome.RETRY) offer(player, System.nanoTime());
            }
        }
    }
}
