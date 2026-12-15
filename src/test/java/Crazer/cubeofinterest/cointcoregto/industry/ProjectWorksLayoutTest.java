package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class ProjectWorksLayoutTest {
    private record Pos(int x, int y, int z) {}

    @Test
    void everyPanelHasOneExplicitPackBlockAndNoUnusedMapping() {
        for (var layout : layouts()) {
            var panels = new HashSet<>(layout.materials());
            panels.removeIf(key -> "CGPR".indexOf(key) >= 0);
            assertEquals(panels, layout.panels().keySet());
            assertTrue(layout.panels().values().stream().allMatch(id ->
                    id.matches("[a-z0-9_]+:[a-z0-9_]+") && !id.startsWith("minecraft:")));
        }
    }

    @Test
    void allSolidsReachTheControllerAndPortsFaceOut() {
        check(ProjectWorksLayout.press(), 17, 14, 11);
        check(ProjectWorksLayout.laser(), 31, 11, 13);
        check(ProjectWorksLayout.field(), 31, 29, 25);
        check(WeavingLayouts.loom(), 35, 24, 17);
        check(WeavingLayouts.forge(), 29, 27, 29);
        check(OrbitalLayouts.centrifuge(), 29, 27, 29);
        check(OrbitalLayouts.collider(), 39, 21, 17);
        check(HorizonLayouts.heliosphere(), 37, 31, 35);
        check(HorizonLayouts.architect(), 39, 35, 35);
        check(CompactorLayout.build(), 25, 19, 19);
    }

    private static ProjectWorksLayout[] layouts() {
        return new ProjectWorksLayout[]{ProjectWorksLayout.press(), ProjectWorksLayout.laser(),
                ProjectWorksLayout.field(), WeavingLayouts.loom(), WeavingLayouts.forge(),
                OrbitalLayouts.centrifuge(), OrbitalLayouts.collider(), HorizonLayouts.heliosphere(),
                HorizonLayouts.architect(), CompactorLayout.build()};
    }

    private void check(ProjectWorksLayout layout, int width, int height, int depth) {
        var grid = layout.aisles();
        assertEquals(depth, grid.length);
        var solids = new HashSet<Pos>();
        var ports = new HashSet<Character>();
        for (int z = 0; z < depth; z++) {
            assertEquals(height, grid[z].length);
            for (int y = 0; y < height; y++) {
                String row = grid[z][y];
                assertEquals(width, row.length());
                for (int x = 0; x < width; x++) {
                    char code = row.charAt(x);
                    if (code == ' ' || code == '#') continue;
                    if ("IXOE".indexOf(code) >= 0) assertTrue(ports.add(code));
                    else assertTrue(layout.materials().contains(code));
                    solids.add(new Pos(x, y, z));
                }
            }
        }
        assertEquals("IXO", grid[depth - 1][0].substring(width / 2 - 1, width / 2 + 2));
        assertEquals('E', grid[0][0].charAt(width / 2));
        assertTrue(solids.stream().anyMatch(p -> p.y == height - 1));
        assertTrue(solids.stream().anyMatch(p -> p.x == width - 1));
        var queue = new ArrayDeque<Pos>();
        queue.add(new Pos(width / 2, 0, depth - 1));
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            if (!solids.remove(p)) continue;
            for (int d = -1; d <= 1; d += 2) {
                queue.add(new Pos(p.x + d, p.y, p.z));
                queue.add(new Pos(p.x, p.y + d, p.z));
                queue.add(new Pos(p.x, p.y, p.z + d));
            }
        }
        assertTrue(solids.isEmpty(), () -> "Disconnected blocks: " + solids);
    }

    @Test
    void compactorHasRoomForCounterRotatingHeadsAndSidePoles() {
        var chamber = CompactorLayout.build();
        for (int y = 3; y < 15; y++) {
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
                if (Math.hypot(x, z) <= 5.5 || Math.abs(z) <= 2 && y >= 7 && y <= 10)
                    assertEquals('#', at(chamber, x, y, z));
            }
        }
    }

    @Test
    void compactorCompressesOnceThenReleasesADensePlate() {
        assertEquals(CompactorAnimation.Cycle.at(0), CompactorAnimation.Cycle.at(6));
        float pitch = 1;
        for (int tick = 0; tick < 120; tick++) {
            var cycle = CompactorAnimation.Cycle.at(tick / 20f);
            assertTrue(cycle.pitch() <= pitch && cycle.pitch() > 0);
            pitch = cycle.pitch();
            float insideFace = 4.55f - cycle.extension() - .58f;
            assertTrue(insideFace > 4 * pitch * cycle.stock());
            if (cycle.flash() > .5f) assertEquals(1f, cycle.stock());
        }
        var peak = CompactorAnimation.Cycle.at(3.2f);
        assertEquals(1, peak.pressure(), .001);
        assertEquals(1, peak.flash(), .001);
        assertEquals(0, CompactorAnimation.Cycle.at(5.9f).stock());
    }

    @Test
    void preserveClearanceForMovingPartsAndAllowCablesOutside() {
        var press = ProjectWorksLayout.press();
        var laser = ProjectWorksLayout.laser();
        var field = ProjectWorksLayout.field();
        for (int y = 2; y <= 8; y++) {
            for (int z = -3; z <= 3; z++) for (int x = -3; x <= 3; x++)
                assertEquals('#', at(press, x, y, z));
        }
        for (int y = 2; y <= 7; y++) {
            for (int z = -1; z <= 3; z++) for (int x = -14; x <= 14; x++)
                assertEquals('#', at(laser, x, y, z));
        }
        for (int y = 5; y <= 25; y++) {
            for (int x = -10; x <= 10; x++) for (int z = -8; z <= 8; z++)
                if (Math.hypot(x, y - 15) <= 10.1) assertEquals('#', at(field, x, y, z));
        }
        for (var layout : layouts())
            assertEquals(' ', at(layout, layout.width()/2, layout.height()-1, layout.depth()/2));
    }

    private static char at(ProjectWorksLayout layout, int x, int y, int z) {
        return layout.aisles()[z + layout.depth()/2][y].charAt(x + layout.width()/2);
    }
}
