package Crazer.cubeofinterest.cointcoregto.limits;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import org.apache.logging.log4j.LogManager;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Properties;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class GtoLimits {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:GtoLimits");
    private static final int PERIOD = 20 * 30;
    private static final ArrayDeque<ResourceKey<Level>> worlds = new ArrayDeque<>();
    private static SgForceLoading sg;
    private static int perType;

    private GtoLimits() {}

    private static Path config() {
        return FMLPaths.CONFIGDIR.get().resolve("cointcoregto/server-limits.properties");
    }

    @SubscribeEvent
    public static void start(ServerStartingEvent event) {
        if (!event.getServer().isDedicatedServer() || !Files.isRegularFile(config())) return;
        Properties values = new Properties();
        try (var in = Files.newBufferedReader(config())) {
            values.load(in);
            int cap = Integer.parseInt(values.getProperty("mobLimitPerType", "0").trim());
            long quest = Long.parseUnsignedLong(values.getProperty("finishQuest", "0").trim(), 16);
            if (cap < 0) throw new IllegalArgumentException("Negative mob limit");
            if (quest != 0 && ModList.get().isLoaded("ftbchunks") && ModList.get().isLoaded("ftbquests")) {
                sg = new SgForceLoading(event.getServer(), quest);
            }
            perType = cap;
            LOG.info("[GTO] Server limits active. Mob cap {}, SG quest {}", perType, sg == null ? "off" : Long.toHexString(quest));
        } catch (IOException | IllegalArgumentException error) {
            LOG.error("[GTO] Cannot read {}. Limits disabled.", config(), error);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        worlds.clear();
        perType = 0;
        if (sg != null) sg.close();
        sg = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (sg == null && perType == 0)) return;
        MinecraftServer server = event.getServer();
        int tick = server.getTickCount();
        if (sg != null) sg.tick(tick % PERIOD == 20);
        if (perType == 0) return;
        if (tick % PERIOD == 0 && worlds.isEmpty()) worlds.addAll(server.levelKeys());
        if (!worlds.isEmpty()) {
            var level = server.getLevel(worlds.removeFirst());
            if (level != null) MobChunkLimit.clean(level, perType);
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!Files.isRegularFile(config())) return;
        var root = Commands.literal("mobchunklimit").requires(source -> source.hasPermission(2));
        for (String action : new String[]{"count", "run"}) {
            root.then(Commands.literal(action).executes(ctx -> {
                if (perType == 0) {
                    ctx.getSource().sendFailure(Component.literal("Лимит мобов выключен."));
                    return 0;
                }
                var totals = new MobChunkLimit.Counts();
                for (var level : ctx.getSource().getServer().getAllLevels()) {
                    totals.scan(level, perType, action.equals("run"));
                }
                ctx.getSource().sendSuccess(() -> totals.message(perType), false);
                return 1;
            }));
        }
        event.getDispatcher().register(root);
        event.getDispatcher().register(Commands.literal("sgchunks").requires(source -> source.hasPermission(2))
                .then(Commands.literal("count").executes(ctx -> {
                    if (sg == null) {
                        ctx.getSource().sendFailure(Component.literal("Проверка прогрузки SG выключена."));
                        return 0;
                    }
                    var result = sg.scan(false);
                    ctx.getSource().sendSuccess(() -> result, false);
                    return 1;
                })));
    }
}
