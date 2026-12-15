package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAurora.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorAuroraTest {
    private static final List<Part> PARTS = build();
    private static final int WIDTH = RADIUS * 2 + 3, LAYER = WIDTH * WIDTH;

    private static int at(int x, int y, int z) {
        return (y + 1) * LAYER + (x + RADIUS + 1) * WIDTH + z + RADIUS + 1;
    }

    @Test void allNineStagesHaveExactEndpointsAndStableCourseOrder() {
        assertEquals(PARTS, build());
        assertTrue(PARTS.size() >= 17000 && PARTS.size() < 27000);
        int[] tops = {1, 7, 15, 23, 33, 41, 48, 55, 59};
        int index = 0, priorHeight = -1, priorThreshold = 0;
        for (int stage = 0; stage < tops.length; stage++) {
            int end = 10000 * (stage + 1) / tops.length;
            assertEquals(10000 * stage / tops.length + 1, PARTS.get(index).threshold());
            int start = index;
            while (index < PARTS.size() && PARTS.get(index).threshold() <= end) {
                var part = PARTS.get(index++);
                assertTrue(part.threshold() >= priorThreshold && part.y() >= priorHeight);
                assertTrue(part.y() <= tops[stage] && (stage == 0 || part.y() > tops[stage - 1]));
                priorThreshold = part.threshold();
                priorHeight = part.y();
            }
            assertTrue(index > start);
            assertEquals(end, priorThreshold);
            assertEquals(tops[stage], priorHeight);
        }
        assertEquals(PARTS.size(), index);
        var cap = PARTS.get(index - 1);
        assertEquals(new Part(0, 59, 0, "minecraft:sea_lantern", 2, 10000), cap);
        assertFalse(cap.earned(9999, 10000));
        assertFalse(cap.earned(10000, 9999));
    }

    @Test void symmetricOpenChamberAndFullEnvelope() {
        var index = new Part[(HEIGHT + 2) * LAYER];
        var palette = Set.of("white_concrete", "smooth_stone", "polished_deepslate", "deepslate_tiles",
                "black_concrete", "polished_blackstone", "waxed_cut_copper", "sea_lantern", "ochre_froglight",
                "light_blue_concrete", "orange_concrete", "light_blue_stained_glass", "orange_stained_glass",
                "light_gray_stained_glass");
        assertEquals(49, 2 * RADIUS + 1);
        assertEquals(60, HEIGHT);
        assertEquals(29, CORE_Y);
        for (Part p : PARTS) {
            assertTrue(Math.abs(p.x()) <= RADIUS && Math.abs(p.z()) <= RADIUS && p.y() >= 0 && p.y() < HEIGHT);
            assertTrue(p.block().startsWith("minecraft:") && palette.contains(p.block().substring(10)));
            assertTrue(Math.abs(p.y() - CORE_Y) > 11 || Math.abs(p.x()) > 11);
            assertEquals(p.x() == 0 ? 2 : p.x() < 0 ? 0 : 1, p.side());
            int slot = at(p.x(), p.y(), p.z());
            assertNull(index[slot]);
            index[slot] = p;
        }
        for (int d : new int[]{-RADIUS, RADIUS}) {
            assertNotNull(index[at(d, CORE_Y, 0)]);
            assertNotNull(index[at(0, 0, d)]);
        }
        for (Part p : PARTS) {
            Part back = index[at(p.x(), p.y(), -p.z())];
            assertEquals(p.block(), back.block());
            assertEquals(p.threshold(), back.threshold());
            if (p.x() < 0) {
                Part mirror = index[at(-p.x(), p.y(), p.z())];
                assertEquals(p.threshold(), mirror.threshold());
                if (p.block().equals("minecraft:sea_lantern") && p.block().equals(mirror.block())) continue;
                assertEquals(p.block().replace("light_blue", "orange")
                        .replace("sea_lantern", "ochre_froglight"), mirror.block());
            }
        }
    }

    @Test void everyFundedBlockHasAPreviouslyFundedNeighbourForAnyPairOfContributions() {
        // Induction on the saved part order covers all 10001² funding pairs, including
        // partial delivery from just one server. The centre seam follows the mean. At
        // least one half can always carry that mean, but the reverse is not guaranteed.
        var seen = new Part[(HEIGHT + 2) * LAYER];
        int[] offsets = {-1, 1, -WIDTH, WIDTH, -LAYER, LAYER};
        assertEquals(new Part(0, 0, 0, "minecraft:deepslate_tiles", 2, 1), PARTS.get(0));
        for (Part p : PARTS) {
            int slot = at(p.x(), p.y(), p.z());
            boolean connected = slot == at(0, 0, 0);
            for (int delta : offsets) {
                Part q = seen[slot + delta];
                if (q == null) continue;
                if (q.side() == p.side() && q.threshold() <= p.threshold()) connected = true;
                if (q.side() == 2 && 2 * q.threshold() <= p.threshold()) connected = true;
            }
            if (p.side() == 2) {
                Part left = seen[slot - WIDTH], right = seen[slot + WIDTH];
                if (left != null && right != null && left.threshold() <= p.threshold()
                        && right.threshold() <= p.threshold()) connected = true;
            }
            assertTrue(connected, p::toString);
            seen[slot] = p;
        }
    }
}
