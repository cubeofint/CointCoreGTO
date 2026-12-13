package Crazer.cubeofinterest.cointcoregto.limits;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobChunkLimitTest {
    @Test void onlyExactVanillaIdsAreEligible() {
        assertTrue(MobChunkLimit.listed("minecraft", "cow"));
        assertTrue(MobChunkLimit.listed("minecraft", "zombified_piglin"));
        assertFalse(MobChunkLimit.listed("minecraft", "villager"));
        assertFalse(MobChunkLimit.listed("minecraft", "wandering_trader"));
        assertFalse(MobChunkLimit.listed("example", "cow"));
    }
}
