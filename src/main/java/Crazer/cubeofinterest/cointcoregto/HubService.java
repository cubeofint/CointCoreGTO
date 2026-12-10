package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.Phase;
import Crazer.cubeofinterest.cointcoregto.mixin.HubStoredUserEntryAccessor;
import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerNegotiationEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubService {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:Hub");
    private static final Pattern ADDRESS = Pattern.compile("[a-zA-Z0-9._:%\\[\\]-]{1,255}");
    private static final Pattern PLAYER_NAME = Pattern.compile("[a-zA-Z0-9_]{1,16}");
    private static final long HEARTBEAT_MS = 5_000;
    private static final long ACCESS_REFRESH_MS = 20_000;
    private static final long EVACUATION_RETRY_MS = 2_000;
    private static final long REDIRECT_GRACE_MS = 3_000;
    private static volatile Session running;

    private HubService() {}

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (HubConfig.hubId().isEmpty()) return;
        try {
            ClusterConfig cluster = ClusterConfig.load();
            HubConfig.Settings settings = HubConfig.read(cluster);
            if (!validAddress(settings.address())) {
                LOGGER.error("Hub has an invalid redirect_address for node {}", settings.node());
                return;
            }
            running = new Session(event.getServer(), new HubStore(cluster, settings), settings);
            LOGGER.info("Hub routes started for node {} in group {}", settings.node(), settings.hub());
        } catch (Exception failure) {
            LOGGER.error("Unable to start Hub routes", failure);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        Session session = session(event.getServer());
        if (session == null) return;
        running = null;
        session.executor.getQueue().clear();
        session.executor.execute(() -> {
            try {
                session.store.offline();
            } catch (Exception failure) {
                LOGGER.warn("Could not publish that Hub node {} stopped", session.settings.node(), failure);
            }
        });
        session.executor.shutdown();
        try {
            session.executor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @SubscribeEvent
    public static void negotiate(PlayerNegotiationEvent event) {
        Session session = running;
        if (session == null) {
            if (HubConfig.requireHubEntry()) event.getConnection().disconnect(Component.literal("Вход в GTO пока недоступен."));
            return;
        }
        if (session.settings.lobby() || (!session.settings.requireHubEntry() && !session.settings.expertNode(session.settings.node()))) return;

        UUID player = event.getProfile().getId();
        if (player == null) {
            event.getConnection().disconnect(Component.literal("Не удалось подтвердить профиль Gravit."));
            return;
        }
        var checking = new CompletableFuture<Void>();
        event.enqueueWork(checking);
        session.submit(() -> {
            session.store.checkAdmission(player);
            return null;
        }, ignored -> checking.complete(null), error -> {
            event.getConnection().disconnect(Component.literal(error instanceof HubStore.Unavailable
                    ? error.getMessage() : "Проверка доступа временно недоступна."));
            checking.complete(null);
        });
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = session(player.server);
        if (session == null) return;
        HubNetwork.availability(player);
        if (session.settings.lobby()) {
            session.nextRefresh = 0;
            player.sendSystemMessage(Component.literal("Вы на хабе. Нажмите M или откройте список серверов командой ")
                    .append(command("/cointserver")));
        } else {
            UUID uuid = player.getUUID();
            session.submit(() -> {
                session.store.arrived(uuid);
                return null;
            }, ignored -> {}, ignored -> {});
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = session(player.server);
        if (session == null) return;
        session.requesting.remove(player.getUUID(), player);
        session.profiles.remove(player.getUUID());
        session.evacuees.computeIfPresent(player.getUUID(), (id, departure) -> departure.player() == player ? null : departure);
        session.notified.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Session session = session(event.getServer());
        if (session == null || session.refreshing) return;
        long now = System.currentTimeMillis();
        if (now < session.nextRefresh) return;
        session.nextRefresh = now + HEARTBEAT_MS;
        session.refreshing = true;
        Set<UUID> players = new HashSet<>();
        if (session.settings.lobby()) {
            for (ServerPlayer player : session.server.getPlayerList().getPlayers()) players.add(player.getUUID());
        }
        HubStore.Status status = session.status(session.restartAt > 0 ? Phase.RESTARTING : Phase.ONLINE);
        session.submit(() -> {
            session.store.heartbeat(status);
            return players.isEmpty() ? null : session.store.view(players);
        }, view -> {
            session.refreshing = false;
            session.refreshExpertAccess(now);
            if (!session.historyStarted && !session.settings.lobby() && ModList.get().isLoaded("ftbteams")) {
                session.historyStarted = true;
                HubTeamHistory.start(session.server);
            }
            if (view != null) session.notifyReturns(view);
        }, error -> session.refreshing = false);
    }

    public static boolean enabled(MinecraftServer server) {
        return session(server) != null;
    }

    public static boolean isLobby(MinecraftServer server) {
        Session session = session(server);
        return session != null && session.settings.lobby();
    }

    private static Session session(MinecraftServer server) {
        Session session = running;
        return session != null && session.server == server ? session : null;
    }

    /** Called by the existing restart scheduler. Only the lobby route is used for evacuation. */
    static boolean prepareRestart(MinecraftServer server, long target, int kickSeconds) {
        Session session = session(server);
        if (session == null || session.settings.lobby()) return false;
        long now = System.currentTimeMillis();
        int leadSeconds = Math.max(session.settings.evacuationSeconds(), kickSeconds + 8);
        long restartAt = target > 0 && target - now <= leadSeconds * 1000L ? target : 0;
        if (session.restartAt != restartAt) {
            session.restartAt = restartAt;
            session.evacuees.clear();
            session.nextRefresh = 0;
            session.nextEvacuation = 0;
        }
        if (restartAt - now <= 2_000) return false;
        if (session.evacuating) return true;
        if (now >= session.nextEvacuation) {
            session.nextEvacuation = now + EVACUATION_RETRY_MS;
            session.evacuate(restartAt);
        }
        return session.evacuating || session.evacuees.values().stream()
                .anyMatch(departure -> now - departure.sentAt() < REDIRECT_GRACE_MS);
    }

    public static int open(ServerPlayer player) {
        Session session = session(player.server);
        if (session == null) return unavailable(player, "Хаб на этом сервере ещё не настроен.");
        if (!session.begin(player)) return 0;
        UUID uuid = player.getUUID();
        boolean lobby = session.settings.lobby();
        String profile = session.profiles.getOrDefault(uuid, "");
        session.submit(() -> session.store.view(Set.of(uuid)), view -> {
            if (!session.finish(player)) return;
            String home = lobby ? HubStore.profileDestination(session.settings, view.homes().get(uuid), profile) : session.settings.node();
            String destination = lobby ? home : session.settings.hub();
            List<HubNetwork.Entry> entries = new ArrayList<>();
            for (HubStore.Node node : view.nodes()) {
                if (session.settings.expertNode(node.id()) && !view.expertAccess().contains(uuid)) continue;
                boolean otherProfile = lobby && !node.id().equals(destination)
                        && (node.id().equals(session.settings.defaultGame()) || session.settings.expertNode(node.id()));
                entries.add(new HubNetwork.Entry(node.id(), node.name(), node.players(), node.phase(),
                        node.id().equals(session.settings.node()), node.id().equals(home), node.id().equals(destination),
                        node.slots(), node.tps10(), otherProfile));
            }
            entries.sort(Comparator.comparingInt(entry -> entry.id().equals(session.settings.defaultGame()) ? 0
                    : session.settings.expertNode(entry.id()) ? 1 : entry.id().equals(session.settings.hub()) ? 3 : 2));
            if (HubNetwork.supports(player)) HubNetwork.open(player, entries, !lobby);
            else {
                for (HubNetwork.Entry entry : entries) {
                    Component name = Component.literal(entry.name() + " (" + entry.id() + ") — " + entry.phase());
                    player.sendSystemMessage(entry.available()
                            ? Component.empty().append(name).append(" ").append(command("/cointserver " + entry.id()))
                            : name);
                }
            }
        }, error -> session.report(player, error));
        return 1;
    }

    static void menuRequest(ServerPlayer player, String id, String profile) {
        profileSelected(player, profile);
        if (id.isEmpty()) open(player);
        else go(player, id);
    }

    static void profileSelected(ServerPlayer player, String profile) {
        Session session = session(player.server);
        if (session == null) return;
        String chosen = HubConfig.normalize(profile);
        if (!chosen.isEmpty() && (session.settings.defaultGame().equals(chosen) || session.settings.expertNode(chosen))) {
            session.profiles.put(player.getUUID(), chosen);
        }
    }

    static void history(ServerPlayer player, String profile, long before, int request) {
        Session session = session(player.server);
        if (session == null || !session.begin(player)) return;
        UUID uuid = player.getUUID();
        String chosen = profile.isEmpty() ? session.profiles.getOrDefault(uuid, "") : HubConfig.normalize(profile);
        session.submit(() -> session.store.history(uuid, chosen, before), page -> {
            if (session.finish(player)) HubNetwork.history(player, request, page);
        }, error -> {
            if (session.finish(player))
                HubNetwork.history(player, request, new HubNetwork.HistoryPage("", false, List.of(), true));
        });
    }

    static void saveHistory(MinecraftServer server, List<HubTeamHistoryStore.Change> changes, boolean initial) {
        Session session = session(server);
        if (session == null || session.settings.lobby()) return;
        session.submit(() -> {
            session.store.saveHistory(changes, initial);
            return null;
        }, ignored -> {}, ignored -> {});
    }

    static int go(ServerPlayer player, String requested) {
        Session session = session(player.server);
        if (session == null) return unavailable(player, "Хаб на этом сервере ещё не настроен.");
        if (requested.isEmpty() && session.settings.lobby()) return open(player);
        String id = requested.isEmpty() ? session.settings.hub() : HubConfig.normalize(requested);
        if (!HubConfig.validId(id)) return unavailable(player, "Некорректный ID сервера.");
        boolean returnHome = session.settings.lobby() && "home".equals(id);
        if (!returnHome && id.equals(session.settings.node())) return unavailable(player, "Вы уже на этом сервере.");
        if (!session.settings.lobby() && !id.equals(session.settings.hub()))
            return unavailable(player, "С игрового сервера можно перейти на хаб командой /hub.");
        if (!canTransfer(player)) return unavailable(player, "Обновите клиент через лаунчер для перехода между серверами.");
        if (ClusterTransferGuard.isLocked(player) || !session.begin(player)) return 0;
        UUID uuid = player.getUUID();
        HubStore.Status status = session.status(session.restartAt > 0 ? Phase.RESTARTING : Phase.ONLINE);
        String profile = session.profiles.getOrDefault(uuid, "");
        session.submit(() -> session.settings.lobby() ? session.store.fromHub(uuid, id, profile)
                : session.store.toHub(Set.of(uuid), status), target -> {
            if (session.finish(player)) send(player, target);
        }, error -> session.report(player, error));
        return 1;
    }

    private static boolean hasRedirect(MinecraftServer server) {
        return server.getCommands().getDispatcher().getRoot().getChild("redirect") != null;
    }

    private static boolean canTransfer(ServerPlayer player) {
        return HubNetwork.supportsTransfer(player) || hasRedirect(player.server);
    }

    private static boolean validAddress(String address) {
        return address != null && ADDRESS.matcher(address).matches();
    }

    private static boolean send(ServerPlayer player, HubStore.Node destination) {
        if (!canTransfer(player) || !validAddress(destination.address())) {
            unavailable(player, "Переход не настроен для сервера " + destination.id() + ".");
            return false;
        }
        if (!ClusterTransferGuard.lock(player, 8, "Переход на " + destination.name())) return false;
        try {
            player.sendSystemMessage(Component.literal("Переходим на " + destination.name() + "…"));
            if (HubNetwork.supportsTransfer(player)) {
                HubNetwork.transfer(player, destination.name(), destination.address());
            } else {
                // Older clients may already use Server Redirect for this hub.
                String name = player.getGameProfile().getName();
                if (!PLAYER_NAME.matcher(name).matches()) {
                    ClusterTransferGuard.unlock(player);
                    unavailable(player, "Не удалось определить имя игрока для перехода.");
                    return false;
                }
                player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(),
                        "redirect " + name + " " + destination.address());
            }
            return true;
        } catch (RuntimeException error) {
            ClusterTransferGuard.unlock(player);
            LOGGER.warn("Redirect to node {} failed", destination.id(), error);
            unavailable(player, "Переход не выполнен. Попробуйте ещё раз.");
            return false;
        }
    }

    private static Component command(String text) {
        return Component.literal(text).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, text)));
    }

    private static int unavailable(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.RED));
        return 0;
    }

    @FunctionalInterface
    private interface Query<T> {
        T run() throws Exception;
    }

    private record Departure(ServerPlayer player, long sentAt) {}

    private static final class Session {
        final MinecraftServer server;
        final HubStore store;
        final HubConfig.Settings settings;
        final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(128), runnable -> {
                    Thread thread = new Thread(runnable, "CointCoreGTO-Hub");
                    thread.setDaemon(true);
                    return thread;
                });
        final Map<UUID, ServerPlayer> requesting = new HashMap<>();
        final Map<UUID, String> profiles = new HashMap<>();
        final Map<UUID, Departure> evacuees = new HashMap<>();
        final Set<UUID> notified = new HashSet<>();
        long nextRefresh, nextEvacuation, restartAt, nextAccessRefresh;
        long nextErrorLog;
        boolean refreshing, evacuating, readingAccess, historyStarted;

        Session(MinecraftServer server, HubStore store, HubConfig.Settings settings) {
            this.server = server;
            this.store = store;
            this.settings = settings;
        }

        HubStore.Status status(Phase phase) {
            var players = server.getPlayerList();
            int tps10 = Math.round(10000 / Math.max(50, server.getAverageTickTime()));
            return new HubStore.Status(phase, players.getPlayerCount(), players.getMaxPlayers(), tps10);
        }

        void refreshExpertAccess(long now) {
            if (!settings.publishesExpertAccess() || readingAccess || now < nextAccessRefresh) return;
            nextAccessRefresh = now + ACCESS_REFRESH_MS;
            Set<UUID> operators = new HashSet<>();
            for (var entry : server.getPlayerList().getOps().getEntries()) {
                if (entry.getLevel() >= 3 && entry instanceof HubStoredUserEntryAccessor accessor
                        && accessor.coint$getUser() instanceof GameProfile profile && profile.getId() != null) {
                    operators.add(profile.getId());
                }
            }
            try {
                readingAccess = true;
                HubExpertAccess.collect(operators, settings.adminGroups()).orTimeout(12, TimeUnit.SECONDS).whenComplete((access, error) ->
                        callback(() -> {
                            if (error != null) {
                                readingAccess = false;
                                LOGGER.warn("Could not read Expert entitlements from LuckPerms", error);
                                return;
                            }
                            submit(() -> {
                                store.publishExpertAccess(access);
                                return null;
                            }, ignored -> readingAccess = false, ignored -> readingAccess = false);
                        }));
            } catch (RuntimeException | LinkageError unavailable) {
                readingAccess = false;
                LOGGER.warn("Expert authority requires LuckPerms on node {}", settings.node(), unavailable);
            }
        }

        boolean online(ServerPlayer player) {
            return server.getPlayerList().getPlayer(player.getUUID()) == player && player.connection.connection.isConnected();
        }

        boolean begin(ServerPlayer player) {
            return online(player) && requesting.putIfAbsent(player.getUUID(), player) == null;
        }

        boolean finish(ServerPlayer player) {
            return requesting.remove(player.getUUID(), player) && online(player);
        }

        void report(ServerPlayer player, Exception error) {
            if (!finish(player)) return;
            unavailable(player, error instanceof HubStore.Unavailable ? error.getMessage() : "Список серверов сейчас недоступен.");
        }

        <T> void submit(Query<T> query, Consumer<T> success, Consumer<Exception> failure) {
            try {
                executor.execute(() -> {
                    try {
                        T result = query.run();
                        callback(() -> success.accept(result));
                    } catch (Exception error) {
                        long now = System.currentTimeMillis();
                        if (!(error instanceof HubStore.Unavailable) && now >= nextErrorLog) {
                            nextErrorLog = now + 60_000;
                            LOGGER.warn("Hub operation failed for node {}", settings.node(), error);
                        }
                        callback(() -> failure.accept(error));
                    }
                });
            } catch (RejectedExecutionException full) {
                failure.accept(full);
            }
        }

        private void callback(Runnable task) {
            if (running == this) server.execute(() -> {
                if (running == this) task.run();
            });
        }

        void notifyReturns(HubStore.View view) {
            Set<String> ready = new HashSet<>();
            view.nodes().stream().filter(node -> node.phase() == Phase.ONLINE).forEach(node -> ready.add(node.id()));
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                HubStore.Home home = view.homes().get(player.getUUID());
                if (home == null || !home.waiting() || !ready.contains(home.node())
                        || !home.node().equals(profiles.getOrDefault(player.getUUID(), home.node()))
                        || (settings.expertNode(home.node()) && !view.expertAccess().contains(player.getUUID()))) {
                    notified.remove(player.getUUID());
                } else if (notified.add(player.getUUID())) {
                    player.sendSystemMessage(Component.literal("Сервер " + home.node() + " снова доступен. ")
                            .append(command("/cointserver home")));
                }
            }
        }

        void evacuate(long targetTime) {
            Map<UUID, ServerPlayer> batch = new HashMap<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID uuid = player.getUUID();
                if (!evacuees.containsKey(uuid) && !requesting.containsKey(uuid) && !ClusterTransferGuard.isLocked(player)
                        && canTransfer(player))
                    batch.put(uuid, player);
            }
            if (batch.isEmpty()) return;
            HubStore.Status status = status(Phase.RESTARTING);
            evacuating = true;
            submit(() -> store.toHub(batch.keySet(), status), destination -> {
                evacuating = false;
                long sentAt = System.currentTimeMillis();
                if (targetTime != restartAt || targetTime - sentAt <= 2_000) return;
                batch.forEach((id, player) -> {
                    if (online(player) && send(player, destination)) evacuees.put(id, new Departure(player, sentAt));
                });
            }, failure -> evacuating = false);
        }
    }
}
