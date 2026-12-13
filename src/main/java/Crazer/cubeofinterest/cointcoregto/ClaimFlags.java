package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ClaimRules.Flag;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.ftb.mods.ftbchunks.api.ChunkTeamData;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;
import org.apache.logging.log4j.LogManager;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class ClaimFlags {
    private ClaimFlags() {}

    public static final Component NO_ENTRY = Component.literal("В этот регион могут входить только участники команды.");
    public static final SimpleCommandExceptionType ENTRY_ERROR = new SimpleCommandExceptionType(NO_ENTRY);
    private static final String STORAGE = "cointcoregto_claim_flags";

    static ClaimRules rules(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(ClaimRules::load, ClaimRules::new, STORAGE);
    }

    // Only consult the FTB claim index, never load terrain to look up an owner.
    static ChunkTeamData restricted(ServerLevel level, BlockPos pos, Flag flag) {
        if (level == null || level.dimension().location().getNamespace().equals("runeveilduels")) return null;
        ClaimRules data = rules(level);
        if (!data.active(flag) || !ModList.get().isLoaded("ftbchunks") || !FTBChunksAPI.api().isManagerLoaded()) return null;
        var claim = FTBChunksAPI.api().getManager().getChunk(new ChunkDimPos(level, pos));
        if (claim == null) return null;
        var owner = claim.getTeamData();
        return data.restricted(owner.getTeam().getId(), flag) ? owner : null;
    }

    public static boolean entryDenied(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player instanceof FakePlayer) return false;
        var owner = restricted(level, pos, Flag.ENTRY);
        return owner != null && !owner.isTeamMember(player.getUUID())
                && !CointCoreGTO.hasLuckPermsPermissionOnly(player, Flag.ENTRY.permission + ".bypass");
    }

    public static boolean rejectEntry(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!entryDenied(player, level, pos)) return false;
        player.displayClientMessage(NO_ENTRY, true);
        return true;
    }

    public static boolean preventFire(ServerLevel level, BlockPos pos) {
        return restricted(level, pos, Flag.FIRE) != null;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!ModList.get().isLoaded("ftbchunks") || !ModList.get().isLoaded("ftbteams")) return;
        var root = Commands.literal("claimflag").executes(ctx -> show(ctx.getSource().getPlayerOrException()));
        for (Flag flag : Flag.values()) {
            root.then(Commands.literal(flag.key)
                    .then(Commands.literal("allow").executes(ctx -> change(ctx.getSource().getPlayerOrException(), flag, false)))
                    .then(Commands.literal("deny").executes(ctx -> change(ctx.getSource().getPlayerOrException(), flag, true))));
        }
        event.getDispatcher().register(root);
    }

    private static Team ownTeam(ServerPlayer player) {
        if (FTBTeamsAPI.api().isManagerLoaded()) {
            Team team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElse(null);
            if (team != null && team.isValid() && !team.isServerTeam()
                    && (player.getUUID().equals(team.getOwner()) || team.getRankForPlayer(player.getUUID()).isMemberOrBetter())) {
                return team;
            }
        }
        player.sendSystemMessage(Component.literal("§cНе удалось определить вашу команду FTB."));
        return null;
    }

    private static int show(ServerPlayer player) {
        Team team = ownTeam(player);
        if (team == null) return 0;
        var data = rules(player.serverLevel());
        player.sendSystemMessage(Component.literal("§6Флаги всех приватов вашей команды на этом сервере"));
        for (Flag flag : Flag.values()) {
            boolean deny = data.restricted(team.getId(), flag);
            var row = Component.literal("§f" + flag.title + (deny ? " §cзапрещено" : " §7по правилам сервера"));
            if (CointCoreGTO.hasLuckPermsPermissionOnly(player, flag.permission)) {
                String cmd = "/claimflag " + flag.key + (deny ? " allow" : " deny");
                row.append(Component.literal(deny ? " §a[Разрешить]" : " §e[Запретить]")
                        .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))));
            }
            player.sendSystemMessage(row);
        }
        return 1;
    }

    private static int change(ServerPlayer player, Flag flag, boolean restrict) {
        Team team = ownTeam(player);
        if (team == null) return 0;
        if (!CointCoreGTO.hasLuckPermsPermissionOnly(player, flag.permission)) {
            player.sendSystemMessage(Component.literal("§cНет права изменять этот флаг."));
            return 0;
        }
        ClaimRules data = rules(player.serverLevel());
        if (data.restricted(team.getId(), flag) != restrict) {
            data.set(team.getId(), flag, restrict);
            LogManager.getLogger("CointCoreGTO:Claims").info("{} changed {} for team {} to {}",
                    player.getGameProfile().getName(), flag.key, team.getId(), restrict ? "deny" : "allow");
        }
        return show(player);
    }
}
