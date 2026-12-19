package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.Phase;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerNegotiationEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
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
    private static final long SHOP_REWARDS_REFRESH_MS = 15_000;
    private static final long EVACUATION_RETRY_MS = 2_000;
    private static final long REDIRECT_GRACE_MS = 3_000;
    private static volatile Session running;
    private static volatile HubLoginSessions logins;

    private HubService() {}

    public static boolean hasPurchasedCosmetic(ServerPlayer player, String id) {
        Session session = session(player.server);
        return session != null && !HubWardrobeGame.checkingNativeCatalog()
                && session.shopRewards.has(player.getUUID(), "c:" + id, System.currentTimeMillis());
    }

    public static boolean hasPurchasedBattlepass(ServerPlayer player) {
        Session session = session(player.server);
        return session != null && session.battlepassKey != null
                && session.shopRewards.has(player.getUUID(), session.battlepassKey, System.currentTimeMillis());
    }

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
            Session session = new Session(event.getServer(), new HubStore(cluster, settings), settings);
            logins = new HubLoginSessions(event.getServer(), cluster, settings,
                    (uuid, grant) -> session.expertWhitelist.put(uuid, grant));
            running = session;
            LOGGER.info("Hub routes started for node {} in group {}", settings.node(), settings.hub());
            HubChat.start(event.getServer(), cluster, settings);
        } catch (Exception failure) {
            LOGGER.error("Unable to start Hub routes", failure);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        HubChat.stop(event.getServer());
        Session session = session(event.getServer());
        if (session == null) return;
        Map<UUID, String> cosmetics = session.captureCosmetics(session.server.getPlayerList().getPlayers(), false);
        running = null;
        session.executor.getQueue().clear();
        session.executor.execute(() -> {
            try {
                session.store.offline();
            } catch (Exception | LinkageError failure) {
                LOGGER.warn("Could not publish that Hub node {} stopped", session.settings.node(), failure);
            }
            try {
                session.store.publishCosmetics(cosmetics);
            } catch (Exception | LinkageError failure) {
                LOGGER.warn("Could not save final Hub cosmetics on node {}", session.settings.node(), failure);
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
    public static void stopped(ServerStoppedEvent event) {
        HubLoginSessions sessions = logins;
        logins = null;
        if (sessions != null) sessions.shutdown();
    }

    @SubscribeEvent
    public static void negotiate(PlayerNegotiationEvent event) {
        HubLoginSessions sessions = logins;
        if (running != null && sessions != null) sessions.negotiate(event);
        else if (!HubConfig.hubId().isEmpty() || HubConfig.requireHubEntry()) {
            HubLoginSessions.deny(event.getConnection(), "Вход в GTO пока недоступен.");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void loginTick(TickEvent.ServerTickEvent event) {
        HubLoginSessions sessions = logins;
        if (event.phase == TickEvent.Phase.START && sessions != null) sessions.tick();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = session(player.server);
        if (session == null) return;
        if (logins == null || !logins.owns(player)) {
            player.connection.disconnect(Component.literal("Не удалось подтвердить сессию GTO. Повторите вход."));
            return;
        }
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
            session.restoreWardrobe(player);
        }
    }

    @SubscribeEvent
    public static void playerSaved(PlayerEvent.SaveToFile event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = session(player.server);
        if (session != null && session.cases != null) session.cases.saved(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = session(player.server);
        if (session == null) return;
        session.publishCosmetics(session.captureCosmetics(List.of(player), true));
        session.publishWardrobes(List.of(player));
        session.forgetCosmetics(player.getUUID());
        session.requesting.remove(player.getUUID(), player);
        session.profiles.remove(player.getUUID());
        session.evacuees.computeIfPresent(player.getUUID(), (id, departure) -> departure.player() == player ? null : departure);
        session.notified.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void startTrackingCosmetics(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer) || !(event.getTarget() instanceof ServerPlayer player)) return;
        Session session = session(viewer.server);
        if (session != null) session.watchCosmetics(viewer, player.getUUID());
    }

    @SubscribeEvent
    public static void stopTrackingCosmetics(PlayerEvent.StopTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer) || !(event.getTarget() instanceof ServerPlayer player)) return;
        Session session = session(viewer.server);
        if (session != null) session.unwatchCosmetics(viewer, player.getUUID());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Session session = session(event.getServer());
        HubPrivateChat chat = HubChat.direct(event.getServer());
        if (chat != null) chat.expire();
        HubInvView.expire(event.getServer());
        if (session == null || session.refreshing) return;
        long now = System.currentTimeMillis();
        if (now < session.nextRefresh) return;
        session.nextRefresh = now + HEARTBEAT_MS;
        session.refreshing = true;
        session.publishCosmetics(session.captureCosmetics(session.server.getPlayerList().getPlayers(), true));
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
            session.refreshShopRewards(now);
            HubRoster.Node local = HubRoster.capture(session.settings, status.slots(), session.server.getPlayerList().getPlayers());
            session.submit(() -> session.store.exchangeRoster(local), roster -> {
                if (session.settings.lobby()) {
                    session.menuSnapshot = roster.menuSnapshot(now);
                    session.discordRoster = new HubDiscordFeed.Snapshot(roster, now);
                }
                if (chat != null) chat.update(roster);
                // Attach the live lobby clock only after the SQL exchange. Never persist board state.
                var outgoing = session.settings.lobby() && !session.server.getPlayerList().getPlayers().isEmpty()
                        && HubOrbitLift.station(session.server.overworld())
                        ? new HubRoster(roster.nodes(), HubArrival.capture(HubReactor.get(session.server))) : roster;
                for (ServerPlayer viewer : session.server.getPlayerList().getPlayers()) HubNetwork.roster(viewer, outgoing);
            }, error -> {});
            if (!session.settings.expert().isEmpty()) {
                session.submit(session.store::expertWhitelist, allowed -> {
                    session.expertWhitelist = new ConcurrentHashMap<>(allowed);
                }, error -> {});
            }
            if (!session.historyStarted && !session.settings.lobby() && ModList.get().isLoaded("ftbteams")) {
                session.historyStarted = true;
                HubTeamHistory.start(session.server);
            }
            if (view != null) {
                session.notifyReturns(view);
                session.refreshCosmetics(view);
            }
        }, error -> session.refreshing = false);
    }

    static HubDiscordFeed.Online discordStatus(MinecraftServer server) {
        Session s = session(server);
        if (s == null || !s.settings.lobby()) return HubDiscordFeed.WAITING;
        return HubDiscordFeed.online(s.discordRoster, System.currentTimeMillis(),
                s.settings.defaultGame(), s.settings.expert(), s.settings.hub());
    }

    public static String menuStatus(MinecraftServer server) {
        Session session = session(server);
        HubRoster.MenuSnapshot snapshot = session == null ? null : session.menuSnapshot;
        return snapshot == null ? null : snapshot.marker(System.currentTimeMillis());
    }

    public static List<String> menuReactorMarkers(MinecraftServer server) {
        if (!isLobby(server)) return List.of();
        HubReactor reactor = HubReactor.get(server);
        if (reactor == null || !reactor.fresh()) return List.of();
        HubReactorPlan plan = reactor.progress();
        if (plan == null) return List.of();
        String build = reactor.menu.marker(plan.run);
        return build == null ? List.of(plan.menuMarker()) : List.of(plan.menuMarker(), build);
    }

    public static boolean enabled(MinecraftServer server) {
        return session(server) != null;
    }

    public static boolean isLobby(MinecraftServer server) {
        Session session = session(server);
        return session != null && session.settings.lobby();
    }

    public static boolean hasEvents(ServerPlayer player) {
        return session(player.server) != null && hasEvents(player.getUUID());
    }

    public static boolean hasEvents(UUID player) {
        Session session = running;
        if (session == null) return false;
        HubConfig.Settings settings = session.settings;
        if (!settings.lobby() && !settings.node().equals(settings.defaultGame()) && !settings.expertNode(settings.node())) {
            return false;
        }
        HubStore.ExpertGrant grant = session.expertWhitelist.get(player);
        return grant != null && grant.eventsAt(System.currentTimeMillis());
    }

    public static boolean hasExpertWhitelist(MinecraftServer server, UUID player) {
        HubStore.ExpertGrant grant = expertGrant(server, player);
        return grant != null && grant.expiresMs() > System.currentTimeMillis();
    }

    static boolean hasExpertReservedSlot(MinecraftServer server, UUID player) {
        HubStore.ExpertGrant grant = expertGrant(server, player);
        return grant != null && Math.min(grant.expiresMs(), grant.reservedUntilMs()) > System.currentTimeMillis();
    }

    private static HubStore.ExpertGrant expertGrant(MinecraftServer server, UUID player) {
        Session session = session(server);
        return session != null && session.settings.expertNode(session.settings.node()) ? session.expertWhitelist.get(player) : null;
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
            List<HubNetwork.Entry> entries = directoryEntries(session.settings, view, uuid, profile);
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

    static List<HubNetwork.Entry> directoryEntries(HubConfig.Settings settings, HubStore.View view, UUID player, String profile) {
        boolean lobby = settings.lobby();
        String home = lobby ? HubStore.profileDestination(settings, view.homes().get(player), profile) : settings.node();
        String destination = lobby ? home : settings.hub();
        boolean expertAllowed = view.expertAccess().contains(player);
        List<HubNetwork.Entry> entries = new ArrayList<>();
        for (HubStore.Node node : view.nodes()) {
            String id = node.id();
            boolean expert = settings.expertNode(id);
            boolean ownDestination = id.equals(destination);
            boolean otherProfile = lobby && !ownDestination && (id.equals(settings.defaultGame()) || expert);
            boolean route = ownDestination && (!expert || expertAllowed);
            entries.add(new HubNetwork.Entry(id, node.name(), node.players(), node.phase(), id.equals(settings.node()),
                    id.equals(home), route, node.slots(), node.tps10(), otherProfile));
        }
        entries.sort(Comparator.comparingInt(entry -> entry.id().equals(settings.defaultGame()) ? 0
                : settings.expertNode(entry.id()) ? 1 : entry.id().equals(settings.hub()) ? 3 : 2));
        return entries;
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
            String previous = session.profiles.put(player.getUUID(), chosen);
            if (session.settings.lobby() && session.settings.syncCosmetics() && !chosen.equals(previous)) session.nextRefresh = 0;
        }
    }

    static void wardrobe(ServerPlayer player, HubWardrobeNetwork.Request request) {
        Session session = session(player.server);
        if (session == null || !session.settings.lobby() || !session.online(player)) return;
        boolean open = request.action() == HubWardrobeNetwork.Action.OPEN;
        if (!session.settings.syncCosmetics()) {
            if (open) HubWardrobeNetwork.send(player, HubWardrobeNetwork.Reply.error(true, "Гардероб на этом хабе пока недоступен."));
            return;
        }
        UUID uuid = player.getUUID();
        String profile = session.profiles.getOrDefault(uuid, "");
        HubRewardAccess.Snapshot rewards = session.shopRewards;
        session.submit(() -> session.store.wardrobe(uuid, profile, request, rewards), response -> {
            if (!session.online(player) || !profile.equals(session.profiles.getOrDefault(uuid, ""))) return;
            if (response == null) {
                HubWardrobeNetwork.send(player, HubWardrobeNetwork.Reply.menu(open, HubWardrobe.Catalog.EMPTY));
                if (open) HubWardrobeNetwork.send(player, HubWardrobeNetwork.Reply.error(false,
                        "Коллекция загрузится после первого входа на игровой сервер этого профиля."));
                return;
            }
            session.displayCosmetics(player, response.look());
            if (open || request.action() == HubWardrobeNetwork.Action.REFRESH) {
                HubWardrobeNetwork.send(player, HubWardrobeNetwork.Reply.menu(open, response.catalog()));
            }
        }, error -> {
            if (!session.online(player) || !profile.equals(session.profiles.getOrDefault(uuid, ""))) return;
            String message = error instanceof HubStore.Unavailable ? error.getMessage() : "Гардероб временно недоступен. Попробуйте ещё раз.";
            HubWardrobeNetwork.send(player, HubWardrobeNetwork.Reply.error(open, message));
        });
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

    static boolean canBoard(ServerPlayer player, HubOrbitLift pad) {
        Session session = session(player.server);
        if (session == null || !session.settings.lobby()) return false;
        String node = pad.destination(session.settings);
        String profile = session.profiles.getOrDefault(player.getUUID(), "");
        if (node.isEmpty()) {
            unavailable(player, "Лифт " + pad.title + " ещё не подключён к серверу.");
            return false;
        }
        if (!profile.isEmpty() && !profile.equals(node)) {
            unavailable(player, "Для этого лифта запустите профиль GTO " + pad.title + " в лаунчере.");
            return false;
        }
        if (session.requesting.containsKey(player.getUUID())) {
            unavailable(player, "Дождитесь ответа хаба и снова войдите в лифт.");
            return false;
        }
        return true;
    }

    static void depart(ServerPlayer player, HubOrbitLift pad) {
        // The normal route rechecks the profile, Expert grant, current node status and transfer lock.
        if (canBoard(player, pad)) go(player, pad.destination(session(player.server).settings));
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
        session.publishCosmetics(session.captureCosmetics(List.of(player), true));
        session.publishWardrobes(List.of(player));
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
        volatile HubRoster.MenuSnapshot menuSnapshot;
        volatile HubDiscordFeed.Snapshot discordRoster;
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
        final Map<UUID, String> publishedCosmetics = new HashMap<>();
        final Map<UUID, String> displayedCosmetics = new HashMap<>();
        final Map<UUID, Set<UUID>> cosmeticViewers = new HashMap<>();
        volatile Map<UUID, HubStore.ExpertGrant> expertWhitelist = new ConcurrentHashMap<>();
        final String battlepassKey;
        final HubCases cases;
        boolean exchangingCases;
        final Set<UUID> syncedPremium = new HashSet<>();
        volatile HubRewardAccess.Snapshot shopRewards = HubRewardAccess.Snapshot.EMPTY;
        Map<String, HubWardrobe.Choice> shopChoices;
        long nextShopRefresh;
        boolean pullingShopRewards, readingShopRewards, shopSnapshotPublished, shopBattlepass;
        long nextRefresh, nextEvacuation, restartAt, nextAccessRefresh;
        long nextErrorLog;
        long nextWardrobeErrorLog;
        boolean refreshing, evacuating, readingAccess, historyStarted, readingCosmetics;

        Session(MinecraftServer server, HubStore store, HubConfig.Settings settings) {
            this.server = server;
            this.store = store;
            this.settings = settings;
            this.battlepassKey = settings.expertNode(settings.node()) ? "b:expert"
                    : settings.node().equals(settings.defaultGame()) ? "b:normal" : null;
            this.cases = settings.lobby() || battlepassKey == null || !ModList.get().isLoaded("coint_ui")
                    ? null : new HubCases(battlepassKey.substring(2));
        }

        HubStore.Status status(Phase phase) {
            var players = server.getPlayerList();
            int tps10 = Math.round(10000 / Math.max(50, server.getAverageTickTime()));
            return new HubStore.Status(phase, players.getPlayerCount(), players.getMaxPlayers(), tps10);
        }

        Map<UUID, String> captureCosmetics(Iterable<ServerPlayer> players, boolean changesOnly) {
            if (!settings.syncCosmetics() || settings.lobby() || !ModList.get().isLoaded("coint_ui")) return Map.of();
            Map<UUID, String> changes = new HashMap<>();
            for (ServerPlayer player : players) {
                UUID uuid = player.getUUID();
                String look = HubCosmeticLook.capture(player);
                if (!changesOnly || !look.equals(publishedCosmetics.get(uuid))) changes.put(uuid, look);
            }
            return changes;
        }

        void publishCosmetics(Map<UUID, String> changes) {
            if (changes.isEmpty()) return;
            publishedCosmetics.putAll(changes);
            submit(() -> {
                store.publishCosmetics(changes);
                return null;
            }, ignored -> {}, error -> changes.forEach((uuid, look) -> publishedCosmetics.remove(uuid, look)));
        }

        private boolean usesGameWardrobe() {
            return settings.syncCosmetics() && !settings.lobby() && ModList.get().isLoaded("coint_ui");
        }

        void publishWardrobes(Iterable<ServerPlayer> players) {
            if (!usesGameWardrobe()) return;
            Map<UUID, String> catalogs = new HashMap<>();
            for (ServerPlayer player : players) {
                try {
                    catalogs.put(player.getUUID(), HubWardrobeGame.nativeCatalog(player).encode());
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    logWardrobeError(error);
                }
            }
            if (catalogs.isEmpty()) return;
            submit(() -> {
                store.publishWardrobes(catalogs);
                return null;
            }, ignored -> {}, ignored -> {});
        }

        void restoreWardrobe(ServerPlayer player) {
            if (!usesGameWardrobe()) return;
            UUID uuid = player.getUUID();
            long revision = HubWardrobeGame.revision(player);
            String initial = HubCosmeticLook.capture(player);
            publishCosmetics(captureCosmetics(List.of(player), false));
            publishWardrobes(List.of(player));
            String rewardRevision = shopRewards.revision();
            submit(() -> {
                var edit = store.readWardrobeEdit(uuid, revision);
                return new WardrobeRestore(edit, edit == null ? null : store.rewardSnapshot(rewardRevision));
            }, restored -> {
                var edit = restored.edit();
                if (edit == null || !online(player) || edit.revision() < HubWardrobeGame.revision(player)) return;
                if (restored.rewards() != null) shopRewards = restored.rewards();
                try {
                    String current = HubCosmeticLook.capture(player);
                    // A change made on the game server while the database was loading takes precedence.
                    boolean newRevision = edit.revision() > HubWardrobeGame.revision(player);
                    String look = newRevision && current.equals(initial)
                            ? HubWardrobeGame.catalog(player).validate(current, edit.look()) : current;
                    if (newRevision) HubWardrobeGame.apply(player, edit.revision(), look);
                    submit(() -> {
                        store.completeWardrobe(uuid, edit.revision(), look);
                        return null;
                    }, ignored -> {}, ignored -> {});
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    logWardrobeError(error);
                }
            }, ignored -> {});
        }

        private record WardrobeRestore(HubStore.WardrobeEdit edit, HubRewardAccess.Snapshot rewards) {}

        private void logWardrobeError(Throwable error) {
            long now = System.currentTimeMillis();
            if (now < nextWardrobeErrorLog) return;
            nextWardrobeErrorLog = now + 60_000;
            LOGGER.warn("Could not read or apply the Coint_UI wardrobe on node {}", settings.node(), error);
        }

        void refreshCosmetics(HubStore.View view) {
            if (!settings.syncCosmetics() || readingCosmetics) return;
            Map<UUID, String> selected = Map.copyOf(profiles);
            Map<UUID, String> destinations = new HashMap<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID uuid = player.getUUID();
                String node = HubStore.profileDestination(settings, view.homes().get(uuid), selected.getOrDefault(uuid, ""));
                destinations.put(uuid, settings.expertNode(node) && !view.expertAccess().contains(uuid) ? "" : node);
            }
            readingCosmetics = true;
            submit(() -> store.readCosmetics(destinations), looks -> {
                readingCosmetics = false;
                for (UUID uuid : destinations.keySet()) {
                    ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                    if (player == null || !Objects.equals(selected.get(uuid), profiles.get(uuid))) continue;
                    displayCosmetics(player, looks.getOrDefault(uuid, HubCosmeticLook.EMPTY));
                }
            }, error -> readingCosmetics = false);
        }

        void displayCosmetics(ServerPlayer player, String look) {
            UUID uuid = player.getUUID();
            String previous = displayedCosmetics.put(uuid, look);
            if (!look.equals(previous) && (previous != null || !look.equals(HubCosmeticLook.EMPTY))) {
                HubNetwork.sendCosmetics(player, uuid, look);
                notifyCosmeticViewers(uuid, look, cosmeticViewers.getOrDefault(uuid, Set.of()));
            }
        }

        void watchCosmetics(ServerPlayer viewer, UUID player) {
            if (!settings.syncCosmetics() || !settings.lobby() || player.equals(viewer.getUUID())) return;
            cosmeticViewers.computeIfAbsent(player, ignored -> new HashSet<>()).add(viewer.getUUID());
            String look = displayedCosmetics.getOrDefault(player, HubCosmeticLook.EMPTY);
            if (!look.equals(HubCosmeticLook.EMPTY)) HubNetwork.sendCosmetics(viewer, player, look);
        }

        void unwatchCosmetics(ServerPlayer viewer, UUID player) {
            Set<UUID> viewers = cosmeticViewers.get(player);
            if (viewers == null || !viewers.remove(viewer.getUUID())) return;
            if (viewers.isEmpty()) cosmeticViewers.remove(player);
            if (!displayedCosmetics.getOrDefault(player, HubCosmeticLook.EMPTY).equals(HubCosmeticLook.EMPTY)) {
                HubNetwork.sendCosmetics(viewer, player, HubCosmeticLook.EMPTY);
            }
        }

        void forgetCosmetics(UUID player) {
            publishedCosmetics.remove(player);
            String look = displayedCosmetics.remove(player);
            Set<UUID> viewers = cosmeticViewers.remove(player);
            if (look != null && !look.equals(HubCosmeticLook.EMPTY) && viewers != null) {
                notifyCosmeticViewers(player, HubCosmeticLook.EMPTY, viewers);
            }
            cosmeticViewers.values().removeIf(observers -> {
                observers.remove(player);
                return observers.isEmpty();
            });
        }

        private void notifyCosmeticViewers(UUID player, String look, Set<UUID> viewers) {
            for (UUID viewer : viewers) {
                ServerPlayer observer = server.getPlayerList().getPlayer(viewer);
                if (observer != null) HubNetwork.sendCosmetics(observer, player, look);
            }
        }

        void refreshExpertAccess(long now) {
            if (!settings.publishesExpertAccess() || readingAccess || now < nextAccessRefresh) return;
            nextAccessRefresh = now + ACCESS_REFRESH_MS;
            try {
                Set<UUID> operators = HubExpertAccess.operators(server.getPlayerList().getOps());
                readingAccess = true;
                HubExpertAccess.collect(operators, settings.adminGroups(), HubConfig.expertPassSeason())
                        .orTimeout(12, TimeUnit.SECONDS).whenComplete((access, error) ->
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
            } catch (IllegalAccessException | RuntimeException | LinkageError unavailable) {
                readingAccess = false;
                LOGGER.warn("Could not read Expert entitlements on node {}", settings.node(), unavailable);
            }
        }

        void refreshCases() {
            if (cases == null || exchangingCases) return;
            HubCases.Report report;
            try {
                report = cases.report(server);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                cases.warn(failure);
                return;
            }
            HubAzLinkSite site = settings.publishesExpertAccess() ? HubAzLinkSite.find(HubCases.ENDPOINT) : null;
            exchangingCases = true;
            submit(() -> store.exchangeCases(cases.mode, report, site != null), exchange -> {
                try {
                    cases.receive(server, exchange.reply());
                } catch (RuntimeException | LinkageError failure) {
                    cases.warn(failure);
                }
                if (site == null) {
                    exchangingCases = false;
                    return;
                }
                CompletableFuture<HubCases.Reply> request;
                try {
                    request = HubCases.request(site, exchange.modes());
                } catch (RuntimeException failure) {
                    exchangingCases = false;
                    cases.warn(failure);
                    return;
                }
                request.whenComplete((reply, failure) -> callback(() -> {
                    if (failure != null || reply == null) {
                        exchangingCases = false;
                        if (failure != null) cases.warn(failure);
                        return;
                    }
                    submit(() -> {
                        store.publishCases(reply);
                        return null;
                    }, ignored -> exchangingCases = false, error -> exchangingCases = false);
                }));
            }, error -> exchangingCases = false);
        }

        void refreshShopRewards(long now) {
            if (now < nextShopRefresh) return;
            nextShopRefresh = now + SHOP_REWARDS_REFRESH_MS;
            refreshCases();
            if (!readingShopRewards) {
                readingShopRewards = true;
                String revision = shopRewards.revision();
                submit(() -> store.rewardSnapshot(revision), snapshot -> {
                    if (snapshot != null) shopRewards = snapshot;
                    readingShopRewards = false;
                    syncShopBattlepass();
                }, error -> readingShopRewards = false);
            }
            if (!settings.publishesExpertAccess() || pullingShopRewards || !ModList.get().isLoaded("coint_ui")) return;
            HubAzLinkSite site = HubAzLinkSite.find(HubRewardAccess.ENDPOINT);
            if (site == null) return;
            if (shopChoices == null) {
                try {
                    shopChoices = HubWardrobeGame.shopChoices();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    logWardrobeError(error);
                    shopChoices = Map.of();
                }
                shopBattlepass = HubRewardAccess.hasBattlepass();
            }

            pullingShopRewards = true;
            HubRewardAccess.fetch(site, shopChoices, shopBattlepass, shopSnapshotPublished)
                    .orTimeout(30, TimeUnit.SECONDS).whenComplete((payload, error) -> callback(() -> {
                        if (error != null || payload == null) {
                            pullingShopRewards = false;
                            if (error != null) logWardrobeError(error);
                            return;
                        }
                        submit(() -> store.publishRewardSnapshot(payload), snapshot -> {
                            pullingShopRewards = false;
                            shopRewards = snapshot;
                            shopSnapshotPublished = true;
                            syncShopBattlepass();
                        }, failure -> pullingShopRewards = false);
                    }));
        }

        private void syncShopBattlepass() {
            if (battlepassKey == null || !ModList.get().isLoaded("coint_ui")) return;
            Set<UUID> current = new HashSet<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID uuid = player.getUUID();
                boolean premium = hasPurchasedBattlepass(player);
                if (premium) current.add(uuid);
                if (premium != syncedPremium.contains(uuid)) {
                    try {
                        HubRewardAccess.syncBattlepass(player);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                        logWardrobeError(error);
                    }
                }
            }
            syncedPremium.clear();
            syncedPremium.addAll(current);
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

        void report(ServerPlayer player, Throwable error) {
            if (!finish(player)) return;
            unavailable(player, error instanceof HubStore.Unavailable ? error.getMessage() : "Список серверов сейчас недоступен.");
        }

        <T> void submit(Query<T> query, Consumer<T> success, Consumer<Throwable> failure) {
            try {
                executor.execute(() -> {
                    try {
                        T result = query.run();
                        callback(() -> success.accept(result));
                    } catch (Exception | LinkageError error) {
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
            publishCosmetics(captureCosmetics(batch.values(), true));
            publishWardrobes(batch.values());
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
