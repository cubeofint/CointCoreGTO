package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZenithActivationTest {
    @Test void noPulseOnLoadPartialChunkOrDowngrade() {
        var fx=new ZenithActivation();
        fx.observe(4,true);
        assertNull(fx.tier());
        fx.observe(0,false);
        fx.observe(4,true);
        assertNull(fx.tier());
        fx.observe(3,true);
        assertNull(fx.tier());
        fx.observe(4,true);
        assertEquals(ZenithTier.UEV,fx.tier());
        fx.observe(-1,false);
        fx.observe(8,true);
        assertNull(fx.tier());
    }

    @Test void sustainedUpgradeFiresOnlyOnceAndBatchedBuildShowsHighestTier() {
        var fx=new ZenithActivation();
        fx.observe(0,true);
        fx.observe(8,true);
        for (int i=0;i<ZenithActivation.DURATION;i++) {
            fx.observe(8,true);
            assertEquals(i,fx.age());
            assertEquals(ZenithTier.MAX,fx.tier());
            fx.tick();
        }
        fx.observe(8,true);
        assertNull(fx.tier());
    }
}
