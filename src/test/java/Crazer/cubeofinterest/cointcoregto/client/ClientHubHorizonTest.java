package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubHorizon.View;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubHorizonTest {
    @Test void contactsAreRemovedAndEmergencyDropoutsFadeWithCircuits() {
        var mask=ClientHubHologram.surface(List.of(new Part(-1,0,0,"a",0,1),new Part(0,0,0,"b",2,3),
                new Part(0,1,0,"c",1,5),new Part(0,1,1,"d",1,6)));
        assertArrayEquals(new byte[]{62,57,39,31},mask);
        assertTrue(ClientHubHologram.intensity(0,0)<.1f);
        assertTrue(ClientHubHologram.intensity(1,0)>ClientHubHologram.intensity(0,0));
        assertTrue(ClientHubHologram.intensity(4,0)>.7f);
        assertTrue(ClientHubHologram.intensity(0,700)>.7f);
    }

    @Test void installedPartsEmitNoVerticesAndLightReturnsWhenRemoved() {
        var parts=List.of(new Part(-1,0,0,"a",0,1),new Part(0,0,0,"b",1,2));
        var sides=ClientHubHologram.surface(parts);
        var installed=new BitSet();
        var vertices=new ArrayList<Integer>();
        ClientHubHologram.Vertex out=(x,y,z,rgb,a)->vertices.add(rgb);
        installed.set(0);
        ClientHubHologram.emit(parts,sides,installed,0,2,out);
        assertEquals(40,vertices.size());
        assertTrue(vertices.stream().allMatch(rgb->rgb==0xffb051));
        installed.set(1);
        vertices.clear();
        ClientHubHologram.emit(parts,sides,installed,0,2,out);
        assertTrue(vertices.isEmpty());
        installed.clear(0);
        ClientHubHologram.emit(parts,sides,installed,0,2,out);
        assertEquals(40,vertices.size());
        assertTrue(vertices.stream().allMatch(rgb->rgb==0x31caff));
    }

    @Test void lockedChannelsNeverShowTextOnWorldPanelOrInspector() {
        var labels=new ArrayList<String>();
        var art=new ClientHubHorizonArt.Canvas() {
            public void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color) {
                for (float value:new float[]{x,y,a,b,c,d,u,v}) assertTrue(Float.isFinite(value));
            }
            public void label(String s,int x,int y,int w,float size,int color,boolean bold,int align) {
                labels.add(s);
                assertTrue(x>=0 && y>=0 && x+w<=ClientHubHorizonArt.W && y<ClientHubHorizonArt.H);
            }
            public void face(UUID p,int x,int y,int size) { fail("Unexpected player"); }
        };
        assertEquals(9,ClientHubHelios.TAPES.size());
        for (int n=0;n<=9;n++) for (int i=0;i<9;i++) for (boolean detail:new boolean[]{false,true}) {
            var tape=ClientHubHelios.TAPES.get(i);
            assertEquals(HubReactorPhase.ALL.get(i).tier,tape.tier());
            var panel=new ClientHubHorizonArt(new View(n,false,List.of()),true,detail,false,true,i,-1,15000,10000);
            labels.clear();
            panel.glass(art);
            panel.ink(art);
            assertEquals(detail && i<n,labels.contains(tape.title()));
            assertEquals(detail && i<n,labels.contains(tape.lines().get(0)));
        }
    }
}
