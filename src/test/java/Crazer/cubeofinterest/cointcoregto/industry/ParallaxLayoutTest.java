package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class ParallaxLayoutTest {
    private static final ProjectWorksLayout LAYOUT = ParallaxLayout.build();
    private record Pos(int x, int y, int z) {}

    private static char cell(int x, int y, int z) {
        return LAYOUT.aisles()[z + 6][y].charAt(x + 17);
    }

    @Test void terminalBuildsOneContinuousFrameAroundAnEmptyRotor() {
        assertEquals(35, LAYOUT.width());
        assertEquals(27, LAYOUT.height());
        assertEquals(25, LAYOUT.depth());
        assertEquals(17, ParallaxLayout.FRONT);
        var solids = new HashSet<Pos>();
        var materials = new HashSet<Character>();
        var controller = new Pos(0, 0, 17);
        for (int z = -6; z <= 18; z++) for (int y = 0; y < 27; y++) for (int x = -17; x <= 17; x++) {
            char code = cell(x, y, z);
            if (Math.abs(z) <= 1 && y >= 5 && Math.hypot(x, y + .5 - 12.4) <= 7.5) assertEquals('#', code);
            if (code == ' ' || code == '#') continue;
            var at = new Pos(x, y, z);
            if (code == 'X') assertEquals(controller, at);
            else materials.add(code);
            solids.add(at);
        }
        assertEquals(LAYOUT.panels().keySet(), materials);
        assertEquals('X', cell(0, 0, 17));
        var queue = new ArrayDeque<Pos>();
        queue.add(controller);
        while (!queue.isEmpty()) {
            Pos p = queue.removeFirst();
            if (!solids.remove(p)) continue;
            for (int d : new int[]{-1, 1}) {
                queue.add(new Pos(p.x + d, p.y, p.z));
                queue.add(new Pos(p.x, p.y + d, p.z));
                queue.add(new Pos(p.x, p.y, p.z + d));
            }
        }
        assertTrue(solids.isEmpty(), () -> "Disconnected panels " + solids);
    }

    @Test void approachNeedsNoJumpAndBothDirectionsHaveStandingRoom() {
        assertEquals("minecraft:polished_blackstone_slab", LAYOUT.panels().get('S'));
        for (int x = -2; x <= 2; x++) {
            int previous = 0;
            for (int z = 18; z >= -3; z--) {
                int y = 5;
                while (y >= 0 && cell(x, y, z) == '#') y--;
                assertTrue(y >= 0);
                int height = 2 * y + (cell(x, y, z) == 'S' ? 1 : 2);
                assertTrue(height == previous || height == previous + 1);
                if (z <= 4) assertEquals(10, height);
                for (int i = 1; i <= 3; i++) assertEquals('#', cell(x, y + i, z));
                previous = height;
            }
        }
    }
}
