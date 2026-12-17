package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitPower;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubCircuits.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubCircuitsTest {
    @Test void departuresAndDockNumbersStayOnEmergencyPower() {
        for (int side : new int[]{-1,1}) {
            assertTrue(safetyLight(26*side,10,102));
            assertTrue(safetyLight(24*side,0,116));
            assertTrue(safetyLight(14*side,14,112));
            assertTrue(safetyLight(24*side,0,122));
            assertTrue(safetyLight(7*side,0,134));
            assertFalse(safetyLight(7*side,1,134));
            assertTrue(safetyLight(97*side,-4,29));
            assertFalse(safetyLight(24*side,18,116));
            assertFalse(safetyLight(0,22,102));
        }
    }

    @Test void allNineCircuitsAndBothDockApproaches() {
        int[][] points={{15,116},{97,0},{120,120},{183,0},{120,-120},{0,-145},{232,0},{0,232},{0,0}};
        for (int i=0;i<points.length;i++) {
            assertEquals(i+1,sector(points[i][0],points[i][1]));
            assertEquals(i+1,sector(-points[i][0],points[i][1]));
        }
    }

    @Test void previewNeverWritesBackToLiveProgress() {
        var clock=new ClientHubCircuits();
        assertTrue(clock.at(0).steady());
        clock.receive(new HubOrbitPower(1,-1),10);
        clock.preview(10,20);
        for (int i=0;i<=8;i++) assertEquals(i,clock.at(20+i*3000).circuits());
        clock.receive(new HubOrbitPower(3,-1),24500);
        assertEquals(0,clock.at(27020).launch());
        assertEquals(9,clock.at(51020).circuits());
        assertFalse(clock.previewing(60020));
        assertEquals(3,clock.at(60020).circuits());
        clock.preview(11,61000);
        assertEquals(1,clock.at(72000).blackout());
        clock.preview(-1,72001);
        assertEquals(3,clock.at(72001).circuits());
        assertEquals(-1,clock.at(72001).launch());
    }

    @Test void stationDefaultsToEmergencyWhileOtherDimensionsKeepTheNeutralFrame() {
        assertFalse(Frame.OFF.active());
        assertEquals(0,Frame.OFF.onStation().circuits());
        for (int stage=0;stage<=9;stage++) {
            var f=new Frame(stage,stage,10_000,-1);
            assertEquals(stage>=1?1:0,f.power(1,125));
            assertEquals(stage>=5?1:0,f.power(2,97));
            assertEquals(stage>=3?1:0,f.power(1,180));
            assertEquals(stage>=3?1:0,f.power(2,55));
            for (int sector=3;sector<=8;sector++) assertEquals(stage>=3?1:0,f.power(sector,230));
            assertEquals(stage==9?1:0,f.power(9,0));
            assertEquals(stage>=4,Crazer.cubeofinterest.cointcoregto.HubStationSystems.rail(stage));
        }
    }

    @Test void localRailTrialStartsAtUhvAndStopsOnLive() {
        var clock=new ClientHubCircuits();
        for (int mode : new int[]{-1,0,1,2,3,4,5,6,7,8,9,10,11}) {
            clock.preview(mode,100);
            for (long now : new long[]{100,12_099,12_100,40_000,60_099,60_100}) {
                assertEquals(clock.at(now).circuits()>=4, clock.previewing(now) && now>=clock.railFrom());
                assertFalse(clock.liveAt(now).active());
            }
        }
    }

    @Test void pulseTravelsAlongAllEightBridgesThenAroundTheRim() {
        for (int i=0;i<8;i++) {
            double a=i*Math.PI/4;
            assertEquals(231,waveDistance(231*Math.cos(a),231*Math.sin(a)),.01);
            double b=a+Math.PI/8;
            float rim=waveDistance(231*Math.cos(b),231*Math.sin(b));
            assertTrue(rim>320 && rim<323);
            var arrival=new Frame(8,8,0,16696);
            assertEquals(1,arrival.wave(231));
            assertEquals(0,arrival.wave(rim));
            assertEquals(1,new Frame(8,8,0,19_000).power(7,rim));
        }
    }

    @Test void heartbeatCannotRestartWaveOrSectorFade() {
        var clock=new ClientHubCircuits();
        clock.receive(new HubOrbitPower(0,-1),0);
        clock.receive(new HubOrbitPower(2,-1),2000);
        assertEquals(0,clock.at(2000).power(1,97));
        clock.receive(new HubOrbitPower(2,-1),2700);
        assertEquals(1,clock.at(3350).power(1,97));
        assertEquals(0,clock.at(3350).power(3,97));
        clock.receive(new HubOrbitPower(8,9000),4000);
        clock.receive(new HubOrbitPower(8,11080),6000);
        assertEquals(1,clock.at(6000).blackout());
        assertEquals(0,clock.at(6000).power(1,116));
        assertEquals(1,clock.at(8000).wave(0));
        assertEquals(1,clock.at(9500).power(9,0));
        assertEquals(0,clock.at(9500).power(7,231));
        assertEquals(1,clock.at(11696).wave(231));
        assertEquals(1,clock.at(12600).power(7,231));
        assertTrue(clock.at(19000).steady());
    }

    @Test void lateJoinOrReconnectDoesNotReplayCompletedLaunch() {
        var clock=new ClientHubCircuits();
        clock.receive(new HubOrbitPower(8,16600),50);
        assertEquals(1,clock.at(50).power(9,0));
        assertEquals(1,clock.at(50).wave(225));
        clock.receive(HubOrbitPower.ONLINE,7500);
        assertTrue(clock.at(7500).steady());
        assertEquals(0,clock.at(7500).wave(225));
        clock.receive(HubOrbitPower.OFFLINE,8000);
        assertFalse(clock.at(8000).active());
        assertEquals(1,clock.at(8000).power(7,231));
    }
}
