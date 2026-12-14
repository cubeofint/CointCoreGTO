package Crazer.cubeofinterest.cointcoregto;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Author;

/** Only invoked on game nodes, before the debit. The lightweight hub has no FTB Teams. */
final class HubReactorTeams {
    private HubReactorTeams() {}

    static Author capture(ServerPlayer player) {
        var api = FTBTeamsAPI.api();
        if (!api.isManagerLoaded() || api.getManager().getServer() != player.server)
            throw new IllegalStateException("FTB Teams is not ready");
        var team = api.getManager().getTeamForPlayer(player).orElse(null);
        String name = player.getGameProfile().getName();
        if (team == null || !team.isPartyTeam()) return new Author(name, null, "");
        if (!team.isValid()) throw new IllegalStateException("Invalid FTB team");
        return new Author(name, team.getId(), team.getName().getString());
    }
}
