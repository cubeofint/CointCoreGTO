package Crazer.cubeofinterest.cointcoregto;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/** One suspended, walkable outcrop inside a 3x3 chunk footprint. No new terrain per visitor. */
final class UmbraIsland {
    private UmbraIsland() {}

    enum Material {
        STONE, BASALT, OBSIDIAN, BRICKS, INLAY, LAMP,
        VIOLET, PURPLE, AMETHYST, LILAC, CYAN, ORE, EXIT
    }

    record Cell(int x, int y, int z) {}
    static final Cell LANDING = new Cell(8, 81, 18);
    static final Cell SEAM = new Cell(8, 81, 4);
    static final List<Cell> VEINS = List.of(SEAM, new Cell(4,81,-2), new Cell(12,81,-2),
            new Cell(-1,81,7), new Cell(17,81,7), new Cell(4,81,17), new Cell(12,81,17));
    static final Cell RETURN = new Cell(8, 81, 22);

    private final Map<Cell, Material> stones = new LinkedHashMap<>();

    private void put(int x, int y, int z, Material m) {
        stones.put(new Cell(8 + x, 80 + y, 8 + z), m);
    }

    static Map<Cell, Material> layout() {
        var island = new UmbraIsland();
        island.base();
        island.crystals();
        island.returnArch();
        for (var vein : VEINS) island.stones.put(vein,Material.ORE);
        // The last block doubles as the completion marker.
        island.stones.put(RETURN, Material.EXIT);
        return island.stones;
    }

    private static double noise(int x, int z) {
        int n = (x * 0x9E3779B9) ^ (z * 0x85EBCA6B);
        n = (n ^ (n >>> 16)) * 0x7FEB352D;
        return ((n ^ (n >>> 15)) & 4095) / 4096.0;
    }

    private void base() {
        for (int x = -15; x <= 15; x++) {
            for (int z = -15; z <= 17; z++) {
                double d = Math.hypot(x / 14.0, (z - 1) / 16.0);
                if (d + .12 * noise(x, z) > 1.04) continue;
                if (Math.abs(x) > 2 && Math.abs(z - 3 - Math.sin(x * .5)) < 1.9) continue;

                int depth = (int) (1 + 6 * (1 - d) + 2 * noise(z, x));
                for (int y = -depth; y <= 0; y++) {
                    double t = noise(x + y * 31, z);
                    put(x, y, z, t < .15 ? Material.BASALT : t < .3 ? Material.OBSIDIAN : Material.STONE);
                }
                if (Math.abs(x) <= 2 && z >= -2 && z <= 14) {
                    var path = Math.abs(x) < 2 ? Material.BRICKS :
                            z % 3 == 0 ? Material.LAMP : Material.INLAY;
                    put(x, 0, z, path);
                }
            }
        }
        // Glowing seams mark both banks, with a continuous five-wide deck at the centre.
        for (int sign : new int[]{-1, 1}) {
            for (int z = 0; z <= 6; z++) {
                put(3 * sign, 0, z, Material.VIOLET);
                put(4 * sign, 0, z, z%3==0?Material.LAMP:Material.INLAY);
            }
            for (int i = 0; i < 6; i++) {
                int x = sign * (16 + i % 4 * 2);
                int y = i * 5 % 12 - 4;
                int z = -18 + i * 7;
                put(x, y, z, Material.OBSIDIAN);
                put(x, y - 1, z, Material.STONE);
                put(x + sign, y, z, Material.BASALT);
                if (i % 2 == 0) put(x, y + 1, z, Material.LILAC);
            }
        }
    }

    private void crystals() {
        for (int sign : new int[]{-1, 1}) {
            spike(sign * 10, -5, sign < 0 ? 18 : 15, 2, sign * 3);
            spike(sign * 12, -2, sign < 0 ? 9 : 11, 1, sign * 4);
            spike(sign * 7, -9, sign < 0 ? 8 : 10, 1, -sign);
            spike(sign * 6, -2, sign < 0 ? 6 : 5, 1, sign * 2);
            spike(sign * 4, -5, 4, 1, -sign);
            spike(sign * 8, 8, sign < 0 ? 9 : 11, 2, sign * 3);
            spike(sign * 5, 7, 5, 1, -sign);
            spike(sign * 6, 12, 4, 1, sign * 2);
        }
        spike(0, -6, 4, 1, 0);
        put(0, 0, -4, Material.INLAY);
        put(-1, 0, -4, Material.LAMP);
        put(1, 0, -4, Material.LAMP);
    }

    private void spike(int cx, int cz, int height, int radius, int drift) {
        for (int y = -1; y <= height; y++) {
            int dx = Math.round(drift * Math.max(0, y) / (float) height);
            int r = y == height ? 0 : y >= height - 2 ? 1 : radius;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                int dist = Math.abs(x) + Math.abs(z);
                if (dist > r + (r == 2 ? 1 : 0)) continue;
                Material m;
                if (y <= 0) m = Material.OBSIDIAN;
                else if (y >= height - 1) m = dist == 0 ? Material.LAMP : Material.CYAN;
                else if (dist == 0) m = y % 3 == 0 ? Material.LAMP : Material.AMETHYST;
                else if (y >= height - 3) m = Material.LILAC;
                else if (x + z < 0) m = Material.VIOLET;
                else m = x > 0 ? Material.AMETHYST : Material.PURPLE;
                put(cx + x + dx, y, cz + z, m);
            }
        }
    }

    private void returnArch() {
        for (int sign : new int[]{-1, 1}) {
            for (int y = 1; y <= 5; y++) {
                put(sign * 3, y, 14, y == 3 ? Material.LAMP : Material.INLAY);
                put(sign * 2, y, 14, Material.CYAN);
            }
            put(sign * 2, 5, 14, Material.INLAY);
            put(sign, 5, 14, Material.LAMP);
            put(sign, 1, 14, Material.INLAY);
        }
        put(0, 5, 14, Material.INLAY);
    }
}
