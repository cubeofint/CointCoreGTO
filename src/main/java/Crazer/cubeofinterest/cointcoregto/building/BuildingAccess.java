package Crazer.cubeofinterest.cointcoregto.building;

import Crazer.cubeofinterest.cointcoregto.ClusterTestModule;
import Crazer.cubeofinterest.cointcoregto.ClusterTransferGuard;
import dev.ftb.mods.ftbchunks.api.ClaimedChunk;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.luckperms.api.LuckPermsProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

final class BuildingAccess {
    static final String PERMISSION = "cointcoregto.command.dset";

    private BuildingAccess() {}

    static boolean hasPermission(ServerPlayer player) {
        if (player == null) return false;
        try {
            return LuckPermsAccess.allowed(player);
        } catch (RuntimeException | LinkageError unavailable) {
            // Deliberately do not use CointCoreGTO.hasPermissionNode: its fallback grants access to OP.
            return false;
        }
    }

    static void checkPlayer(ServerPlayer player, ServerLevel level) {
        require(BuildingConfig.enabled(), "//dset отключён в конфиге");
        require(player != null && !player.hasDisconnected() && player.isAlive(), "Игрок вышел или погиб");
        require(level != null && player.serverLevel() == level, "Игрок сменил измерение");
        require(hasPermission(player), "Нет permission " + PERMISSION);
        require(!player.isSpectator() && player.mayBuild(), "Режим игры не разрешает строительство");
        require(!ClusterTransferGuard.isLocked(player), "Идёт кластерный переход");
        require(!ClusterTestModule.shouldSkipDimensionTick(level), "Измерение заморожено кластером");
    }

    static void checkPosition(ServerPlayer player, ServerLevel level, BlockPos pos) {
        checkPlayer(player, level);
        require(!level.isOutsideBuildHeight(pos), "Позиция вне высоты мира: " + pos.toShortString());
        require(level.getWorldBorder().isWithinBounds(pos), "Позиция вне границы мира: " + pos.toShortString());
        require(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null,
                "Чанк не загружен: " + pos.toShortString());
        int radius = level.getServer().getSpawnProtectionRadius();
        BlockPos spawn = level.getSharedSpawnPos();
        // Vanilla's player-dependent query exempts OP. Dset intentionally also checks the geometric area.
        boolean spawnArea = level.dimension().equals(Level.OVERWORLD) && radius > 0
                && Math.max(Math.abs((long) pos.getX() - spawn.getX()), Math.abs((long) pos.getZ() - spawn.getZ())) <= radius;
        require(!spawnArea && !level.getServer().isUnderSpawnProtection(level, pos, player)
                        && level.mayInteract(player, pos) && player.mayInteract(level, pos),
                "Строительство запрещено защитой спавна или мира: " + pos.toShortString());
        require(ownsClaim(player, level, pos), "Нужен приват вашей FTB-команды и действительное членство: " + pos.toShortString());
    }

    private static boolean ownsClaim(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!ModList.get().isLoaded("ftbchunks") || !ModList.get().isLoaded("ftbteams")) return false;
        try {
            return FtbAccess.owns(player, level, pos);
        } catch (RuntimeException | LinkageError unavailable) {
            throw new Denied("FTB Chunks/Teams недоступны; изменение запрещено");
        }
    }

    static void require(boolean value, String message) {
        if (!value) throw new Denied(message);
    }

    static final class Denied extends RuntimeException {
        Denied(String message) { super(message, null, false, false); }
    }

    // Lazy nested classes keep optional APIs out of class initialization when their mods are absent.
    private static final class LuckPermsAccess {
        static boolean allowed(ServerPlayer player) {
            return LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class)
                    .getPermissionData(player).checkPermission(PERMISSION).asBoolean();
        }
    }

    private static final class FtbAccess {
        static boolean owns(ServerPlayer player, ServerLevel level, BlockPos pos) {
            if (!FTBChunksAPI.api().isManagerLoaded() || !FTBTeamsAPI.api().isManagerLoaded()) return false;
            if (FTBTeamsAPI.api().getManager().getServer() != level.getServer()) return false;
            Team active = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElse(null);
            ClaimedChunk claim = FTBChunksAPI.api().getManager().getChunk(new ChunkDimPos(level, pos));
            // No unclaimed personal-dimension fallback: there is no verified public team-owner API here.
            if (active == null || claim == null || claim.getTeamData() == null) return false;
            Team owner = claim.getTeamData().getTeam();
            return owner != null && active.isValid() && owner.isValid()
                    && active.getId().equals(owner.getId())
                    && member(active, player) && member(owner, player);
        }

        private static boolean member(Team team, ServerPlayer player) {
            return BuildingMembership.member(player.getUUID(), team.getId(), team.getOwner(), team.isPlayerTeam(),
                    team.getRankForPlayer(player.getUUID()).isMemberOrBetter(), team.getMembers().contains(player.getUUID()));
        }
    }
}
