package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ZenithRegistry.Site;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class ZenithRegistryTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
    private final Set<UUID> party = Set.of(a,b);
    private final Site first = new Site("minecraft:overworld", 91234L);
    private final Site second = new Site("minecraft:the_end", 91234L);
    private final Site other = new Site("minecraft:overworld", -10L);
    private ZenithRegistry registry = new ZenithRegistry();

    private Site check(Site site, Set<UUID> members) {
        return registry.conflict(site,members,unused -> false);
    }

    private void restart() {
        registry = ZenithRegistry.load(registry.save(new CompoundTag()));
    }

    @Test void acrossDimensionsAndOfflineOwnersButNotAcrossServers() {
        registry.remember(first,a);
        restart();
        assertNull(check(first,party));
        assertEquals(first,check(second,Set.of(a)));
        assertEquals(first,check(other,party));
        assertNull(check(other,Set.of(c)));
        assertNull(new ZenithRegistry().conflict(second,party,s -> false));
    }

    @Test void mergeChoosesOriginalOrderAndSplitRestoresEachSite() {
        registry.remember(first,b);
        registry.remember(second,a);
        registry.remember(first,a);
        restart();
        assertEquals(b,registry.owner(first));
        assertNull(check(first,party));
        assertEquals(first,check(second,party));
        assertNull(check(second,Set.of(a)));
        assertNull(check(first,Set.of(b)));
        registry.remove(first);
        restart();
        assertNull(check(second,party));
        assertEquals(second,check(other,party));
    }

    @Test void onlyDestructionOrConfirmedStaleBlocksFreeTheSlot() {
        registry.remember(first,a);
        registry.remember(second,b);
        assertEquals(first,check(second,party));
        assertNull(registry.conflict(second,party,first::equals));
        assertNull(registry.owner(first));
        assertEquals(second,check(other,party));
        registry.remove(second);
        restart();
        assertNull(check(other,party));
    }

    @Test void noBypassByMovingPortOrLeavingPartyMidFlight() {
        registry.remember(first,a);
        registry.launch(party,20L,600);
        registry.remove(first);
        registry.remember(other,b);
        restart();
        assertEquals(600,registry.remaining(party,20));
        assertEquals(0,registry.remaining(Set.of(c),21));
        assertEquals(599,registry.remaining(Set.of(a),21));
        assertEquals(1,registry.remaining(Set.of(b,c),619));
        assertEquals(0,registry.remaining(party,620));
        registry.launch(Set.of(b),620,60);
        restart();
        assertEquals(0,registry.remaining(Set.of(a),621));
        assertEquals(59,registry.remaining(party,621));
    }
}
