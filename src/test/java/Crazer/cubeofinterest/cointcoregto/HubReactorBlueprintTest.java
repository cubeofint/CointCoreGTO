package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorBlueprintTest {
    private static final int WIDTH = RADIUS * 2 + 3;
    private static final int LAYER = WIDTH * WIDTH;

    // One air block of padding around the structure keeps neighbours on opposite faces distinct.
    private static int index(int x, int y, int z) {
        return (y + 1) * LAYER + (x + RADIUS + 1) * WIDTH + z + RADIUS + 1;
    }

    @Test void boundedStableOrderWithClearViewsFromNorthAndSouth() {
        var inert = Set.of("minecraft:polished_deepslate", "minecraft:polished_blackstone", "minecraft:deepslate_tiles",
                "minecraft:smooth_stone", "minecraft:white_concrete", "minecraft:waxed_cut_copper", "minecraft:sea_lantern",
                "minecraft:ochre_froglight", "minecraft:light_blue_concrete", "minecraft:orange_concrete");
        int previous = -1;
        for (Part p : PARTS) {
            assertTrue(Math.abs(p.x()) <= RADIUS && Math.abs(p.z()) <= RADIUS);
            assertTrue(p.y() >= 0 && p.y() < HEIGHT);
            assertTrue(Math.abs(p.y() - 19) > 8 || Math.abs(p.x()) > 8, "Obstructed core");
            assertTrue(inert.contains(p.block()), p.block());
            int at = index(p.x(), p.y(), p.z());
            assertTrue(at > previous, "Duplicate or unstable placement order");
            previous = at;
        }
    }

    @Test void sidesRiseIndependentlyAndOnlyBothCanCompleteTheCrown() {
        int left = 0, right = 0;
        for (Part p : PARTS) {
            assertEquals(p.x() < 0 ? 0 : p.x() > 0 ? 1 : 2, p.side());
            int t = p.threshold();
            assertTrue(t > 0 && t <= 10000);
            assertFalse(p.earned(t - 1, t - 1));
            assertTrue(p.earned(t, t));
            if (p.side() == 2) {
                assertFalse(p.earned(t, t - 1));
                assertEquals(t <= 5000, p.earned(0, 10000));
            } else {
                assertEquals(p.side() == 0, p.earned(10000, 0));
                assertEquals(p.side() == 1, p.earned(0, 10000));
                if (p.side() == 0) left++;
                else right++;
            }
        }
        assertTrue(left > 0);
        assertEquals(left, right);
        assertEquals(-1, top(0));
        assertEquals(2, top(1000));
        assertEquals(8, top(2500));
        assertEquals(19, top(5000));
        assertEquals(30, top(7500));
        assertEquals(35, top(9000));
        assertEquals(HEIGHT - 1, top(10000));
        assertTrue(PARTS.stream().anyMatch(p -> p.y() == HEIGHT - 1 && p.side() == 2 && p.threshold() == 10000));
    }

    private static int top(int progress) {
        return PARTS.stream().filter(p -> p.earned(progress, progress)).mapToInt(Part::y).max().orElse(-1);
    }

    @Test void noFloatingSectionsAtIntermediateStages() {
        for (int level : PARTS.stream().mapToInt(Part::threshold).distinct().toArray()) {
            connected(level, level);
            connected(level, 0);
            connected(0, level);
        }
    }

    @Test void persistedLayoutsKeepTheirExactBlockOrder(){
        // Existing worlds store a bit per part. Publish a new layout instead of changing its indices.
        assertSame(HubReactorShell.CLASSIC,HubReactorShell.saved(674325325));
        assertSame(HubReactorShell.CERAMIC,HubReactorShell.saved(2103283797));
        assertSame(HubReactorShell.INDUSTRIAL,HubReactorShell.saved(-161090098));
        assertSame(HubReactorShell.AURORA,HubReactorShell.saved(1333510281));
        assertSame(HubReactorShell.AURORA_INDUSTRIAL,HubReactorShell.saved(1784114410));
    }

    @Test void polarisPalettesKeepEveryStageConnectedAndUseTheSameGeometry(){
        var panels=HubReactorShell.INDUSTRIAL.parts;
        var ceramic=HubReactorShell.CERAMIC.parts;
        assertSame(HubReactorShell.CLASSIC,HubReactorShell.saved(PARTS.hashCode()));
        assertEquals(ceramic.size(),panels.size());
        assertTrue(panels.stream().anyMatch(p->p.block().startsWith("xtonesreworked:")));
        int prev=-1;
        for(int i=0;i<panels.size();i++){
            var p=panels.get(i);
            assertEquals(ceramic.get(i),new Part(p.x(),p.y(),p.z(),ceramic.get(i).block(),p.side(),p.threshold()));
            assertTrue(ceramic.get(i).block().startsWith("minecraft:"));
            assertTrue(Math.abs(p.x())<=RADIUS && Math.abs(p.z())<=RADIUS && p.y()>=0 && p.y()<HEIGHT);
            assertTrue(Math.abs(p.x())>8 || Math.abs(p.y()-19)>8);
            int next=index(p.x(),p.y(),p.z());
            assertTrue(next>prev);prev=next;
        }
        for(int level:panels.stream().mapToInt(Part::threshold).distinct().toArray()){
            connected(panels,level,level);
            connected(panels,level,0);
            connected(panels,0,level);
            connected(panels,10000,level);
            connected(panels,level,10000);
        }
    }

    @Test void newSitesUseAuroraAndOnlyApplyCompletePanelSets() {
        var vanilla=HubReactorShell.AURORA;
        var industrial=HubReactorShell.AURORA_INDUSTRIAL;
        assertSame(industrial,HubReactorShell.choose(id->true));
        assertSame(vanilla,HubReactorShell.choose(id->id.startsWith("minecraft:")));
        assertTrue(industrial.materials.stream().anyMatch(id->id.startsWith("xtonesreworked:")));
        for (String id:industrial.materials) if (id.startsWith("xtonesreworked:"))
            assertSame(vanilla,HubReactorShell.choose(block->!block.equals(id)));
        assertEquals(vanilla.parts.size(),industrial.parts.size());
        for (int i=0;i<vanilla.parts.size();i++) {
            var a=vanilla.parts.get(i);
            var b=industrial.parts.get(i);
            assertTrue(a.block().startsWith("minecraft:"));
            assertEquals(a,new Part(b.x(),b.y(),b.z(),a.block(),b.side(),b.threshold()));
        }
    }

    private static void connected(int normal, int expert) {
        connected(PARTS,normal,expert);
    }

    private static void connected(java.util.List<Part> parts,int normal, int expert) {
        boolean[] blocks = new boolean[(HEIGHT + 2) * LAYER];
        int total = 0;
        for (Part p : parts) {
            if (!p.earned(normal, expert)) continue;
            blocks[index(p.x(), p.y(), p.z())] = true;
            total++;
        }
        if (total == 0) return;
        int[] queue = new int[total];
        queue[0] = index(0, 0, 0);
        assertTrue(blocks[queue[0]]);
        blocks[queue[0]] = false;
        int found = 1;
        int[] neighbours = {1, -1, WIDTH, -WIDTH, LAYER, -LAYER};
        for (int i = 0; i < found; i++) {
            for (int delta : neighbours) {
                int next = queue[i] + delta;
                if (blocks[next]) {
                    blocks[next] = false;
                    queue[found++] = next;
                }
            }
        }
        assertEquals(total, found, "Detached section at " + normal + "/" + expert);
    }
}
