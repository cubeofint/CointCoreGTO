package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.HashMap;

import static Crazer.cubeofinterest.cointcoregto.industry.HubResonanceWorldLayout.*;
import static org.junit.jupiter.api.Assertions.*;

class HubResonanceWorldLayoutTest {
    private record Pos(int x, int y, int z) {}

    @Test void theLobbyGatePreservesTheThresholdAndAllThreeExitLanes() {
        var blocks = new HashMap<Pos, Character>();
        for (var cell : BLOCKS) {
            assertTrue(Math.abs(cell.right()) <= SIDE && cell.up() >= 0 && cell.up() <= TOP);
            assertTrue(cell.front() >= -BACK && cell.front() <= FRONT);
            assertTrue("XUHDBAFLS".indexOf(cell.material()) >= 0);
            assertNull(blocks.put(new Pos(cell.right(), cell.up(), cell.front()), cell.material()));
            if (Math.abs(cell.front()) <= 1 && cell.up() >= 5)
                assertTrue(Math.hypot(cell.right(), cell.up() + .5 - 12.4) > 7.3);
        }
        assertEquals(1342, blocks.size());
        for (int lane = -1; lane <= 1; lane++) {
            assertEquals('S', blocks.get(new Pos(lane, 0, FRONT)).charValue());
            assertEquals('B', blocks.get(new Pos(lane, 4, 4)).charValue());
            assertFalse(blocks.containsKey(new Pos(lane, 5, 4)));
            assertFalse(blocks.containsKey(new Pos(lane, 6, 4)));
        }
    }
}
