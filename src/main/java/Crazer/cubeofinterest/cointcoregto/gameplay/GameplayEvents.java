package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.DEDICATED_SERVER)
public final class GameplayEvents {
    static final Logger LOG = LogManager.getLogger("CointCoreGTO:Gameplay");
    private static final GameplayConfig CONFIG = ModList.get().isLoaded("kubejs") ? null : GameplayConfig.load();
    private static final Map<UUID, Integer> welcomes = new HashMap<>();
    private static ItemCleanup cleanup;
    private static ServerVotes votes;
    private static PaidKits kits;
    static RankSync ranks;

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (CONFIG == null) return;
        // A datapack reload rebuilds the dispatcher but must not reset balances, votes or timers.
        if (cleanup == null) {
            cleanup = new ItemCleanup(CONFIG.cleanup());
            votes = new ServerVotes(CONFIG);
            kits = new PaidKits(FMLPaths.GAMEDIR.get(), CONFIG.kits());
        }
        var dispatcher = event.getDispatcher();
        cleanup.register(dispatcher);
        votes.register(dispatcher);
        kits.register(dispatcher);
        EquipmentCommands.register(dispatcher, CONFIG);
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (CONFIG == null) {
            LOG.info("KubeJS installed, leaving gameplay to server_scripts");
            return;
        }
        if (ModList.get().isLoaded("luckperms") && ModList.get().isLoaded("ftbquests")
                && ModList.get().isLoaded("ftbteams")) {
            ranks = new RankSync(event.getServer(), CONFIG);
            RankSync.register();
        } else LOG.warn("Rank sync disabled: LuckPerms, FTB Teams and FTB Quests are required");
        LOG.info("Native GTO gameplay active, {} eras and {} donor tiers configured", CONFIG.eras().size(), CONFIG.donors().size());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (CONFIG == null || !(event.getEntity() instanceof ServerPlayer player)) return;
        welcomes.put(player.getUUID(), player.server.getTickCount() + CONFIG.welcomeDelayTicks());
        if (ranks != null) ranks.login(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        welcomes.remove(event.getEntity().getUUID());
        if (ranks != null && event.getEntity() instanceof ServerPlayer player) ranks.logout(player);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || cleanup == null) return;
        var server = event.getServer();
        if (!welcomes.isEmpty()) welcomes.entrySet().removeIf(entry -> {
            if (server.getTickCount() - entry.getValue() < 0) return false;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                for (int i = 0; i < CONFIG.blankLines(); i++) player.sendSystemMessage(Component.empty());
                for (String line : CONFIG.welcome()) player.sendSystemMessage(Component.literal(line));
            }
            return true;
        });
        if (ranks != null) ranks.tick();
        votes.tick(server);
        cleanup.tick(server);
    }

    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (CONFIG == null || !(event.getLevel() instanceof ServerLevel level)
                || !event.getPlacedBlock().is(Blocks.HOPPER)) return;
        var chunk = level.getChunkAt(event.getPos());
        int count = 0;
        for (var pos : chunk.getBlockEntitiesPos()) {
            if (!pos.equals(event.getPos()) && chunk.getBlockState(pos).is(Blocks.HOPPER)
                    && ++count >= CONFIG.hoppersPerChunk()) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        welcomes.clear();
        ranks = null;
        cleanup = null;
        votes = null;
        kits = null;
    }
}
