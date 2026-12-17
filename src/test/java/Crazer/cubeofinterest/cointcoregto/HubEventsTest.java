package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HubEventsTest {
    @Test void onlyOperatorsAndEventsStaffCanBuildOnTheStation() {
        assertFalse(HubProtection.stationBuilder(false,false,false));
        assertTrue(HubProtection.stationBuilder(true,false,false));
        assertTrue(HubProtection.stationBuilder(false,true,false));
        assertFalse(HubProtection.stationBuilder(true,true,true));
    }

    @Test
    void paidPassCannotExtendBuildingRightsAndEventsCannotGrantReservedSlots() {
        var pass = new HubStore.ExpertGrant(1000, 1000);
        var events = new HubStore.ExpertGrant(100, 0, 100);
        var admin = new HubStore.ExpertGrant(Long.MAX_VALUE, 0);
        assertFalse(pass.eventsAt(1));
        assertFalse(admin.eventsAt(1));
        assertEquals(0, events.merge(admin).reservedUntilMs());
        var combined = events.merge(pass);
        assertTrue(combined.eventsAt(99));
        assertFalse(combined.eventsAt(100));
        assertEquals(1000, combined.reservedUntilMs());
        assertEquals(combined, pass.merge(events));
        assertFalse(new HubStore.ExpertGrant(10, 0, 1000).eventsAt(10));
    }

    @Test
    void modeAliasesAreSelfOnlyAndLobbyOnly() {
        assertEquals("creative", HubEvents.alias("gm 1", true));
        assertEquals("survival", HubEvents.alias("gamemode survival", true));
        assertEquals("", HubEvents.alias("gamemode creative", false));
        assertEquals("", HubEvents.alias("gm 1", false));
        assertEquals("", HubEvents.alias("gamemode creative @a", true));
        assertEquals("", HubEvents.alias("gm spectator", true));
        assertEquals("", HubEvents.alias("god Steve", false));
        assertEquals("fly", HubEvents.alias("fly", false));
    }

    @Test
    void buildingPermissionsAreNarrow() {
        assertTrue(HubWorldEdit.allows(true, true, "worldedit.region.set"));
        assertTrue(HubWorldEdit.allows(true, true, "worldedit.wand"));
        assertFalse(HubWorldEdit.allows(false, true, "worldedit.wand"));
        assertFalse(HubWorldEdit.allows(true, false, "worldedit.wand"));
        assertFalse(HubWorldEdit.allows(true, true, "worldedit.history.undo.other"));
        assertFalse(HubWorldEdit.allows(true, true, "worldedit.scripting.execute"));
        assertFalse(HubWorldEdit.allows(true, true, "worldedit.*"));
    }
}
