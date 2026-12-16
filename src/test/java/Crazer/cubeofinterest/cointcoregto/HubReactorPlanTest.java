package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorPlanTest {
    private final UUID project = UUID.randomUUID();

    private HubReactorPlan plan(boolean demo, boolean paused) {
        return new HubReactorPlan(new Site(project, 0, 76, 0, demo, paused), "normal", "expert");
    }

    private Delivery operation(String node, String item, int amount) {
        return new Delivery(UUID.randomUUID(), project, UUID.randomUUID(), node, item, amount);
    }

    @Test void menuShowsCombinedMaterialProgressAndMode() {
        var p = plan(true, false);
        assertEquals("coint:reactor:1:0:collecting:demo", p.menuMarker());
        p.accept(operation("normal", "ad_astra:steel_plate", 2));
        assertEquals("coint:reactor:1:1000:collecting:demo", p.menuMarker());
        assertEquals("coint:reactor:1:0:paused:full", plan(false, true).menuMarker());
    }

    @Test void menuWaitsForPhysicalBuildAndStaysOnReactorAfterAdvance() {
        var p = new HubReactorPlan(Site.gui(project, true, false), "normal", "expert");
        for (Material m : Material.values()) {
            p.credit("normal", m, p.goal(m));
            p.credit("expert", m, p.goal(m));
        }
        p.launch = new HubReactorLaunch(0, "", 0, true);
        assertEquals("coint:reactor:1:10000:waiting:demo", p.menuMarker());
        p.launch = new HubReactorLaunch(System.nanoTime() - 30_000_000_000L, "", 0);
        assertEquals("coint:reactor:1:10000:live:demo", p.menuMarker());
        var next = p.successor(UUID.randomUUID(), HubReactorChain.GATE.key);
        assertEquals(p.menuMarker(), next.menuMarker());
    }

    @Test void capsDeliveriesForEachMaterialOnEachNode() {
        var p = plan(true, false);
        assertEquals(2, p.accept(operation("normal", "ad_astra:steel_plate", 15)));
        assertEquals(0, p.accept(operation("normal", "gtceu:steel_plate", 2)));
        assertEquals(1000, p.overall());
        assertEquals(2, p.remaining(1, Material.STEEL));
        assertEquals(3, p.accept(operation("expert", "minecraft:iron_ingot", 3)));
        assertEquals(5, p.accept(operation("expert", "minecraft:iron_ingot", 12)));
        assertEquals(0, p.accept(operation("expert", "minecraft:iron_ingot", 1)));
        assertEquals(2000, p.overall());
    }

    @Test void bothNodesMustFinishAllMaterials() {
        var p = plan(false, false);
        for (Material m : Material.values()) p.credit("normal", m, p.goal(m));
        assertEquals(5000, p.overall());
        for (Material m : Material.values()) p.credit("expert", m, p.goal(m) - (m == Material.IRON ? 1 : 0));
        assertEquals(9999, p.overall());
        assertFalse(p.complete());
        assertEquals(1, p.accept(operation("expert", "minecraft:iron_ingot", 64)));
        assertTrue(p.complete());
        assertEquals(10000, p.overall());
    }

    @Test void pauseAndProjectBoundariesFailClosed() {
        var p = plan(true, false);
        var stopped = plan(true, true);
        assertEquals(0, stopped.accept(operation("expert", "minecraft:copper_ingot", 2)));
        assertThrows(IllegalArgumentException.class, () -> p.accept(operation("hub", "minecraft:iron_ingot", 5)));
        assertThrows(IllegalArgumentException.class, () -> p.accept(new Delivery(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "normal", "minecraft:iron_ingot", 4)));
        assertThrows(IllegalArgumentException.class, () -> p.credit("normal", Material.IRON, 9));
        assertThrows(IllegalArgumentException.class, () -> p.credit("normal", Material.IRON, -1));
        assertThrows(IllegalArgumentException.class, () -> operation("normal", "minecraft:diamond", 1));
        assertThrows(IllegalArgumentException.class, () -> operation("expert", "minecraft:iron_ingot", 65));
        assertThrows(IllegalArgumentException.class, () -> operation("expert", "minecraft:iron_ingot", 0));
        assertEquals(0, p.overall());
    }

    @Test void demoAndFullHaveExplicitIndependentGoals() {
        var demo = plan(true, false);
        var full = plan(false, false);
        assertEquals(8, demo.goal(Material.IRON));
        assertEquals(4, demo.goal(Material.COPPER));
        assertEquals(2, demo.goal(Material.STEEL));
        assertEquals(1, demo.goal(Material.CIRCUIT));
        assertEquals(1, demo.goal(Material.MOTOR));
        assertEquals(10000, 2 * full.goal(Material.IRON));
        assertEquals(5000, 2 * full.goal(Material.COPPER));
        assertEquals(2000, 2 * full.goal(Material.STEEL));
        assertEquals(500, 2 * full.goal(Material.CIRCUIT));
        assertEquals(100, 2 * full.goal(Material.MOTOR));
        assertFalse(demo.sameBuild(full));
        assertTrue(demo.sameBuild(plan(true, false)));
        assertFalse(demo.sameBuild(plan(true, true)));
    }
}
