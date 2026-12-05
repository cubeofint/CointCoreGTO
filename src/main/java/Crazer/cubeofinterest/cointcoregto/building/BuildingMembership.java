package Crazer.cubeofinterest.cointcoregto.building;

import java.util.UUID;

/** FTB PlayerTeam overrides rank by team ID, but can have an empty member map and NIL getOwner(). */
final class BuildingMembership {
    private BuildingMembership() {}

    static boolean member(UUID player, UUID team, UUID owner, boolean personalTeam, boolean memberRank, boolean listed) {
        return player != null && memberRank
                && (listed || player.equals(owner) || personalTeam && player.equals(team));
    }
}
