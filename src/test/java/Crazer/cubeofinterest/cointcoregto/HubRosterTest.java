package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HubRosterTest {
    @Test void ranksUseInheritedGroupsBeforeTier() {
        int admin = HubRoster.order(java.util.Set.of("admin"), false);
        int donor = HubRoster.order(java.util.Set.of("steam", "thorium", "fusion"), false);
        int progress = HubRoster.order(java.util.Set.of("max", "steam"), false);
        assertTrue(admin < donor && donor < progress);
        assertTrue(progress < HubRoster.order(java.util.Set.of("steam"), false));
    }

    @Test void orderAndTransfer() {
        var user = new HubRoster.Row(UUID.randomUUID(), "A", "A", 12, 45);
        var staff = new HubRoster.Row(UUID.randomUUID(), "B", "B", 0, 100);
        var hub = new HubRoster.Node("hub", "Хаб", true, 50, List.of(user));
        var expert = new HubRoster.Node("ex", "Expert", false, 40, List.of(user, staff));
        var normal = new HubRoster.Node("n", "Normal", false, 75, List.of());
        var roster = HubRoster.merge(List.of(HubRoster.parse(HubRoster.json(expert)), hub, normal));
        assertEquals(List.of(staff, user), roster.ordered("ex").get(0).rows());
        assertEquals(List.of("n", "ex", "hub"), roster.ordered("n").stream().map(HubRoster.Node::id).toList());
        assertTrue(roster.ordered("n").get(2).rows().isEmpty());
        var snapshot = roster.menuSnapshot(1000);
        assertEquals("coint:gto:1:2:165", snapshot.marker(1000));
        assertNull(snapshot.marker(1000 + HubStore.LEASE_MS));
        assertNull(HubRoster.merge(List.of(normal, expert)).menuSnapshot(1000));
        assertEquals("coint:gto:1:1:50", HubRoster.merge(List.of(hub)).menuSnapshot(1000).marker(1000));
    }
}
