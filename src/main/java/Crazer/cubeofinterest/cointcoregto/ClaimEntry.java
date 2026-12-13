package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class ClaimEntry {
    private ClaimEntry() {}

    private record ReturnPoint(ResourceKey<Level> dimension, Vec3 pos) {}
    private static final Map<UUID, ReturnPoint> lastAllowed = new HashMap<>();
    private static final Map<UUID, Integer> lastNotice = new HashMap<>();
    private static final Map<UUID, Integer> retrySpawn = new HashMap<>();

    @SubscribeEvent
    public static void onTeleport(EntityTeleportEvent event) {
        // TeleportCommand can target a different world. Its mixin receives the actual destination level.
        if (event instanceof EntityTeleportEvent.TeleportCommand || !(event.getEntity() instanceof ServerPlayer player)) return;
        BlockPos pos = BlockPos.containing(event.getTargetX(), event.getTargetY(), event.getTargetZ());
        if (ClaimFlags.rejectEntry(player, player.serverLevel(), pos)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        if (!ClaimFlags.rules(server.overworld()).active(ClaimRules.Flag.ENTRY)) {
            if (!lastAllowed.isEmpty()) lastAllowed.clear();
            if (!retrySpawn.isEmpty()) retrySpawn.clear();
            return;
        }
        // End of server tick, after player packet processing has restored its movement snapshot.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof FakePlayer || !player.isAlive() || player.isRemoved()) continue;
            ServerLevel level = player.serverLevel();
            UUID id = player.getUUID();
            if (!ClaimFlags.entryDenied(player, level, player.blockPosition())) {
                retrySpawn.remove(id);
                if ((player.onGround() || player.getAbilities().flying) && !player.isPassenger()
                        && !level.dimension().location().getNamespace().equals("runeveilduels")) {
                    var previous = lastAllowed.get(id);
                    if (previous == null || previous.dimension != level.dimension() || !previous.pos.equals(player.position()))
                        lastAllowed.put(id, new ReturnPoint(level.dimension(), player.position()));
                }
                continue;
            }
            int now = server.getTickCount();
            Integer notice = lastNotice.get(id);
            if (notice == null || now - notice >= 40) {
                lastNotice.put(id, now);
                player.displayClientMessage(ClaimFlags.NO_ENTRY, true);
            }
            if (player.isPassenger()) player.stopRiding();
            ReturnPoint point = lastAllowed.remove(id);
            if (point != null && sendBack(player, server.getLevel(point.dimension), point.pos)) continue;
            // Logging in, respawning, or already inside when the claim was closed.
            Integer retry = retrySpawn.get(id);
            if (retry != null && now - retry < 40) continue;
            if (!returnToSpawn(player, server.overworld())) retrySpawn.put(id, now);
        }
    }

    private static boolean sendBack(ServerPlayer player, ServerLevel level, Vec3 pos) {
        if (level == null) return false;
        BlockPos feet = BlockPos.containing(pos);
        if (!level.getWorldBorder().isWithinBounds(feet) || ClaimFlags.entryDenied(player, level, feet)
                || !level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.below()).isEmpty()
                || level.getBlockState(feet).is(BlockTags.FIRE) || level.getBlockState(feet.below()).is(Blocks.MAGMA_BLOCK)
                || level.getBlockState(feet.below()).is(Blocks.CACTUS)
                || !level.noCollision(player, player.getBoundingBox().move(pos.subtract(player.position())))) return false;
        if (!player.getAbilities().flying && level.noCollision(player, player.getBoundingBox()
                .move(pos.subtract(player.position())).move(0, -0.1, 0))) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.teleportTo(level, pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
        return true;
    }

    private static boolean returnToSpawn(ServerPlayer player, ServerLevel level) {
        BlockPos spawn = level.getSharedSpawnPos();
        if (sendBack(player, level, Vec3.atBottomCenterOf(spawn))) return true;
        for (int radius = 0; radius <= 5; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    BlockPos column = spawn.offset(dx * 16, 0, dz * 16);
                    if (!level.hasChunkAt(column) || ClaimFlags.entryDenied(player, level, column)) continue;
                    BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                    if (top.getY() > level.getMinBuildHeight() && sendBack(player, level, Vec3.atBottomCenterOf(top))) return true;
                }
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            lastAllowed.remove(player.getUUID());
            lastNotice.remove(player.getUUID());
            retrySpawn.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        lastAllowed.clear();
        lastNotice.clear();
        retrySpawn.clear();
    }
}
