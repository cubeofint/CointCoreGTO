package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ZenithRegistry.Site;
import Crazer.cubeofinterest.cointcoregto.industry.ZenithMachine;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;
import java.util.UUID;

/** Server-thread gate for real GT controllers. No tickets, player-login cache or chunk scans. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID)
public final class ZenithLimit {
    private static final String RETRY = "Зенит · Данные команды FTB ещё недоступны. Повтори попытку.";
    private static final String DIFFERENT = "Зенит · Владельцы контроллера и МЭ-приёмника должны быть в одной команде.";
    private ZenithLimit() {}

    private static ZenithRegistry data(ServerLevel world) {
        return world.getServer().overworld().getDataStorage().computeIfAbsent(
                ZenithRegistry::load, ZenithRegistry::new, "cointcoregto_zenith");
    }

    private static Site site(ServerLevel world, BlockPos pos) {
        return new Site(world.dimension().location().toString(), pos.asLong());
    }

    private static Set<UUID> members(ServerLevel world, UUID owner) {
        var api = FTBTeamsAPI.api();
        if (!api.isManagerLoaded() || api.getManager().getServer() != world.getServer()) return Set.of();
        var team = api.getManager().getTeamForPlayerID(owner).orElse(null);
        if (team == null || !team.isValid()) return Set.of();
        if (!team.isPartyTeam()) return Set.of(owner);
        var ids = team.getMembers();
        return ids.contains(owner) ? Set.copyOf(ids) : Set.of();
    }

    private static boolean missing(ServerLevel world, Site site) {
        var key = ResourceLocation.tryParse(site.dimension());
        if (key == null) return false;
        var level = world.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, key));
        if (level == null) return false;
        var pos = BlockPos.of(site.position());
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && !chunk.getBlockState(pos).is(ZenithMachine.machine().get());
    }

    private static String conflict(ServerLevel world, Site site, Set<UUID> team) {
        if (team.isEmpty()) return RETRY;
        var first = data(world).conflict(site, team, s -> missing(world, s));
        return message(first);
    }

    private static String message(Site first) {
        if (first == null) return "";
        return "Зенит · У команды уже есть контроллер · " + first.dimension() + " · "
                + BlockPos.of(first.position()).toShortString() + ". Для переноса сними его.";
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel world) || !(event.getEntity() instanceof ServerPlayer player)
                || ZenithMachine.machine() == null || !event.getPlacedBlock().is(ZenithMachine.machine().get())) return;
        var here = site(world, event.getPos());
        String reason = conflict(world, here, members(world, player.getUUID()));
        if (!reason.isEmpty()) {
            event.setCanceled(true);
            player.sendSystemMessage(Component.literal(reason));
            return;
        }
        data(world).remember(here, player.getUUID());
    }

    public static void loaded(ZenithMachine machine) {
        if (machine.getLevel() instanceof ServerLevel world && world.getServer().isSameThread()
                && machine.getOwnerUUID() != null && !machine.getHolder().isRemoved())
            data(world).remember(site(world, machine.getPos()), machine.getOwnerUUID());
    }

    public static void removed(ZenithMachine machine) {
        if (machine.getLevel() instanceof ServerLevel world && world.getServer().isSameThread())
            data(world).remove(site(world, machine.getPos()));
    }

    /** GT also checks shapes on worker threads and in simulated worlds. Only the server commits a formation. */
    public static String formation(ZenithMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel world) || !world.getServer().isSameThread()) return "";
        if (machine.getHolder().isRemoved() || !world.hasChunkAt(machine.getPos())
                || world.getBlockEntity(machine.getPos()) != machine.getHolder()) return RETRY;
        var here = site(world, machine.getPos());
        var registry = data(world);
        registry.remember(here, machine.getOwnerUUID());
        var owner = registry.owner(here);
        // Ownerless structures can still be previewed. First access binds to the actual AE port owner.
        return owner == null ? "" : conflict(world, here, members(world, owner));
    }

    record Access(String reason, Set<UUID> team) {
        Access(String denied) { this(denied, Set.of()); }
        boolean allowed() { return reason.isEmpty(); }

        void launched(ServerLevel world, ZenithTier tier) {
            data(world).launch(team, world.getServer().overworld().getGameTime(), tier.ticks());
        }
    }

    static Access access(ServerPlayer actor, ZenithMachine machine, UUID portOwner, boolean checkFlight) {
        return check(actor, machine, portOwner, checkFlight, true);
    }

    // The diagnostics list contains only the viewer's own ports. Opening it should
    // neither bind a controller without an owner nor retire an older registration.
    static Access inspect(ServerPlayer actor, ZenithMachine machine, boolean checkFlight) {
        return check(actor, machine, actor.getUUID(), checkFlight, false);
    }

    private static Access check(ServerPlayer actor, ZenithMachine machine, UUID portOwner, boolean checkFlight,
                                boolean bind) {
        var world = actor.serverLevel();
        if (machine == null || machine.getLevel() != world || !world.getServer().isSameThread()
                || machine.getHolder().isRemoved() || !world.hasChunkAt(machine.getPos())
                || world.getBlockEntity(machine.getPos()) != machine.getHolder()) return new Access(RETRY);
        var team = members(world, actor.getUUID());
        if (team.isEmpty()) return new Access(RETRY);
        if (portOwner == null || !team.contains(portOwner)) return new Access(DIFFERENT);
        var registry = data(world);
        var here = site(world, machine.getPos());
        UUID owner = registry.owner(here);
        if (owner == null) {
            owner = machine.getOwnerUUID();
            if (owner == null) owner = portOwner;
            if (bind && (machine.getOwnerUUID() != null || machine.isFormed())) registry.remember(here, owner);
        }
        if (!team.contains(owner)) return new Access(DIFFERENT);
        String reason = bind ? conflict(world, here, team) : message(registry.conflict(here, team, s -> false));
        if (!reason.isEmpty()) return new Access(reason);
        if (checkFlight) {
            long remaining = registry.remaining(team, world.getServer().overworld().getGameTime());
            if (remaining > 0) return new Access("Зенит · Дождись возвращения платформы команды · "
                    + (remaining + 19) / 20 + " с.");
        }
        return new Access("", team);
    }
}
