package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;

/** One transient vanilla mount per passenger. Empty trains and track exist only on the client. */
public final class HubMonorail {
    private static final String RETURN = "CointHorizonRailReturn";
    private static final Map<ServerPlayer, Ride> RIDES = new HashMap<>();

    private static final class Seat extends ArmorStand {
        Seat(ServerLevel level, double x, double z) {
            super(level, x, FLOOR + .35, z);
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("Marker", true);
            tag.putBoolean("Invisible", true);
            readAdditionalSaveData(tag);
            setNoGravity(true);
            setInvulnerable(true);
            setSilent(true);
            noPhysics = true;
        }

        @Override public boolean shouldBeSaved() { return false; }
        @Override public boolean saveAsPassenger(CompoundTag data) { return false; }
    }

    private static final class Ride {
        HubRailLine.Trip trip;
        int slot;
        Seat seat;
        Ride(HubRailLine.Trip trip) { this.trip = trip; }
    }

    private HubMonorail() {}

    private static int vacancy(HubRailLine.Trip trip, ServerLevel level, long now) {
        int occupied = 0;
        for (Ride other : RIDES.values()) {
            if (other.seat != null && other.seat.level() == level && other.trip.arrival() > now
                    && other.trip.car() == trip.car()) occupied |= 1 << other.slot;
        }
        return Integer.numberOfTrailingZeros(~occupied);
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("monorail")
                .requires(s -> s.getEntity() instanceof ServerPlayer
                        && (!s.getServer().isDedicatedServer() || HubService.isLobby(s.getServer())))
                .executes(c -> select(c.getSource().getPlayerOrException(), -1))
                .then(Commands.literal("stop").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    if (RIDES.containsKey(player)) finish(player, false);
                    return 1;
                }))
                .then(Commands.argument("station", IntegerArgumentType.integer(1, COUNT))
                        .executes(c -> select(c.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(c, "station") - 1))));
    }

    private static boolean eligible(ServerPlayer p) {
        return HubOrbitLift.station(p.level()) && p.isAlive() && !p.isSpectator() && !p.isSleeping()
                && !p.isFallFlying() && !ClusterTransferGuard.isLocked(p);
    }

    // A standalone exhibit has no cluster or installation. Its owner can try a trip
    // during the local preview. There is deliberately no command or packet for this.
    private record Trial(long from, long until) {}
    private static final Map<MinecraftServer, Trial> TRIALS = new WeakHashMap<>();
    private static final Map<ServerLevel,Boolean> PARKED = new WeakHashMap<>();

    public static void preview(MinecraftServer server, long from, long until) {
        if (server.isDedicatedServer()) return;
        server.execute(() -> {
            if (from >= until) TRIALS.remove(server);
            else TRIALS.put(server, new Trial(from, until));
        });
    }

    static boolean running(ServerPlayer player) {
        return !PARKED.getOrDefault(player.serverLevel(),true);
    }

    private static boolean powered(ServerPlayer p) {
        if (!p.server.isDedicatedServer()) {
            var trial = TRIALS.get(p.server);
            long now = Util.getMillis();
            return trial != null && now >= trial.from && now < trial.until && !p.server.isPublished()
                    && p.server.isSingleplayerOwner(p.getGameProfile());
        }
        var reactor = HubReactor.get(p.server);
        return reactor != null && reactor.installation != null
                && HubStationSystems.rail(reactor.installation.installedStage());
    }

    private static int select(ServerPlayer p, int dest) {
        if (!eligible(p)) return 0;
        if (RIDES.containsKey(p)) {
            p.sendSystemMessage(link("Отменить поездку", "stop"));
            return 0;
        }
        if (!powered(p)) {
            p.sendSystemMessage(Component.literal(HubStationSystems.RAIL_LOCKED).withStyle(ChatFormatting.GOLD));
            return 0;
        }
        int from = pad(p.getX(), p.getY(), p.getZ());
        if (from < 0 || p.isPassenger() || !p.onGround()) {
            p.sendSystemMessage(Component.literal("Встаньте на светящийся круг монорельса у внешнего конца моста."));
            return 0;
        }
        if (dest < 0) {
            p.sendSystemMessage(Component.literal("Монорельс  ·  " + NAMES.get(from)));
            for (int i = 1; i < COUNT; i++) {
                int stop = (from + i) % COUNT;
                p.sendSystemMessage(link(NAMES.get(stop), Integer.toString(stop + 1)));
            }
            return 1;
        }
        if (from == dest || !inBounds(p)) return 0;
        RIDES.put(p, new Ride(plan(from, dest, p.level().getGameTime())));
        p.sendSystemMessage(Component.literal("Монорельс  →  " + NAMES.get(dest) + "  ").append(link("Отмена", "stop")));
        return 1;
    }

    private static Component link(String text, String arg) {
        return Component.literal("[" + text + "]").withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/monorail " + arg)));
    }

    // Never let an optional, smaller server boundary strand a passenger midway.
    private static boolean inBounds(ServerPlayer p) {
        var level = p.serverLevel();
        var border = level.getWorldBorder();
        int extent = RADIUS + 3;
        if (border.isWithinBounds(new BlockPos(-extent, DECK, -extent))
                && border.isWithinBounds(new BlockPos(extent, DECK, extent))) {
            int radius = HubConfig.hubRadius();
            var spawn = level.getSharedSpawnPos();
            if (!HubService.isLobby(p.server) || radius == 0
                    || Math.hypot(spawn.getX(), spawn.getZ()) + extent <= radius) return true;
        }
        p.sendSystemMessage(Component.literal("Монорельс закрыт. Маршрут выходит за границы станции."));
        return false;
    }

    // Players can also walk in from outside the boarding circle. Transfer a standing
    // passenger to the ordinary seat system as the doors close, for one sector only.
    private static Ride walkIn(ServerPlayer p) {
        if (p.getY()<FLOOR-.04 || p.getY()>FLOOR+3.65 || p.isPassenger() || p.getAbilities().flying
                || !HubRailCabin.nearTrack(p.getX(),p.getZ()) || !eligible(p) || !running(p)) return null;
        long now=p.level().getGameTime();
        int phase=Math.floorMod(now,PERIOD);
        if (phase<CLOSE) return null;
        int from=HubRailCabin.sector(p.getX(),p.getZ(),phase);
        double a=(from+progress(phase))*STEP;
        double dx=p.getX()-x(a),dz=p.getZ()-z(a);
        double u=Math.abs(dx*Math.cos(a)-dz*Math.sin(a)),v=Math.abs(dx*Math.sin(a)+dz*Math.cos(a));
        if (u>5.1 || v>1.85 || !p.onGround()) return null;
        if (p.getY()>FLOOR+3 || p.isShiftKeyDown() || u>4.74 || v>1.68 || !inBounds(p)
                || phase>=PERIOD-1) {
            land(p,from);
            return null;
        }
        long start=now-phase;
        var trip=new Trip(from,(from+1)%COUNT,now,start,start+PERIOD);
        if (vacancy(trip,p.serverLevel(),now)>=PLACES) {
            land(p,from);
            return null;
        }
        Ride ride=new Ride(trip);
        RIDES.put(p,ride);
        return ride;
    }

    static void tick(ServerPlayer p) {
        if (HubOrbitLift.station(p.level())) {
            long tick=p.level().getGameTime();
            PARKED.put(p.serverLevel(),parked(!running(p),powered(p),tick));
        }
        Ride ride = RIDES.get(p);
        boolean inside=ride==null;
        if (inside) ride=walkIn(p);
        if (ride == null) return;
        if (!eligible(p) || !powered(p)) {
            finish(p, false);
            return;
        }
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        var trip = ride.trip;
        if (ride.seat == null) {
            if ((!inside && pad(p.getX(), p.getY(), p.getZ()) != trip.from()) || p.isPassenger() || p.isShiftKeyDown()) {
                finish(p, false);
                return;
            }
            if (now < trip.board()) {
                if (now % 10 == 0) hint(p, "Оставайтесь на платформе  ·  посадка через " + seconds(trip.board() - now));
                return;
            }
            if (!inside && (now >= trip.start() + DWELL || safePad(level, trip.from()) == null)) {
                finish(p, false);
                return;
            }
            ride.slot = vacancy(trip, level, now);
            if (ride.slot >= PLACES) {
                ride.trip = trip.nextCar();
                p.sendSystemMessage(Component.literal("Все места заняты. За вами придёт следующая капсула."));
                return;
            }
            double angle = trip.angle(now);
            Seat seat = new Seat(level, seatX(angle, ride.slot), seatZ(angle, ride.slot));
            p.setYRot(trip.from() * 45f);
            p.setXRot(0);
            if (!level.addFreshEntity(seat) || !p.startRiding(seat, true)) {
                seat.discard();
                finish(p, false);
                if (inside) land(p,trip.from());
                return;
            }
            ride.seat = seat;
            p.getPersistentData().putInt(RETURN, trip.from());
            p.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .3f, 1.6f);
        }
        if (p.getVehicle() != ride.seat || ride.seat.isRemoved() || now >= trip.arrival()) {
            finish(p, now >= trip.arrival());
            return;
        }
        double angle = trip.angle(now);
        ride.seat.setPos(seatX(angle, ride.slot), FLOOR + .35, seatZ(angle, ride.slot));
        p.fallDistance = 0;
        if (now % 20 == 0) {
            p.getPersistentData().putInt(RETURN, trip.stop(now));
            hint(p, NAMES.get(trip.to()) + "  ·  " + seconds(trip.arrival() - now) + "  ·  Shift для выхода");
        }
    }

    private static String seconds(long ticks) { return (ticks + 19) / 20 + " с"; }
    private static void hint(ServerPlayer p, String message) {
        p.displayClientMessage(Component.literal("Монорельс  ·  " + message).withStyle(ChatFormatting.AQUA), true);
    }

    private static BlockPos safePad(ServerLevel level, int stop) {
        for (BlockPos pos : BlockPos.withinManhattan(new BlockPos(X(stop), DECK, Z(stop)), 2, 0, 2)) {
            BlockPos floor = pos.below();
            if (level.getWorldBorder().isWithinBounds(pos) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())
                    && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return pos.immutable();
        }
        return null;
    }

    private static void land(ServerPlayer p, int stop) {
        BlockPos at = safePad(p.serverLevel(), stop);
        if (at == null) {
            HubProtection.toSpawn(p, p.server.overworld());
            return;
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.teleportTo(p.serverLevel(), at.getX() + .5, DECK, at.getZ() + .5, stop * 45f, 0);
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .6f, 1f);
        hint(p, NAMES.get(stop));
    }

    static void finish(ServerPlayer p, boolean arrived) {
        Ride ride = RIDES.remove(p);
        if (ride == null) return;
        if (ride.seat == null) {
            hint(p, "Посадка отменена");
            return;
        }
        boolean near = p.level() == ride.seat.level() && p.distanceToSqr(ride.seat) < 64;
        if (p.getVehicle() == ride.seat) p.stopRiding();
        ride.seat.discard();
        p.getPersistentData().remove(RETURN);
        // An external teleport takes precedence over an ordinary dismount.
        if (near && p.isAlive() && !p.isPassenger() && HubOrbitLift.station(p.level()))
            land(p, arrived ? ride.trip.to() : ride.trip.stop(p.level().getGameTime()));
    }

    static void recover(ServerPlayer p) {
        if (!p.getPersistentData().contains(RETURN)) return;
        int stop = p.getPersistentData().getInt(RETURN);
        p.getPersistentData().remove(RETURN);
        if (HubOrbitLift.station(p.level()) && stop >= 0 && stop < COUNT && Math.abs(p.getY() - FLOOR) < 4
                && Math.abs(Math.hypot(p.getX() - .5, p.getZ() - .5) - RADIUS) < 5) land(p, stop);
    }
}
