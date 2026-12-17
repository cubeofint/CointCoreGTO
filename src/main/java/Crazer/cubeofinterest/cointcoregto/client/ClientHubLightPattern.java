package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;

import java.util.LinkedHashMap;

/** One byte per cube face in cube_all UV space. The four edges precede the four corners, clockwise from north. */
final class ClientHubLightPattern {
    record Sample(Vec3i offset, long flags) {}
    static final Sample[] LAMPS = samples(false);
    static final Sample[] STRIPS = samples(true);
    private static final int[] TILES = new int[256];

    static {
        // Sorted canonical masks match scripts/horizon/BakeStationLights.java.
        int next = 0;
        for (int mask = 0; mask < 256; mask++) {
            int linked = mask & 15;
            for (int i = 0; i < 4; i++) {
                // A corner connection is only valid if both intermediate neighbours are absent.
                if ((mask & (1 << i | 1 << ((i + 1) & 3))) == 0) linked |= mask & (16 << i);
            }
            TILES[mask] = linked == mask ? next++ : TILES[linked];
        }
    }

    private ClientHubLightPattern() {}

    static int tile(long connections, Direction face) {
        return TILES[(int)(connections >>> (face.ordinal() * 8)) & 255];
    }

    private static Sample[] samples(boolean corners) {
        // A shared edge neighbour contributes to four faces. Read it only once per chunk bake.
        var nearby = new LinkedHashMap<Vec3i, Long>();
        for (Direction side : Direction.values()) {
            Direction up = switch (side) {
                case UP -> Direction.NORTH;
                case DOWN -> Direction.SOUTH;
                default -> Direction.UP;
            };
            Direction right = side.getAxis().isVertical() ? Direction.EAST : side.getCounterClockWise();
            Direction[] edges = {up, right, up.getOpposite(), right.getOpposite()};
            for (int i = 0; i < 4; i++) {
                var offset = edges[i].getNormal();
                long bit = 1L << (side.ordinal() * 8 + i);
                nearby.merge(offset, bit, (a,b) -> a | b);
                if (corners) nearby.merge(offset.relative(edges[(i + 1) & 3]), bit << 4, (a,b) -> a | b);
            }
        }
        return nearby.entrySet().stream().map(e -> new Sample(e.getKey(), e.getValue())).toArray(Sample[]::new);
    }
}
