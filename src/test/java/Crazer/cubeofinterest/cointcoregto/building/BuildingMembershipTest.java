package Crazer.cubeofinterest.cointcoregto.building;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildingMembershipTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PARTY = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID NIL = new UUID(0, 0);

    @Test
    void acceptsSoloOwnerWithoutMemberMapOrOwnerField() {
        assertTrue(BuildingMembership.member(PLAYER, PLAYER, NIL, true, true, false));
        assertFalse(BuildingMembership.member(PLAYER, PARTY, NIL, true, true, false));
    }

    @Test
    void requiresActualPartyMembershipOrRankedOwner() {
        assertTrue(BuildingMembership.member(PLAYER, PARTY, NIL, false, true, true));
        assertTrue(BuildingMembership.member(PLAYER, PARTY, PLAYER, false, true, false));
        assertFalse(BuildingMembership.member(PLAYER, PARTY, NIL, false, true, false));
        assertFalse(BuildingMembership.member(PLAYER, PLAYER, NIL, false, true, false));
    }

    @Test
    void neverAcceptsAllyGuestOrInviteEvenWithInconsistentMembershipMetadata() {
        assertFalse(BuildingMembership.member(PLAYER, PARTY, PLAYER, false, false, true));
        assertFalse(BuildingMembership.member(PLAYER, PLAYER, NIL, true, false, false));
        assertFalse(BuildingMembership.member(null, null, null, true, true, true));
    }
}
