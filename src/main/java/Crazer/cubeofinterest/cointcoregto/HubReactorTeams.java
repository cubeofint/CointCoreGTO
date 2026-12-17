package Crazer.cubeofinterest.cointcoregto;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Author;

/** Only invoked on game nodes, before the debit. The lightweight hub has no FTB Teams. */
final class HubReactorTeams {
    private HubReactorTeams() {}

    static String leader(ServerPlayer player,Author author) {
        if(author.team()==null)return "solo";
        var team=FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElseThrow();
        if(!author.team().equals(team.getId()) || team.getOwner()==null || new java.util.UUID(0,0).equals(team.getOwner()))
            throw new IllegalStateException("Missing FTB team leader");
        return team.getOwner().toString();
    }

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
