package Crazer.cubeofinterest.cointcoregto.building;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BuildingRegionTest {
    @Test
    void normalizesInclusiveBoundsAndVisitsEveryCoordinateOnce() {
        BuildingRegion region = BuildingRegion.between(2, 0, 3, -1, -2, 1, 32768);
        assertEquals(36, region.volume());
        Set<String> positions = new HashSet<>();
        for (int i = 0; i < region.volume(); i++) {
            int x = region.x(i), y = region.y(i), z = region.z(i);
            assertTrue(x >= -1 && x <= 2 && y >= -2 && y <= 0 && z >= 1 && z <= 3);
            assertTrue(positions.add(x + ":" + y + ":" + z));
        }
        assertEquals("-1:-2:1", region.x(0) + ":" + region.y(0) + ":" + region.z(0));
        assertEquals("2:0:3", region.x(35) + ":" + region.y(35) + ":" + region.z(35));
        assertThrows(IndexOutOfBoundsException.class, () -> region.x(36));
    }

    @Test
    void enforcesSelectedVolumeIncludingUnchangedBlocksWithoutOverflow() {
        assertEquals(32768, BuildingRegion.between(0, 0, 0, 31, 31, 31, 32768).volume());
        assertThrows(IllegalArgumentException.class, () -> BuildingRegion.between(0, 0, 0, 32, 31, 31, 32768));
        assertThrows(IllegalArgumentException.class, () -> BuildingRegion.between(Integer.MIN_VALUE, 0, 0, Integer.MAX_VALUE, 0, 0, 32768));
        assertThrows(IllegalArgumentException.class, () -> BuildingRegion.between(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, 32768));
        assertEquals(Integer.MAX_VALUE, BuildingRegion.between(Integer.MAX_VALUE, 0, 0, Integer.MAX_VALUE, 0, 0, 1).x(0));
        assertEquals(Integer.MIN_VALUE, BuildingRegion.between(Integer.MIN_VALUE, 0, 0, Integer.MIN_VALUE, 0, 0, 1).x(0));
    }
}
