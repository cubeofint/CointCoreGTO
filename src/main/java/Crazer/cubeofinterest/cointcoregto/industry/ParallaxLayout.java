package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

/** Relative to the point on the ground below the rotor. Front is +Z. */
final class ParallaxLayout {
    static final int FRONT = 17;
    private static final int SIDE = 17, BACK = 6, HEIGHT = 27;
    private static final Map<Character, String> MATERIALS = Map.of(
            'U', "gtocore:strengthen_the_base_block",
            'H', "gtocore:integral_framework_uv",
            'D', "ad_astra:steel_plating",
            'B', "xtonesreworked:vect_block_2",
            'A', "xtonesreworked:azur_block_1",
            'F', "factory_blocks:sturdy",
            'L', "ad_astra:glowing_iron_pillar",
            'S', "minecraft:polished_blackstone_slab");

    private ParallaxLayout() {}

    static ProjectWorksLayout build() {
        int width = 2 * SIDE + 1;
        String[][] aisles = new String[BACK + FRONT + 2][HEIGHT];
        for (int z = -BACK; z <= FRONT + 1; z++) {
            for (int y = 0; y < HEIGHT; y++) {
                StringBuilder row = new StringBuilder(width);
                for (int x = -SIDE; x <= SIDE; x++) row.append(cell(Math.abs(x), y, z));
                aisles[z + BACK][y] = row.toString();
            }
        }
        return new ProjectWorksLayout(width, HEIGHT, aisles.length, aisles, MATERIALS.keySet(), MATERIALS);
    }

    private static char cell(int x, int y, int z) {
        if (x == 0 && y == 0 && z == FRONT) return 'X';
        int depth = Math.abs(z);
        if (x <= 2 && z >= -3 && (y <= 5 || z > 5)) return bridge(x, y, z);

        // A stepped plinth inside each foot, with a central brace beneath the rotor.
        if (y == 0 && (depth <= 3 && x <= 14 || x >= 11 && x <= 15 && depth <= 5)) return 'U';
        if (y <= 4 && x >= 12 && x <= 14 && depth <= 4) return y == 4 ? 'F' : 'D';
        if (y <= 1 && depth <= 2 && x <= 9) return 'F';
        if (y == 2 && depth <= 2 && x <= 7) return 'B';
        if (y == 3 && depth <= 2 && x <= 5) return 'D';

        // The stationary backing ring is a single connected band between the moving
        // inner rim and the latches. Do not put blocks in either animation's path.
        if (depth <= 1 && x <= 10 && Math.abs(Math.hypot(x, y + .5 - 12.4) - 9) <= .74) {
            if (z == 0 && (x <= 1 || Math.abs(y - 12) <= 1)) return 'H';
            return z == 0 ? 'A' : 'B';
        }
        if (x >= 11 && x <= 12 && y >= 11 && y <= 13 && depth <= 3) return y == 12 ? 'L' : 'F';
        if (x == 10 && y == 12 && depth <= 1) return 'H';
        if (depth == 0 && x >= 12 && x <= 13 && y >= 5 && y <= 18) {
            if (y < 15) return x == 12 ? 'B' : '#';
            if (y == 15 || x == 13) return 'D';
        }
        if (x >= 13 && x <= 15 && y >= 19 && y <= 20 && depth <= 3) return y == 20 ? 'F' : 'B';

        // Reserve headroom for the projection, not the empty corners of its cuboid.
        if (x <= 16 && depth <= 5 || x >= 10 && depth == 6 && y <= 2) return '#';
        if (x == 17 && depth <= 3 && y >= 22) return '#';
        return ' ';
    }

    // Surface height in half-blocks. Slabs work in every rotation with the terminal,
    // with no directional stairs or jumps. The return point is four blocks in front.
    private static char bridge(int x, int y, int z) {
        int halfSteps = switch (z) {
            case 18 -> 1;
            case 17 -> 2;
            case 16 -> 3;
            case 15 -> 4;
            case 14 -> 5;
            case 13, 12, 11 -> 6;
            case 10, 9 -> 7;
            case 8, 7 -> 8;
            case 6, 5 -> 9;
            default -> 10;
        };
        int remaining = halfSteps - 2 * y;
        if (remaining <= 0) return y < 9 ? '#' : ' ';
        if (remaining == 1) return 'S';
        if (remaining == 2) return x == 2 ? 'D' : 'B';
        if (z <= 4) return y == 0 ? 'U' : 'F';
        if (x == 2 && z % 4 == 0) return y == 0 ? 'U' : 'L';
        if (z >= 12 || remaining <= 4) return x == 2 ? 'A' : 'F';
        return ' ';
    }
}
