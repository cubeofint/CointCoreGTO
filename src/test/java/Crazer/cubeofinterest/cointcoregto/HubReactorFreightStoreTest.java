package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightStore.eligible;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorFreightStoreTest {
    private final HubReactorPlan reactor = new HubReactorPlan(Site.gui(UUID.randomUUID(), true, false), "normal", "expert");

    private Delivery network(UUID id, String resource, int amount) {
        return new Delivery(UUID.randomUUID(), id, UUID.randomUUID(), "expert", resource, amount,
                Author.UNKNOWN, resource, "", true);
    }

    @Test void requiresPositiveNetworkCreditEvenForSmallItemStacks() {
        var id = reactor.site.id();
        var hand = new Delivery(UUID.randomUUID(), id, UUID.randomUUID(), "expert", "minecraft:iron_ingot", 2);
        assertFalse(eligible(reactor, hand, reactor.accept(hand)));
        var me = network(id, "minecraft:iron_ingot", 8);
        assertTrue(eligible(reactor, me, reactor.accept(me))); // Six fit.
        assertFalse(eligible(reactor, me, reactor.accept(me))); // Quota full.
    }

    @Test void onlyCreditsTheActiveStageWithinARun() {
        var gate = reactor.successor(UUID.randomUUID(), HubReactorChain.GATE.key);
        assertEquals(reactor.run, gate.run);
        assertTrue(eligible(gate, network(gate.site.id(), "fluid@minecraft:water", 1000), 750));
        assertFalse(eligible(gate, network(reactor.site.id(), "minecraft:iron_ingot", 4), 4));
        assertFalse(eligible(gate, network(UUID.randomUUID(), "minecraft:iron_ingot", 4), 4));
    }
}
