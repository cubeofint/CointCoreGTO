package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubEchoClock.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubArrivalArt.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubEchoTest {
    @Test void allAnomaliesFollowPhysicalStagesAndWorldTimeAcrossClients() {
        for (int n=0;n<=9;n++) {
            var seen=EnumSet.noneOf(Event.class);
            for (long tick=0;tick<20_000;tick++) for (boolean umbra:new boolean[]{false,true}) {
                Window w=at(tick,n,umbra);
                if (w==null) continue;
                seen.add(w.event());
                assertEquals(umbra,w.event()==Event.UMBRA);
                assertTrue(w.event().threshold<=n);
                assertEquals(w,at(tick,9,umbra));
                assertTrue(w.active(tick));
                assertEquals(w,at(w.start(),n,umbra));
                assertEquals(w,at(w.start()+w.event().duration-1,n,umbra));
                assertNull(at(w.start()+w.event().duration,n,umbra));
            }
            for (Event e:Event.values()) assertEquals(e.threshold<=n,seen.contains(e));
        }
    }

    @Test void theSignalHasThreeShortTapsAndOneSustainedLight() {
        var notes=new ArrayList<Integer>();
        for (int i=0;i<80;i++) {
            if (note(i)!=0) {
                notes.add(note(i));
                assertTrue(lit(i));
                assertFalse(lit(i-1));
            }
        }
        assertEquals(List.of(1,1,1,2),notes);
        assertFalse(lit(16));
        assertTrue(lit(61));
        assertFalse(lit(70));
        assertEquals(0,fade(0,200));
        assertEquals(0,fade(200,200));
        assertEquals(1,fade(95,200));
    }

    @Test void shuttleCannotRevealWorldBeforeTheAirlockCloses() {
        assertTrue(distance(0)>600);
        for (int i=0;i<FINISH;i+=10) {
            assertTrue(distance(i)>=distance(i+10));
            assertTrue(door(i)>=0 && door(i)<=1);
            if (i<DOCK) assertEquals(0,door(i));
            if (i>=SEALED && i<=OPEN) assertEquals(1,door(i));
        }
        assertEquals(0,door(FINISH));
        assertTrue(status(0).contains("4%"));
        assertFalse(status(1).contains("4%"));
        assertTrue(status(9).contains("в сети"));
        assertTrue(skip(221,164,180));
        assertFalse(skip(0,0,180));
    }

    @Test void everyHullVertexIsBetweenSkyAndCockpitAndNearerFacesWin() {
        for(int ms=0;ms<SEALED;ms+=400) {
            double range=distance(ms);
            float previous=-250;
            for (int w=-135;w<range-12 && w<135;w++) {
                float depth=ClientHubSilhouette.depth(range,range-w);
                assertTrue(depth>previous && depth<0);
                previous=depth;
            }
        }
    }

    @Test void geometryAndControlsSurviveAspectRatiosAndPhaseChanges() {
        var hull=new ClientHubSilhouette(ClientHubSilhouette.Shape.HORIZON);
        var canvas=new ClientHubHorizonArt.Canvas() {
            public void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color) {
                assertTrue(Float.isFinite(x+y+a+b+c+d+u+v));
            }
            public void label(String text,int x,int y,int width,float size,int color,boolean bold,int align) {
                assertTrue(x>=-290 && x+width<=290);
            }
            public void face(UUID p,int x,int y,int size) { fail("Unexpected player"); }
        };
        for (int stage:new int[]{0,5,9}) for (int ms:new int[]{0,5200,9600,12100,DOCK,SEALED,OPEN,16800}) {
            var art=new ClientHubArrivalArt(hull,"Crazer",stage,ms,290,185,false);
            art.glass(canvas);
            art.ink(canvas);
        }
        for (var shape:ClientHubSilhouette.Shape.values()) {
            var model=new ClientHubSilhouette(shape);
            model.draw(canvas,0,0,100,650,.24,.44,0,.5f,true,1);
        }
    }
}
