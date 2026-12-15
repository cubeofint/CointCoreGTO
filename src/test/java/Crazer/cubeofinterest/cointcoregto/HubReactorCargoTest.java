package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class HubReactorCargoTest {
    @Test void presetUsesRegisteredPartsFromMachinesAvailableByTheRequiredTier() {
        var parts = ProjectParts.ALL.stream().collect(Collectors.toMap(ProjectParts.Part::key, p -> p));
        var recipes = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        var costs = new HashMap<String, Integer>();
        for (var entry : recipes) {
            var recipe = entry.getAsJsonObject();
            costs.put(recipe.get("id").getAsString(), recipe.get("eut").getAsInt());
        }

        // Source fluids in the Forge registry of GTO 0.5.6 beta, without their flowing forms.
        var liquids = Set.of("helium", "soldering_alloy", "distilled_water", "nitrogen", "argon",
                "deuterium", "lubricant", "tritium", "xenon", "krypton");
        var found = new HashSet<String>();
        for (var row : HubReactorCargo.manifest(false)) {
            assertTrue(row.requiresZenith());
            assertTrue(row.tag().isEmpty());
            assertEquals(row.normal(), row.expert());
            assertEquals(row.phase().ordinal(), row.phaseIndex());
            assertTrue(row.minTier() >= 0 && row.minTier() <= row.phaseIndex(), row.id());
            var tier = ZenithTier.at(row.minTier());
            assertTrue(tier.loadLimit(row.id(), row.weight(), 0) >= (row.liquid() ? 1_000 : 1), row.id());
            if (row.liquid()) {
                assertTrue(row.id().startsWith("fluid@gtceu:"));
                found.add(row.id().substring("fluid@gtceu:".length()));
                assertTrue(row.label().endsWith(" · мБ"));
                assertFalse(row.label().contains(":"), row.id());
            } else {
                assertTrue(parts.containsKey(row.id()), row.id());
                assertEquals(parts.get(row.id()).name(), row.label());
                assertTrue(costs.get(row.id()) <= (30_720L << (2 * row.minTier())), row.id());
            }
        }
        assertEquals(liquids, found);
    }

    @Test void sharedSuppliesHaveIndependentBudgetsAndEveryStageNeedsItsOwnZenith() {
        var rows = HubReactorCargo.manifest(false);
        var quota = new HubReactorQuota(UUID.randomUUID(), "normal", 1);
        var player = UUID.randomUUID();
        var crew = UUID.randomUUID();
        var keys = new HashSet<String>();
        for (var phase : HubReactorPhase.ALL) {
            var tier = ZenithTier.at(phase.ordinal());
            var bill = rows.stream().filter(m -> m.phase() == phase).toList();
            assertTrue(bill.size() <= HubReactorMaterial.LIMIT);
            assertTrue(bill.stream().anyMatch(HubReactorMaterial::liquid));
            assertTrue(bill.stream().filter(r -> r.minTier() == 0).count() >= 2, phase.label());
            assertEquals(1, bill.stream().filter(m -> m.id().equals(phase.component)).count());

            int trips = 0, streakTrips = 0;
            long totalMass = 0;
            for (var row : bill) {
                assertTrue(keys.add(row.ledgerKey()), row.id());
                assertTrue(tier.supports(row.minTier()));
                if (row.id().equals(phase.component)) assertEquals(tier.ordinal(), row.minTier());

                var today = quota.view(player, crew, row.ledgerKey(), row.normal());
                assertEquals(0, today.used());
                int amount = today.left();
                quota.credit(player, crew, row.ledgerKey(), today, amount);
                int capacity = tier.loadLimit(row.id(), row.weight(), 0);
                trips += (amount + capacity - 1) / capacity;
                streakTrips += (Math.max(1, row.normal() / 10) + capacity - 1) / capacity;
                totalMass += ZenithTier.mass(row.id(), row.weight(), amount);
            }
            // Even optimal mixed packing must not trivialise a stage. Manual tiers need fewer trips.
            assertTrue(totalMass >= tier.payload() * 8, phase.label());
            assertTrue(trips <= (tier.automatic() ? 50 : 20), phase.label());
            assertTrue(streakTrips <= (tier.automatic() ? 100 : 40), phase.label());
        }
    }

    @Test void demoOnlyNeedsThreePairsOfPlatesAndTheNineMainParts() {
        var rows = HubReactorCargo.manifest(true);
        assertEquals(12, rows.size());
        for (var stage : HubReactorPhase.ALL) {
            var bill = rows.stream().filter(m -> m.phase() == stage).toList();
            assertEquals(stage.ordinal() < 3 ? 2 : 1, bill.size());
            for (var row : bill) {
                assertFalse(row.liquid());
                assertEquals(row.normal(), row.expert());
                assertEquals(stage.ordinal(), row.minTier());
                if (row.id().equals(stage.component)) assertEquals(1, row.normal());
                else {
                    assertEquals(2, row.normal());
                    assertEquals(List.of(HubReactorMaterial.DENSE_IRON, HubReactorMaterial.DENSE_COPPER,
                            HubReactorMaterial.DENSE_STEEL).get(stage.ordinal()), row.id());
                }
            }
        }
    }
}
