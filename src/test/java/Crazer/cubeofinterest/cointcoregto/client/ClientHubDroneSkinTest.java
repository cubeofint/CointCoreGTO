package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubDroneSkinTest {
    private static final class Probe extends ClientHubTransitMesh {
        int vertices;
        long mapping;
        boolean lens;
        @Override void vertex(float x,float y,float z,int color) { fail("Untextured shell vertex"); }
        @Override boolean visible(double x,double y,double z,double size) { return true; }
        @Override void sign(double x,double y,double z,int stop,int wait) {}
        @Override void skinVertex(float x,float y,float z,int tint,float u,float v) {
            assertTrue(Float.isFinite(x+y+z));
            assertTrue(u>0 && u<1 && v>0 && v<1);
            assertEquals(255,tint>>>24);
            if (x>.5f && (tint & 0xffffff)==CYAN) lens=true;
            mapping=mapping*31+Float.floatToIntBits(u);
            mapping=mapping*31+Float.floatToIntBits(v);
            vertices++;
        }
    }

    private static Probe shell(boolean close,double time) {
        Probe p=new Probe();
        p.frame(0,0,0,0,1);
        ClientHubDroneSkin.draw(p,time,ClientHubTransitMesh.CYAN,close,1);
        assertTrue(p.lens);
        assertEquals(0,p.vertices%4);
        return p;
    }

    @Test void bladesMoveAndDistantDronesUseFewerPanels() {
        var near=shell(true,10);
        assertNotEquals(near.mapping,shell(true,10.05).mapping);
        assertTrue(shell(false,10).vertices<near.vertices);
        assertTrue(near.vertices<1400);
    }

    @Test void atlasMatchesTheModel() throws IOException {
        try (var stream=getClass().getResourceAsStream("/assets/cointcoregto/textures/horizon/maintenance.png")) {
            assertNotNull(stream);
            var image=ImageIO.read(stream);
            assertEquals(512,image.getWidth());
            assertEquals(512,image.getHeight());
        }
    }
}
