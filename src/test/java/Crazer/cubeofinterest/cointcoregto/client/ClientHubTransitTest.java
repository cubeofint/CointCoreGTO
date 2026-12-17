package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubTransitTest {
    private static class View extends ClientHubTransitArt {
        int opaque,transparent,signs;
        boolean visible(double x,double y,double z,double size) { return true; }
        void vertex(float x,float y,float z,int color) {
            if (!Float.isFinite(x+y+z)) fail("Non-finite transit vertex");
            if (color>>>24==255) opaque++;
            else transparent++;
        }
        void sign(double x,double y,double z,int stop,int wait) {
            assertEquals(stop,pad(x,DECK,z));
            assertTrue(wait>=0 && wait<=PERIOD-CLOSE);
            signs++;
        }
    }

    @Test void bridgesHaveOneNearbyBoardingSignAndCompleteQuads() {
        for (int i=0;i<COUNT;i++) {
            View v=new View();
            v.eyeX=X(i)+.5; v.eyeY=DECK+1.6; v.eyeZ=Z(i)+.5;
            v.scene(387,.5f,v.eyeX,v.eyeY,v.eyeZ);
            assertEquals(1,v.signs);
            assertTrue(v.opaque>1000);
            assertTrue(v.transparent>0);
            assertEquals(0,v.opaque%4);
            assertEquals(0,v.transparent%4);
        }
    }

    @Test void finiteAtChargeScanWeldJumpUnloadDepartureAndHourBoundary() {
        for (int t:new int[]{0,3,7,10,15,19,21,26,30,35,59,61,66,79,82,119,3599,3600}) {
            View v=new View();
            v.eyeX=-4; v.eyeY=114; v.eyeZ=127;
            v.scene(t*20L,.25f,v.eyeX,v.eyeY,v.eyeZ);
            assertEquals(0,v.signs);
            assertTrue(v.opaque>0 && v.transparent>0);
            assertEquals(0,v.opaque%4);
            assertEquals(0,v.transparent%4);
        }
    }
}
