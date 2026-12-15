package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.Row.parseWeight;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientHubReactorDraftTest {
    @Test void perTripWeightAcceptsWholeUnits() {
        assertEquals(1,parseWeight("1"));
        assertEquals(8,parseWeight("8"));
        assertEquals(64,parseWeight("64"));
        assertEquals(1024,parseWeight("1024"));
    }

    @Test void invalidWeightsCannotBeSavedAsAValidPrefixOrQuantity() {
        for (String invalid:new String[]{"","0","-1","1.5","2,5","1K","1M","1025","10000","4294967297"})
            assertEquals(-1,parseWeight(invalid),invalid);
    }
}
