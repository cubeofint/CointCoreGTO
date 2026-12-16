package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class ZenithLayoutTest {
    private static final ProjectWorksLayout LAYOUT = ZenithLayout.build();
    private record Pos(int x, int y, int z) {}

    private static char at(int x, int y, int z) {
        return LAYOUT.aisles()[z + 24][y].charAt(x + 24);
    }

    @Test
    void recognisePreSeasonElevatorsWithoutRebuildingTheirTowers() {
        var old = ZenithLayout.legacy();
        var oldMax = ZenithLayout.upgraded(old, stage -> "core_" + stage);
        assertEquals(2085613375, fingerprint(old));
        assertEquals(686986623, fingerprint(oldMax));
        assertEquals(old.panels(), LAYOUT.panels());
        assertNotEquals(fingerprint(old), fingerprint(LAYOUT));
        for (var module : ZenithLayout.MODULES) {
            assertEquals(' ', old.aisles()[module.z() + 24][module.y()].charAt(module.x() + 24));
        }
    }

    private static int fingerprint(ProjectWorksLayout layout) {
        int hash = 1;
        for (var aisle : layout.aisles()) for (String row : aisle) hash = hash * 31 + row.hashCode();
        return hash;
    }

    @Test
    void preserveAnOpenCrownAndKeepTheLuVFrameCostStable() {
        int frames = 0;
        for (var aisle : LAYOUT.aisles()) for (String row : aisle) {
            frames += (int) row.chars().filter(c -> c == 'H').count();
        }
        assertEquals(24, frames);
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            if (Math.hypot(x, z) > 10) continue;
            for (int y = 57; y <= 63; y++) assertFalse(LAYOUT.materials().contains(at(x, y, z)));
        }
    }

    @Test
    void allSolidsConnectToTheSingleFrontControllerAndUseOnlyMappedPanels() {
        assertEquals(49, LAYOUT.width());
        assertEquals(64, LAYOUT.height());
        assertEquals(49, LAYOUT.depth());
        assertEquals(49, LAYOUT.aisles().length);
        assertEquals('U', at(-1, 0, 24));
        assertEquals('X', at(0, 0, 24));
        assertEquals('R', at(1, 0, 24));
        var solids = new HashSet<Pos>();
        var panels = new HashSet<Character>();
        var ports = new HashSet<Character>();
        for (int z = -24; z <= 24; z++) {
            assertEquals(64, LAYOUT.aisles()[z + 24].length);
            for (int y = 0; y < 64; y++) {
                assertEquals(49, LAYOUT.aisles()[z + 24][y].length());
                for (int x = -24; x <= 24; x++) {
                    char code = at(x, y, z);
                    if (code == ' ' || code == '#') continue;
                    if (code == 'X' || code == 'R') assertTrue(ports.add(code));
                    else panels.add(code);
                    solids.add(new Pos(x, y, z));
                }
            }
        }
        assertEquals(2, ports.size());
        assertEquals("gtocore:strengthen_the_base_block", LAYOUT.panels().get('U'));
        assertEquals(panels, LAYOUT.materials());
        assertEquals(panels, LAYOUT.panels().keySet());
        assertTrue(LAYOUT.panels().containsValue("gtocore:integral_framework_luv"));
        assertTrue(LAYOUT.panels().values().stream().allMatch(id ->
                id.matches("(ad_astra|factory_blocks|gtceu|gtocore|xtonesreworked):[a-z0-9_]+")));
        assertTrue(solids.size() < 10_000);
        for (int side : new int[]{-1, 1}) {
            assertTrue(solids.contains(new Pos(24 * side, 0, 0)));
            for (int back : new int[]{-1, 1}) {
                assertTrue(solids.contains(new Pos(9 * side, 63, 9 * back)));
                assertEquals(' ', at(24 * side, 63, 24 * back));
            }
        }

        var queue = new ArrayDeque<Pos>();
        queue.add(new Pos(0, 0, 24));
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            if (!solids.remove(p)) continue;
            for (int d = -1; d <= 1; d += 2) {
                queue.add(new Pos(p.x + d, p.y, p.z));
                queue.add(new Pos(p.x, p.y + d, p.z));
                queue.add(new Pos(p.x, p.y, p.z + d));
            }
        }
        assertTrue(solids.isEmpty(), () -> "Disconnected panels: " + solids);
    }

    @Test
    void buildFourConnectedModulesPerStageWithoutChangingTheBase() {
        var max = ZenithLayout.upgraded(LAYOUT, stage -> "core_" + stage);
        var additions = new HashSet<Pos>();
        var grounded = new ArrayDeque<Pos>();
        var cores = new HashSet<Pos>();
        int previous = 1;
        for (var part : ZenithLayout.MODULES) {
            assertTrue(part.stage() >= previous && part.stage() <= previous + 1);
            previous = part.stage();
            int x = part.x(), y = part.y(), z = part.z();
            assertEquals(1 + (y - 1) / 7, part.stage());
            assertTrue(Math.abs(Math.abs(x) - 20) <= 2 && Math.abs(Math.abs(z) - 20) <= 2);
            assertEquals(' ', at(x, y, z));
            assertEquals(part.code(), max.aisles()[z + 24][y].charAt(x + 24));
            var pos = new Pos(x, y, z);
            assertTrue(additions.add(pos));
            if (y == 1 && LAYOUT.materials().contains(at(x, 0, z))) grounded.add(pos);
            if (Character.isDigit(part.code())) {
                assertEquals("core_" + part.stage(), max.panels().get(part.code()));
                cores.add(pos);
            } else assertTrue(LAYOUT.materials().contains(part.code()));
        }
        assertEquals(8, previous);
        assertTrue(additions.size() <= 2_000);
        assertEquals(32, cores.size());
        for (int x : new int[]{-20, 20}) for (int z : new int[]{-20, 20}) {
            for (int y = 4; y <= 53; y += 7) {
                assertTrue(cores.contains(new Pos(x, y, z)));
                for (int d : new int[]{-2, -1, 1, 2}) {
                    assertEquals(' ', max.aisles()[z + 24][y].charAt(x + d + 24));
                    assertEquals(' ', max.aisles()[z + d + 24][y].charAt(x + 24));
                }
            }
        }
        // Every partial build must stand on its own, without support from higher tiers.
        while (!grounded.isEmpty()) {
            var p = grounded.removeFirst();
            if (!additions.remove(p)) continue;
            grounded.add(new Pos(p.x + 1, p.y, p.z));
            grounded.add(new Pos(p.x - 1, p.y, p.z));
            grounded.add(new Pos(p.x, p.y, p.z + 1));
            grounded.add(new Pos(p.x, p.y, p.z - 1));
            grounded.add(new Pos(p.x, p.y + 1, p.z));
        }
        assertTrue(additions.isEmpty(), () -> "Unsupported modules: " + additions);
    }

    @Test
    void terminalModulesCoverExactlyTheEightIndependentUpgrades() {
        var max = ZenithLayout.upgraded(LAYOUT, stage -> "core_" + stage);
        assertThrows(IllegalArgumentException.class, () -> ZenithLayout.module(max, 0));
        assertThrows(IllegalArgumentException.class, () -> ZenithLayout.module(max, 9));
        var placed = new HashSet<Pos>();
        for (int stage = 1; stage <= 8; stage++) {
            var module = ZenithLayout.module(max, stage);
            assertEquals(LAYOUT.width(), module.width());
            assertEquals(LAYOUT.depth(), module.depth());
            assertEquals(stage * 7 + 1, module.height());
            assertEquals('X', module.aisles()[48][0].charAt(24));
            int blocks = 0, cores = 0;
            for (int z = -24; z <= 24; z++) for (int y = 0; y < module.height(); y++) {
                var row = module.aisles()[z + 24][y];
                for (int x = -24; x <= 24; x++) {
                    char code = row.charAt(x + 24);
                    if (code == ' ' || x == 0 && y == 0 && z == 24) continue;
                    assertTrue(y > (stage - 1) * 7);
                    assertEquals(' ', at(x, y, z));
                    assertEquals(max.aisles()[z + 24][y].charAt(x + 24), code);
                    assertTrue(module.materials().contains(code));
                    assertEquals(max.panels().get(code), module.panels().get(code));
                    assertTrue(placed.add(new Pos(x, y, z)));
                    if (code == '0' + stage) cores++;
                    blocks++;
                }
            }
            assertEquals(4, cores);
            assertEquals(stage == 1 || stage == 8 ? 236 : 220, blocks);
        }
        assertEquals(ZenithLayout.MODULES.size(), placed.size());
    }

    @Test
    void reserveTheLiftAndBothLoaderSweepsBetweenStationaryDocks() {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            assertTrue(LAYOUT.materials().contains(at(x, 2, z)));
            for (int y = 3; y < 64; y++) assertEquals('#', at(x, y, z));
        }
        for (int y = 3; y <= 11; y++) for (int z = -4; z <= 4; z++) {
            assertTrue(LAYOUT.materials().contains(at(-16, y, z)));
            assertTrue(LAYOUT.materials().contains(at(16, y, z)));
            for (int x = -15; x <= 15; x++) assertEquals('#', at(x, y, z));
        }
    }

    @Test
    void protectTheWholeAnnulusOfEveryAnimatedAccelerator() {
        checkRing(16, 12);
        checkRing(37, 10);
        checkRing(55, 9);
    }

    private static void checkRing(int height, int radius) {
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++) {
            // A corner can protrude into the moving band even if the block centre lies outside.
            double nearest = Math.hypot(Math.max(0, Math.abs(x) - .5), Math.max(0, Math.abs(z) - .5));
            double farthest = Math.hypot(Math.abs(x) + .5, Math.abs(z) + .5);
            if (nearest > radius + .36 || farthest < radius - .36) continue;
            for (int y = height - 1; y <= height + 1; y++) assertEquals('#', at(x, y, z));
        }
    }
}
