package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZenithFlightTest {
    @Test void cableMeetsTheLoadAndStaysAttachedUntilHandoff() {
        var parked = ZenithFlight.at(-1);
        assertEquals(parked, ZenithFlight.at(30));
        for (int i=0; i<3000; i++) {
            float t=i*.01f;
            var f=ZenithFlight.at(t);
            assertTrue(f.hook() >= f.cradle());
            assertTrue(f.cradle() >= 0 && f.cradle() <= 59);
            if (t >= ZenithFlight.DOCKED && t <= ZenithFlight.RELEASE) {
                assertEquals(1, f.feed());
                assertEquals(f.hook(), f.cradle());
            }
            if (t > ZenithFlight.START && t < ZenithFlight.RELEASE) assertEquals(1, f.grip());
            if (t >= ZenithFlight.TOP && t < 19) assertEquals(59, f.cradle());
            if (t > 19 && t < 22) assertTrue(f.hook() > 59 && f.cradle() < 59);
            if (t > 20 && t < 28) assertTrue(f.open() > .99f);
        }
    }

    @Test void guidesAndHoistReturnSmoothlyWithoutRewindingTheLoad() {
        for (var tier: ZenithTier.values()) {
            float step=30f/tier.ticks();
            var prev=ZenithFlight.at(-1);
            for (int i=0; i<=tier.ticks(); i++) {
                float t=step*i;
                var f=ZenithFlight.at(t);
                assertTrue(Math.abs(f.hook()-prev.hook()) <= 50*step);
                assertTrue(Math.abs(f.cradle()-prev.cradle()) <= 12*step);
                if (t >= ZenithFlight.UNLOAD) assertEquals(0, f.grip());
                prev=f;
            }
        }
        for (int y:new int[]{16,37,55}) {
            int tick=ZenithFlight.crossingTick(y);
            assertTrue(ZenithFlight.at(tick/20f).cradle()+7 >= y);
            assertTrue(ZenithFlight.at((tick-1)/20f).cradle()+7 < y);
        }
    }
}
