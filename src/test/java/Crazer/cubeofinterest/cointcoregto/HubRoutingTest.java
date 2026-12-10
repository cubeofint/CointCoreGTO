package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HubRoutingTest {
    private static final HubConfig.Settings HUB =
            new HubConfig.Settings("hub", "hub", "gto1", "Хаб", "localhost:25566", 30, "gto2", "gto1", true, List.of("admin"), false);

    @Test
    void returnUsesOriginalNodeEvenWhenThereIsADifferentDefault() throws Exception {
        HubStore.Home home = new HubStore.Home("gto2", true);
        assertEquals("gto2", HubStore.requestedGameDestination(HUB, home, "home", "", true));
        assertEquals("gto2", HubStore.requestedGameDestination(HUB, home, "gto2", "", true));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, home, "gto1", "", true));
    }

    @Test
    void newPlayerUsesConfiguredDefault() throws Exception {
        assertEquals("gto1", HubStore.requestedGameDestination(HUB, null, "home", "", false));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, null, "gto2", "", true));
    }

    @Test
    void firstExpertLaunchUsesProfileAndStillRequiresAccess() throws Exception {
        assertEquals("gto2", HubStore.requestedGameDestination(HUB, null, "gto2", "gto2", true));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, null, "gto2", "gto2", false));
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(HUB, null, "gto1", "gto2", true));
    }

    @Test
    void switchingLauncherProfileTakesPrecedenceOverTheOldHome() throws Exception {
        var old = new HubStore.Home("gto2", true);
        assertEquals("gto1", HubStore.requestedGameDestination(HUB, old, "home", "gto1", false));
    }

    @Test
    void hubCannotBeItsOwnGameDestination() {
        assertThrows(HubStore.Unavailable.class,
                () -> HubStore.requestedGameDestination(HUB, new HubStore.Home("hub", true), "home", "", true));
        var noDefault = new HubConfig.Settings("hub", "hub", "", "Хаб", "localhost:25566", 30,
                "", "", false, List.of(), false);
        assertThrows(HubStore.Unavailable.class, () -> HubStore.requestedGameDestination(noDefault, null, "home", "", true));
    }
}
