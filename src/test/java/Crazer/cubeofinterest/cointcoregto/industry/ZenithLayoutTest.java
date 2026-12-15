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
    void allSolidsConnectToTheSingleFrontControllerAndUseOnlyMappedPanels() {
        assertEquals(49, LAYOUT.width());
        assertEquals(64, LAYOUT.height());
        assertEquals(49, LAYOUT.depth());
        assertEquals(49, LAYOUT.aisles().length);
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
