package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class StaffStats {
    private static StaffStats current;
    private final MinecraftServer server;
    private final HubConfig.Settings settings;
    private final StaffActivityStore store;
    private final Map<UUID, Presence> online = new HashMap<>();
    private boolean querying;

    private StaffStats(MinecraftServer server, HubConfig.Settings settings, ClusterConfig cluster) {
        this.server = server;
        this.settings = settings;
        this.store = new StaffActivityStore(() -> HubStore.connect(cluster), settings.hub());
    }

    private static final class Presence {
        final StaffActivity activity;
        long lastAction;
        double x, y, z;
        float yaw, pitch;

        Presence(ServerPlayer p, StaffStats stats, long now) {
            activity = new StaffActivity(p.getUUID(), p.getGameProfile().getName(), stats.settings.node(), now, stats.store::offer);
            observe(p, now);
        }

        void observe(ServerPlayer p, long now) {
            // Vanilla's last action timer covers interactions and inventory clicks, but not walking or looking around.
            boolean input = p.getLastActionTime() != lastAction || p.distanceToSqr(x,y,z) > 0.0001
                    || p.getYRot() != yaw || p.getXRot() != pitch;
            lastAction = p.getLastActionTime();
            x = p.getX(); y = p.getY(); z = p.getZ();
            yaw = p.getYRot(); pitch = p.getXRot();
            activity.advance(now, input);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void start(ServerStartedEvent event) {
        var server = event.getServer();
        if (!server.isDedicatedServer() || !HubService.enabled(server)) return;
        try {
            var cluster = ClusterConfig.load();
            var settings = HubConfig.read(cluster);
            if (settings.lobby() || settings.expert().isEmpty() ||
                    !(settings.node().equals(settings.defaultGame()) || settings.expertNode(settings.node()))) return;
            current = new StaffStats(server, settings, cluster);
        } catch (Exception e) {
            LogManager.getLogger("CointCoreGTO:StaffStats").error("Could not start staff stats ({})", e.getClass().getSimpleName());
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        var stats = current;
        if (stats == null || stats.server != event.getServer()) return;
        current = null;
        stats.snapshot(System.currentTimeMillis());
        stats.store.close();
    }

    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (current != null && event.getEntity() instanceof ServerPlayer p && p.server == current.server)
            current.refresh(p, System.currentTimeMillis());
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (current != null && event.getEntity() instanceof ServerPlayer p && p.server == current.server)
            current.finish(p.getUUID(), System.currentTimeMillis());
    }

    private void finish(UUID id, long now) {
        var presence = online.remove(id);
        if (presence == null) return;
        presence.activity.advance(now, false);
        store.offer(presence.activity.snapshot());
        store.flush();
    }

    private void refresh(ServerPlayer p, long now) {
        if (p instanceof FakePlayer) return;
        if (StaffActivity.staff(CointCoreGTO.tabGroups(p))) {
            online.computeIfAbsent(p.getUUID(), id -> new Presence(p, this, now));
        } else {
            finish(p.getUUID(), now);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        var stats = current;
        if (stats == null || event.phase != TickEvent.Phase.END || stats.server != event.getServer()) return;
        int tick = stats.server.getTickCount();
        if (tick % 20 != 0) return;
        long now = System.currentTimeMillis();
        for (var player : stats.server.getPlayerList().getPlayers()) {
            if (tick % 200 == 0) stats.refresh(player, now);
            var presence = stats.online.get(player.getUUID());
            if (presence != null) presence.observe(player, now);
        }
        if (tick % 600 == 0) {
            stats.snapshot(now);
            stats.store.flush();
        }
    }

    private void snapshot(long now) {
        for (var presence : online.values()) {
            presence.activity.advance(now, false);
            store.offer(presence.activity.snapshot());
        }
    }

    static void count(ServerPlayer player, StaffActivity.Action action) {
        var stats = current;
        if (stats == null || stats.server != player.server) return;
        var presence = stats.online.get(player.getUUID());
        if (presence != null) presence.activity.count(System.currentTimeMillis(), action);
    }

    public static void teleport(ServerPlayer p, ServerPlayer target) {
        if (p != target && p.level() == target.level() && p.distanceToSqr(target) < 0.0001)
            count(p, StaffActivity.Action.TP);
    }

    private static boolean allowed(CommandSourceStack source) {
        if (source.getEntity() == null) return source.hasPermission(4);
        return source.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer)
                && StaffActivity.reader(CointCoreGTO.tabGroups(p));
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("staffstats").requires(StaffStats::allowed)
                .executes(ctx -> request(ctx.getSource(), ""))
                .then(Commands.argument("report", StringArgumentType.greedyString())
                        .executes(ctx -> request(ctx.getSource(), StringArgumentType.getString(ctx, "report")))));
    }

    private static int request(CommandSourceStack source, String arguments) {
        var stats = current;
        if (stats == null || source.getServer() != stats.server) {
            source.sendFailure(Component.literal("Статистика доступна на Normal и Expert с общим хабом."));
            return 0;
        }
        StaffReport.Query query;
        try {
            query = StaffReport.Query.parse(arguments);
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal(StaffReport.USAGE));
            return 0;
        }
        if (stats.querying) {
            source.sendFailure(Component.literal("Формируется отчёт. Повторите через несколько секунд."));
            return 0;
        }
        stats.querying = true;
        long now = System.currentTimeMillis();
        stats.snapshot(now);
        stats.store.report().thenApply(rows -> StaffReport.render(rows, query, StaffActivity.day(now),
                stats.settings.defaultGame(), stats.settings.expert())).whenComplete((lines, failure) ->
                stats.server.execute(() -> {
                    stats.querying = false;
                    if (current != stats || !allowed(source)) return;
                    if (source.getEntity() instanceof ServerPlayer p && stats.server.getPlayerList().getPlayer(p.getUUID()) != p) return;
                    if (failure != null) {
                        source.sendFailure(Component.literal("Не удалось получить статистику. Попробуйте позже."));
                        return;
                    }
                    for (String line : lines) source.sendSystemMessage(Component.literal(line));
                }));
        return 1;
    }
}
