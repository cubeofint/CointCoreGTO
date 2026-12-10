package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void directoryShowsBothProfilesAndOnlyEnablesThePlayersRoute() {
        UUID player = UUID.randomUUID();
        List<HubStore.Node> nodes = List.of(
                new HubStore.Node("hub", "Hub", "localhost:25566", 0, HubNetwork.Phase.ONLINE, 50, 200),
                new HubStore.Node("gto1", "Normal", "localhost:25567", 0, HubNetwork.Phase.ONLINE, 75, 200),
                new HubStore.Node("gto2", "Expert", "localhost:25568", 0, HubNetwork.Phase.ONLINE, 40, 200));
        HubStore.View noAccess = new HubStore.View(nodes, Map.of(), Set.of());
        HubStore.View expertAccess = new HubStore.View(nodes, Map.of(), Set.of(player));

        var normal = HubService.directoryEntries(HUB, noAccess, player, "gto1");
        assertEquals(List.of("gto1", "gto2", "hub"), normal.stream().map(HubNetwork.Entry::id).toList());
        assertTrue(normal.get(1).otherProfile());
        assertEquals(List.of("gto1"), normal.stream().filter(HubNetwork.Entry::available).map(HubNetwork.Entry::id).toList());

        var denied = HubService.directoryEntries(HUB, noAccess, player, "gto2");
        assertEquals(List.of("gto1", "gto2", "hub"), denied.stream().map(HubNetwork.Entry::id).toList());
        assertTrue(denied.stream().noneMatch(HubNetwork.Entry::available));

        var expert = HubService.directoryEntries(HUB, expertAccess, player, "gto2");
        assertTrue(expert.get(0).otherProfile());
        assertEquals(List.of("gto2"), expert.stream().filter(HubNetwork.Entry::available).map(HubNetwork.Entry::id).toList());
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
