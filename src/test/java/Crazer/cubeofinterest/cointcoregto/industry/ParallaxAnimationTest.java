package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlockbench;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static org.junit.jupiter.api.Assertions.*;

class ParallaxAnimationTest {
    private static HubReactorMotion model() throws IOException {
        try(var in=ParallaxAnimationTest.class.getResourceAsStream("/assets/cointcoregto/models/parallax/gate.bbmodel")) {
            assertNotNull(in);
            var result=HubReactorBlockbench.read(new String(in.readAllBytes(), StandardCharsets.UTF_8),
                    "Parallax", ZERO, EMPTY);
            assertFalse(result.unpainted());
            return result.scene();
        }
    }

    @Test void clipsMatchServerWindowsAndResetToIdle() throws IOException {
        var gate=model();
        assertFalse(gate.cubes().isEmpty());
        assertEquals(3,gate.clips().size());
        var opening=gate.clips().get(0);
        var hold=gate.clips().get(1);
        var closing=gate.clips().get(2);
        assertEquals(50*ParallaxMachine.OPENING,opening.length());
        assertEquals(50*ParallaxMachine.CLOSING,closing.length());
        assertTrue(hold.loop());
        assertTrue(hold.length()>0);
        for(int i=0;i<gate.parts().size();i++) for(var channel:Track.values()){
            assertEquals(opening.sample(i,channel,opening.length()),hold.sample(i,channel,0));
            assertEquals(hold.sample(i,channel,0),closing.sample(i,channel,0));
            assertEquals(opening.sample(i,channel,0),closing.sample(i,channel,closing.length()));
        }
    }

    @Test void allEightLatchesTravelInwardBeforeAdmission() throws IOException {
        var gate=model();
        var opening=gate.clips().get(0);
        int latches=0;
        for(int i=0;i<gate.parts().size();i++){
            var travel=opening.sample(i,Track.POSITION,opening.length());
            if(travel.z()<=0)continue;
            assertEquals(ZERO,opening.sample(i,Track.POSITION,0));
            assertEquals(.705,Math.hypot(travel.x(),travel.y()),.001);
            latches++;
        }
        assertEquals(8,latches);
    }
}
