package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.worldtravel.QuestRequirement;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(
        modid = CointCoreGTO.MODID,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class DimensionQuestAccessHandler {

    private static final Map<UUID, Long> LAST_RETURN_TIME =
            new HashMap<>();

    private static final long RETURN_COOLDOWN_MS = 5_000L;

    private DimensionQuestAccessHandler() {
    }

    @SubscribeEvent
    public static void onTravelToDimension(
            EntityTravelToDimensionEvent event
    ) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        if (canLandOnDimension(player, event.getDimension().location())) {
            return;
        }

        event.setCanceled(true);
        sendLandingDeniedMessage(player);
    }

    public static boolean canLandOnDimension(
            ServerPlayer player,
            ResourceLocation dimensionId
    ) {
        return blockingRequirement(player, dimensionId) == null;
    }

    /** A null result means that the same server-side rules also permit the teleport. */
    public static String unmetRequirement(ServerPlayer player, ResourceLocation dimensionId) {
        QuestRequirement requirement = blockingRequirement(player, dimensionId);
        return requirement == null ? null : requirement.describe(FTBQuestAccess::title);
    }

    private static QuestRequirement blockingRequirement(ServerPlayer player, ResourceLocation dimensionId) {
        if (!DimensionQuestLockConfig.ENABLED.get() || hasBypassPermission(player)) return null;

        QuestRequirement legacy = getConfiguredRequirement(dimensionId);
        QuestRequirement travel = WorldTravelSavedData.requirement(player.server, dimensionId);
        if (legacy == null && travel == null) return null;

        var completed = FTBQuestAccess.completedQuests(player);
        if (legacy != null && !legacy.isMet(completed)) return legacy;
        if (travel != null && !travel.isMet(completed)) return travel;
        return null;
    }

    public static void sendLandingDeniedMessage(
            ServerPlayer player
    ) {
        player.displayClientMessage(
                message(DimensionQuestLockConfig.DENY_MESSAGE.get()),
                true
        );
    }

    @SubscribeEvent
    public static void onPlayerTick(
            TickEvent.PlayerTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }

        if (!DimensionQuestLockConfig.ENABLED.get()) {
            return;
        }

        int interval = DimensionQuestLockConfig
                .CHECK_INTERVAL_TICKS
                .get();

        if (player.tickCount % interval != 0) {
            return;
        }

        if (canLandOnDimension(player, player.level().dimension().location())) {
            return;
        }

        returnToOverworld(player);
    }

    private static List<? extends String> cachedConfig;
    private static Map<ResourceLocation, QuestRequirement> configuredRequirements = Map.of();

    private static QuestRequirement getConfiguredRequirement(ResourceLocation dimensionId) {
        List<? extends String> locks = DimensionQuestLockConfig.LOCKS.get();
        if (locks != cachedConfig) {
            Map<ResourceLocation, QuestRequirement> parsed = new HashMap<>();
            for (String lock : locks) {
                int separator = lock.indexOf('=');
                if (separator <= 0) continue;
                ResourceLocation dimension = ResourceLocation.tryParse(lock.substring(0, separator).trim());
                if (dimension != null && !parsed.containsKey(dimension))
                    parsed.put(dimension, QuestRequirement.parse(lock.substring(separator + 1)));
            }
            configuredRequirements = Map.copyOf(parsed);
            cachedConfig = locks;
        }
        return configuredRequirements.get(dimensionId);
    }

    private static boolean hasBypassPermission(
            ServerPlayer player
    ) {
        int permissionLevel = DimensionQuestLockConfig
                .BYPASS_PERMISSION_LEVEL
                .get();

        return permissionLevel <= 0
                || player.hasPermissions(permissionLevel);
    }

    private static void returnToOverworld(
            ServerPlayer player
    ) {
        long now = System.currentTimeMillis();

        long lastReturn = LAST_RETURN_TIME.getOrDefault(
                player.getUUID(),
                0L
        );

        if (now - lastReturn < RETURN_COOLDOWN_MS) {
            return;
        }

        LAST_RETURN_TIME.put(player.getUUID(), now);

        ServerLevel overworld = player.server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();

        int safeY = overworld.getHeight(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                spawn.getX(),
                spawn.getZ()
        );

        player.teleportTo(
                overworld,
                spawn.getX() + 0.5D,
                safeY,
                spawn.getZ() + 0.5D,
                player.getYRot(),
                player.getXRot()
        );

        player.displayClientMessage(
                message(
                        DimensionQuestLockConfig.RETURN_MESSAGE.get()
                ),
                false
        );
    }

    private static Component message(String text) {
        return Component.literal(
                text.replace(
                        '&',
                        ChatFormatting.PREFIX_CODE
                )
        );
    }
}
