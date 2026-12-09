package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HubRoutingTest {
    private static final HubConfig.Settings HUB =
            new HubConfig.Settings("hub", "hub", "gto1", "Хаб", "localhost:25566", 30);

    @Test
    void returnUsesOriginalNodeEvenWhenThereIsADifferentDefault() throws Exception {
        HubStore.Home home = new HubStore.Home("gto2", true);
        assertEquals("gto2", HubStore.requestedGameDestination(HUB, home, "home"));
        assertEquals("gto2", HubStore.requestedGameDestination(HUB, home, "gto2"));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, home, "gto1"));
    }

    @Test
    void newPlayerUsesConfiguredDefault() throws Exception {
        assertEquals("gto1", HubStore.requestedGameDestination(HUB, null, "home"));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, null, "gto2"));
    }

    @Test
    void hubCannotBeItsOwnGameDestination() {
        assertThrows(HubStore.Unavailable.class,
                () -> HubStore.requestedGameDestination(HUB, new HubStore.Home("hub", true), "home"));
        var noDefault = new HubConfig.Settings("hub", "hub", "", "Хаб", "localhost:25566", 30);
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(noDefault, null, "home"));
    }
}
