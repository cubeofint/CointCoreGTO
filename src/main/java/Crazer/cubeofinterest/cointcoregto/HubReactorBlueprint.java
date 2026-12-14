package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;

/** Vanilla, full-cube reactor shell. Coordinates are relative to the centre of the foundation. */
public final class HubReactorBlueprint {
    public static final int RADIUS = 15, HEIGHT = 40;

    private static final String FRAME = "minecraft:polished_deepslate";
    private static final String DARK = "minecraft:polished_blackstone";
    private static final String TILE = "minecraft:deepslate_tiles";
    private static final String STEEL = "minecraft:smooth_stone";
    private static final String SHELL = "minecraft:white_concrete";
    private static final String COIL = "minecraft:waxed_cut_copper";
    private static final String LIGHT = "minecraft:sea_lantern";

    private HubReactorBlueprint() {}

    public record Part(int x, int y, int z, String block, int side, int threshold) {
        public boolean earned(int normal, int expert) {
            int progress = switch (side) {
                case 0 -> normal;
                case 1 -> expert;
                case 2 -> (normal + expert) / 2;
                default -> throw new IllegalStateException("Unknown reactor side");
            };
            return progress >= threshold;
        }
    }

    /** Left and right as seen from the south. The centre seam follows the combined supply. */
    public static final List<Part> PARTS = build();

    private static List<Part> build() {
        var parts = new ArrayList<Part>();
        // Fixed traversal order also serves as the persistent block index.
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                int side = x < 0 ? 0 : x > 0 ? 1 : 2;
                String stripe = x < 0 ? "minecraft:light_blue_concrete" : x > 0 ? "minecraft:orange_concrete" : STEEL;
                String lamp = x > 0 ? "minecraft:ochre_froglight" : LIGHT;
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    int a = Math.abs(x), b = Math.abs(z);
                    int major = Math.max(a, b), minor = Math.min(a, b);
                    // Eight facets, including full-width 45 degree chamfers.
                    int r = Math.max(major, (5 * (a + b) + 6) / 7);
                    boolean spoke = minor <= 1 || major - minor <= 1;
                    String material;
                    if (y <= 2) material = deck(y, r, spoke, minor, stripe, lamp);
                    else if (y <= 10 || y >= 28 && y <= 35)
                        material = magnet(Math.min(y, 38 - y), r, minor, major - minor, stripe, lamp);
                    else if (y <= 27) material = strut(a, Math.abs(y - 19), b, stripe, lamp);
                    else material = crown(a, y, b, r, spoke, stripe, lamp);
                    if (material != null) parts.add(new Part(x, y, z, material, side, threshold(y, r)));
                }
            }
        }
        return List.copyOf(parts);
    }

    private static int threshold(int y, int radius) {
        // Basis points. The slab grows out from the centre, then each funded side rises in courses.
        if (y == 0) return 1 + radius * 30;
        if (y <= 2) return y == 1 ? 500 : 900;
        if (y <= 10) return 1100 + (y - 3) * 250;
        if (y <= 27) return 3000 + (y - 11) * 225;
        if (y <= 35) return 6800 + (y - 28) * 300;
        return 9100 + (y - 36) * 300;
    }

    private static String deck(int y, int r, boolean spoke, int offset, String stripe, String lamp) {
        if (r > RADIUS - y) return null;
        if (y == 0) return r == 15 ? FRAME : TILE;
        if (y == 1) return r == 14 && spoke ? lamp : DARK;
        if (r == 13) return spoke ? SHELL : FRAME;
        if (spoke) return offset == 0 || r == 8 ? stripe : STEEL;
        return r == 12 || r == 6 ? COIL : TILE;
    }

    // Twin magnet stacks. The stepped inner nozzles point into the open chamber.
    private static String magnet(int y, int r, int offset, int diagonal, String stripe, String lamp) {
        boolean clamp = offset <= 1 || diagonal <= 1;
        boolean edge = offset == 2 || diagonal == 2;
        if (r <= 5) {
            if (r == 5 && (y == 5 || y == 7 || y == 9)) return null;
            if (r <= 2) return y == 10 ? lamp : DARK;
            return switch (y) {
                case 4, 8 -> r == 5 ? STEEL : FRAME;
                case 5, 9 -> clamp ? COIL : lamp;
                case 6 -> SHELL;
                case 10 -> r == 3 ? LIGHT : DARK;
                default -> FRAME;
            };
        }
        if (r > 14) return null;
        if (r <= 8) {
            if (y == 4 || y == 8) return clamp ? COIL : TILE;
            // These spokes also carry the upper nozzle before the rest of the magnet is built.
            return clamp ? FRAME : null;
        }
        if (y == 3) return r <= 12 ? (clamp ? STEEL : FRAME) : null;
        if (y == 4 || y == 8) return r == 14 ? (clamp ? SHELL : FRAME) : TILE;
        if (y == 9) return r <= 13 ? (clamp ? STEEL : stripe) : null;
        if (y == 10) {
            if (r == 9) return lamp;
            if (r <= 11) return DARK;
            if (clamp) return r == 14 ? lamp : COIL;
            return null;
        }
        if (clamp) return y == 6 ? lamp : SHELL;
        if (edge) return FRAME;
        if (r == 14) return null;
        if (r == 13) return y == 6 ? stripe : COIL;
        return y == 6 ? DARK : FRAME;
    }

    // Four diagonal buttresses and two side busbars. No glazing across the sightlines from +/-Z.
    private static String strut(int a, int dy, int b, String stripe, String lamp) {
        if (a < 9) return null;
        if (b <= 2 && a >= 11 && a <= 14) {
            if (dy >= 7 || dy == 3) return dy == 8 ? FRAME : COIL;
            if (b == 0) return a == 14 || a == 11 ? lamp : DARK;
            if (b == 1) return FRAME;
            return a == 12 ? stripe : a == 13 ? SHELL : DARK;
        }
        if (a == 15 && b <= 1 && dy <= 2) return dy == 0 ? stripe : FRAME;
        if (b < 7 || b > 10 || a > 12 || a + b > 21) return null;
        if (dy == 8 || dy == 4) return FRAME;
        if (dy == 7 || dy == 3) return a == 9 || b == 7 ? DARK : COIL;
        if (a == 9) return b == 8 ? lamp : DARK;
        if (b == 7) return a == 10 ? stripe : DARK;
        if (a == 10) return dy == 0 ? lamp : stripe;
        if (a == 12) return b == 8 ? stripe : FRAME;
        return SHELL;
    }

    private static String crown(int a, int y, int b, int r, boolean spoke, String stripe, String lamp) {
        if (a == 10 && b <= 1 && y <= 38) return y == 38 ? lamp : FRAME;
        if (y == 36 && r <= 9) return spoke ? STEEL : TILE;
        if (y == 37 && r <= 6) return spoke ? stripe : COIL;
        if (y == 38 && r <= 4) return spoke ? SHELL : FRAME;
        if (y == 39 && r <= 2) return r == 2 ? DARK : lamp;
        return null;
    }
}
