package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubTransitTest {
    private static final ClientHubCircuits.Frame ONLINE=new ClientHubCircuits.Frame(9,9,0,24_000);

    private static class View extends ClientHubTransitArt {
        int opaque,transparent,signs,waitTime;
        long geometry;
        int parkedVertices;
        float lowest=Float.MAX_VALUE,highest=Float.MIN_VALUE;
        boolean visible(double x,double y,double z,double size) { return true; }
        void vertex(float x,float y,float z,int color) {
            if (!Float.isFinite(x+y+z)) fail("Non-finite transit vertex");
            if (y>FLOOR && Math.abs(z-.5)<5 && x>RADIUS-2) parkedVertices++;
            geometry=geometry*31+Float.floatToIntBits(x);
            geometry=geometry*31+Float.floatToIntBits(y);
            geometry=geometry*31+Float.floatToIntBits(z);
            geometry=geometry*31+color;
            lowest=Math.min(lowest,y);
            highest=Math.max(highest,y);
            if (color>>>24==255) opaque++;
            else transparent++;
        }
        void sign(double x,double y,double z,int stop,int wait) {
            assertEquals(stop,pad(x,DECK,z));
            waitTime=wait;
            assertTrue(wait>=-1 && wait<=PERIOD-CLOSE);
            signs++;
        }
    }

    @Test void bridgesHaveOneNearbyBoardingSignAndCompleteQuads() {
        for (int i=0;i<COUNT;i++) {
            View v=new View();
            v.eyeX=X(i)+.5; v.eyeY=DECK+1.6; v.eyeZ=Z(i)+.5;
            v.scene(387,.5f,v.eyeX,v.eyeY,v.eyeZ,ONLINE);
            assertEquals(1,v.signs);
            assertEquals(waitTicks(387),v.waitTime);
            assertTrue(v.opaque>1000);
            assertTrue(v.transparent>0);
            assertEquals(0,v.opaque%4);
            assertEquals(0,v.transparent%4);
        }
    }

    private static View stop(int stage,int tick) {
        View v=new View();
        v.eyeX=RADIUS+.5; v.eyeY=DECK+1.6; v.eyeZ=.5;
        v.scene(tick,0,v.eyeX,v.eyeY,v.eyeZ,new ClientHubCircuits.Frame(stage,stage,0,-1));
        assertEquals(1,v.signs);
        assertTrue(v.opaque>1000);
        return v;
    }

    @Test void restoringPowerMidTripDoesNotTeleportParkedCars() {
        var v=stop(3,180);
        v.parkedVertices=0;
        v.scene(240,0,v.eyeX,v.eyeY,v.eyeZ,new ClientHubCircuits.Frame(4,3,2000,-1));
        assertTrue(v.parkedVertices>0);
        assertEquals(0,stop(4,240).parkedVertices);
        v.geometry=0;
        v.scene(PERIOD+40,0,v.eyeX,v.eyeY,v.eyeZ,new ClientHubCircuits.Frame(4,3,2000,-1));
        assertEquals(stop(4,PERIOD+40).geometry,v.geometry);
    }

    @Test void trainWaitsAtTheStationUntilUHV() {
        var parked=stop(0,0);
        assertEquals(-1,parked.waitTime);
        assertEquals(parked.geometry,stop(3,240).geometry);
        assertEquals(waitTicks(240),stop(4,240).waitTime);
        assertNotEquals(stop(4,0).geometry,stop(4,240).geometry);
    }

    private static View traffic(int stage,int launch) {
        var v=new View();
        v.eyeY=120;
        v.shipping(32,stage,launch);
        assertEquals(0,v.opaque%4);
        assertEquals(0,v.transparent%4);
        return v;
    }

    @Test void emptyBerthPrecedesShuttlesAndHeavyShipsAndFlybyIsTransient() {
        for (int i=0;i<5;i++) assertEquals(0,traffic(i,-1).opaque);
        var idle=traffic(5,-1);
        assertTrue(idle.opaque>0 && idle.highest<130);
        assertTrue(traffic(6,-1).opaque>idle.opaque);
        assertTrue(traffic(7,-1).opaque>traffic(6,-1).opaque);
        assertTrue(traffic(8,-1).opaque>traffic(7,-1).opaque);
        assertTrue(traffic(8,15_000).lowest>100);
        var dawn=traffic(8,18_500);
        var after=traffic(9,24_000);
        assertTrue(dawn.lowest<55 && after.lowest<55);
        assertTrue(dawn.highest>210 && after.highest<210);
        assertTrue(dawn.opaque>after.opaque);
    }

    @Test void onlyRepairDronesWorkBeforeTheChargersComeBack() {
        var low=new View();
        var restored=new View();
        low.eyeY=restored.eyeY=114;
        low.eyeZ=restored.eyeZ=125;
        low.drones(16,0,113,125,false,true);
        restored.drones(16,0,113,125,true,true);
        assertTrue(low.opaque>0 && low.transparent>0);
        assertTrue(restored.opaque>low.opaque);
    }

    @Test void finiteAtChargeScanWeldJumpUnloadDepartureAndHourBoundary() {
        for (int t:new int[]{0,3,7,10,15,19,21,26,30,35,59,61,66,79,82,119,3599,3600}) {
            View v=new View();
            v.eyeX=-4; v.eyeY=114; v.eyeZ=127;
            v.scene(t*20L,.25f,v.eyeX,v.eyeY,v.eyeZ,ONLINE);
            assertEquals(0,v.signs);
            assertTrue(v.opaque>0 && v.transparent>0);
            assertEquals(0,v.opaque%4);
            assertEquals(0,v.transparent%4);
        }
    }
}
