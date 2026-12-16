package Crazer.cubeofinterest.cointcoregto;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Station coordinates are part of the Horizon map. The two marker blocks opt a pad in. */
public enum HubOrbitLift {
    NORMAL(-24, "Normal", "orbit_normal"),
    EXPERT(24, "Expert", "orbit_expert");

    public static final int DECK = 112, Z = 116, DURATION = 90;
    private static final ResourceLocation ORBIT = ResourceLocation.tryParse(CointCoreGTO.MODID + ":orbit");
    private static final ResourceLocation LENS = ResourceLocation.tryParse(CointCoreGTO.MODID + ":orbit_plasma");
    private static final Map<ServerPlayer, Ride> RIDES = new WeakHashMap<>();
    public final int x;
    public final String title;
    private final ResourceLocation marker;

    HubOrbitLift(int x, String title, String marker) {
        this.x = x;
        this.title = title;
        this.marker = ResourceLocation.tryParse(CointCoreGTO.MODID + ":" + marker);
    }

    public static boolean station(Level level) {
        return level != null && (level.dimension() == Level.OVERWORLD || ORBIT.equals(level.dimension().location()))
                && ORBIT.equals(level.dimensionType().effectsLocation());
    }

    public boolean installed(Level level) {
        BlockPos floor = new BlockPos(x, DECK - 1, Z);
        return level.hasChunkAt(floor)
                && marker.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(floor).getBlock()))
                && LENS.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(floor.above(7)).getBlock()));
    }

    public boolean inside(double px, double py, double pz) {
        double dx = px - x - .5, dz = pz - Z - .5;
        return py >= DECK - .05 && py <= DECK + 1.6 && dx * dx + dz * dz <= 2.75 * 2.75;
    }

    String destination(HubConfig.Settings settings) {
        return this == NORMAL ? settings.defaultGame() : settings.expert();
    }

    // One departure per visit. Never auto-retry a rejected transfer under a stationary player.
    static final class Ride {
        final HubOrbitLift pad;
        private int elapsed;

        Ride(HubOrbitLift pad) { this.pad = pad; }
        boolean depart() { return elapsed < DURATION && ++elapsed == DURATION; }
        boolean active() { return elapsed < DURATION; }
        void reject() { elapsed = DURATION; }
    }

    static boolean rescue(double y, boolean flying, boolean spectator) {
        // The lower maintenance gallery is at Y=104. Builders can inspect the engines in flight.
        return !spectator && (y < 62 || !flying && y < 103);
    }

    static void forget(ServerPlayer player) {
        RIDES.remove(player);
    }

    // A player's last saved location on the hub may be the pad they departed from.
    static void arrive(ServerPlayer player) {
        forget(player);
        if (!station(player.level()) || player.isSpectator()) return;
        HubOrbitLift pad = player.getX() < 0 ? NORMAL : EXPERT;
        if (pad.inside(player.getX(), player.getY(), player.getZ()) && pad.installed(player.level())) {
            player.teleportTo(player.serverLevel(), pad.x + .5, DECK, Z + 7.5, 180f, 0f);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
        }
    }

    private static void cancel(ServerPlayer player, boolean notify) {
        Ride ride = RIDES.remove(player);
        if (ride == null || !ride.active()) return;
        HubNetwork.lift(player, ride.pad, notify ? -1 : DURATION, false);
    }

    static void tick(ServerPlayer player, boolean lobby) {
        Level level = player.level();
        if (!player.isAlive() || !station(level)) {
            cancel(player, false);
            return;
        }
        if (rescue(player.getY(), player.getAbilities().flying, player.isSpectator())) {
            cancel(player, false);
            player.stopRiding();
            player.stopFallFlying();
            player.teleportTo(player.serverLevel(), .5, DECK, 145.5, 180f, 0f);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            player.sendSystemMessage(Component.literal("Станция «Горизонт»  ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("Мы еле тебя нашли! Следующего раза может не быть!").withStyle(ChatFormatting.WHITE)));
            player.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .55f, 1.35f);
            return;
        }
        HubOrbitLift pad = player.getX() < 0 ? NORMAL : EXPERT;
        if (player.isSpectator() || player.isPassenger() || !pad.inside(player.getX(), player.getY(), player.getZ())
                || !pad.installed(level)) {
            cancel(player, true);
            return;
        }
        Ride ride = RIDES.get(player);
        if (ClusterTransferGuard.isLocked(player)) {
            // A transfer can time out. Keep the pad disarmed until the passenger steps off.
            if (ride == null || ride.pad != pad) {
                ride = new Ride(pad);
                ride.reject();
                RIDES.put(player, ride);
            } else if (ride.active()) {
                ride.reject();
                HubNetwork.lift(player, pad, DURATION, false);
            }
            return;
        }
        if (ride == null || ride.pad != pad) {
            cancel(player, false);
            ride = new Ride(pad);
            RIDES.put(player, ride);
            if (lobby && !HubService.canBoard(player, pad)) {
                ride.reject();
                return;
            }
            HubNetwork.lift(player, pad, 0, !lobby);
            player.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .55f, .85f);
            return;
        }
        if (!ride.active()) return;
        if (ride.depart()) {
            HubNetwork.lift(player, pad, DURATION, !lobby);
            player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, .4f, 1.3f);
            if (lobby) HubService.depart(player, pad);
            else player.sendSystemMessage(Component.literal("Горизонт · " + pad.title
                    + " · Пробный рейс завершён. Переход на сервер доступен в хабе.").withStyle(ChatFormatting.AQUA));
        } else if (ride.elapsed % 20 == 0) {
            HubNetwork.lift(player, pad, ride.elapsed, !lobby);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .7f, .65f + ride.elapsed * .013f);
        }
    }
}
