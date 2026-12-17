package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubOrbitLift.*;
import static org.junit.jupiter.api.Assertions.*;

class HubOrbitLiftTest {
    @Test void onlyBoardAtTheMarkedCircle() {
        for (HubOrbitLift pad : values()) {
            assertTrue(pad.inside(pad.x + .5, 112, 116.5));
            assertTrue(pad.inside(pad.x + 2.5, 113.25, 116.5));
            assertFalse(pad.inside(pad.x + 2.5, 112, 118.5));
            assertFalse(pad.inside(pad.x + .5, 111, 116.5));
            assertFalse(pad.inside(pad.x + .5, 114, 116.5));
            assertFalse(pad.inside(.5, 112, 145.5));
        }
    }

    @Test void oneDeparturePerVisitEvenAfterFailure() {
        var ride = new Ride(NORMAL);
        for (int i=1; i<DURATION; i++) assertFalse(ride.depart());
        assertTrue(ride.active());
        assertTrue(ride.depart());
        assertFalse(ride.active());
        for (int i=0; i<200; i++) assertFalse(ride.depart());
        var denied = new Ride(EXPERT);
        denied.reject();
        assertFalse(denied.active());
        assertFalse(denied.depart());
    }

    @Test void respectTheRealNodeIdsAndProfile() {
        var settings = new HubConfig.Settings("central","central","green","Hub","",30,
                "amber","green",true,List.of(),false);
        assertEquals("green", NORMAL.destination(settings));
        assertEquals("amber", EXPERT.destination(settings));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(
                settings,null,EXPERT.destination(settings),"green",true));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(
                settings,null,EXPERT.destination(settings),"amber",false));
        assertDoesNotThrow(() -> assertEquals("amber",HubStore.requestedGameDestination(
                settings,null,EXPERT.destination(settings),"amber",true)));
    }

    @Test void openingTheGuideDisarmsEvenTheLastTickOfDeparture() {
        var ride = new Ride(EXPERT);
        for (int i=1;i<DURATION;i++) assertFalse(ride.depart());
        ride.inspect();
        assertFalse(ride.active());
        for (int i=0;i<200;i++) assertFalse(ride.depart());
        ride.reject();
        assertFalse(ride.active());
        assertFalse(ride.depart());
    }

    @Test void fallRecoveryKeepsTheLowerDeckAndInspectionAccessible() {
        assertFalse(rescue(112,false,false));
        assertFalse(rescue(104,false,false));
        assertTrue(rescue(102.99,false,false));
        assertFalse(rescue(65,true,false));
        assertTrue(rescue(61,true,false));
        assertFalse(rescue(-64,false,true));
    }
}
