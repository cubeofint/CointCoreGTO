package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;

/** Aurora. Coordinates are relative to the centre of the foundation. The two
 * transverse solenoids face each other through the open north/south gallery. */
public final class HubReactorAurora {
    public static final int RADIUS = 24, HEIGHT = 60, CORE_Y = 29;

    private static final String CERAMIC = "minecraft:white_concrete", SILVER = "minecraft:smooth_stone",
            GRAPHITE = "minecraft:polished_deepslate", RIB = "minecraft:deepslate_tiles",
            VOID = "minecraft:black_concrete", VENT = "minecraft:polished_blackstone",
            COPPER = "minecraft:waxed_cut_copper", LIGHT = "minecraft:sea_lantern";

    private record Circuit(String stripe, String lamp, String glass) {}
    private static final Circuit NORMAL = new Circuit("minecraft:light_blue_concrete", LIGHT,
            "minecraft:light_blue_stained_glass");
    private static final Circuit EXPERT = new Circuit("minecraft:orange_concrete", "minecraft:ochre_froglight",
            "minecraft:orange_stained_glass");
    private static final Circuit SEAM = new Circuit(SILVER, LIGHT, "minecraft:light_gray_stained_glass");

    // Exclusive upper bounds of foundation, cooling, lower magnets, power lines,
    // stabilizers, confinement, controls, injector and the final lock.
    private static final int[] COURSES = {2, 8, 16, 24, 34, 42, 49, 56, HEIGHT};
    private static final int WIDTH = RADIUS + 1;

    private HubReactorAurora() {}

    /** Reuse the same immutable and ordered blueprint as the vanilla-material site. */
    public static List<Part> preview() { return HubReactorShell.AURORA.parts; }

    public static List<Part> build() {
        var parts = new ArrayList<Part>();
        var quadrant = new ArrayList<Integer>();
        int bottom = 0;
        for (int stage = 0; stage < COURSES.length; stage++) {
            quadrant.clear();
            for (int y = bottom; y < COURSES[stage]; y++) course(y, quadrant);
            int first = 10000 * stage / COURSES.length + 1;
            int last = 10000 * (stage + 1) / COURSES.length;
            for (int i = 0; i < quadrant.size(); i++) {
                int cell = quadrant.get(i);
                int y = cell / (WIDTH * WIDTH), x = cell / WIDTH % WIDTH, z = cell % WIDTH;
                int threshold = first + i * (last - first) / (quadrant.size() - 1);
                // One threshold per mirrored group, including the two circuit colours.
                for (int dx = -x; dx <= x; dx += Math.max(1, 2 * x)) {
                    int side = dx < 0 ? 0 : dx > 0 ? 1 : 2;
                    String block = material(x, y, z, dx < 0 ? NORMAL : dx > 0 ? EXPERT : SEAM);
                    parts.add(new Part(dx, y, z, block, side, threshold));
                    if (z > 0) parts.add(new Part(dx, y, -z, block, side, threshold));
                }
            }
            bottom = COURSES[stage];
        }
        return List.copyOf(parts);
    }

    /** Grow a course from its feet. Each half stands alone even if the other
     * server delivers nothing. The seam may grow from either half, never the
     * reverse, except for the first two neighbours of the foundation centre. */
    private static void course(int y, List<Integer> order) {
        boolean[] waiting = new boolean[WIDTH * WIDTH];
        var ready = new PriorityQueue<Integer>();
        int count = 0;
        for (int x = 0; x <= RADIUS; x++) for (int z = 0; z <= RADIUS; z++) {
            if (material(x, y, z, SEAM) == null) continue;
            count++;
            if (y == 0 ? x == 0 && z == 0 : material(x, y - 1, z, SEAM) != null)
                ready.add((x + z) * WIDTH + x);
            else waiting[x * WIDTH + z] = true;
        }
        while (!ready.isEmpty()) {
            int key = ready.remove();
            int x = key % WIDTH, z = key / WIDTH - x;
            count--;
            order.add((y * WIDTH + x) * WIDTH + z);
            if (x != 0 || y == 0 && z == 0) visit(x + 1, z, waiting, ready);
            visit(x - 1, z, waiting, ready);
            visit(x, z + 1, waiting, ready);
            visit(x, z - 1, waiting, ready);
        }
        if (count != 0) throw new IllegalStateException("Unsupported Aurora course at y=" + y + ": " + count);
    }

    private static void visit(int x, int z, boolean[] waiting, PriorityQueue<Integer> ready) {
        if (x < 0 || x > RADIUS || z < 0 || z > RADIUS || !waiting[x * WIDTH + z]) return;
        waiting[x * WIDTH + z] = false;
        ready.add((x + z) * WIDTH + x);
    }

    private static int radius(int a, int b) {
        return (int) Math.round(Math.sqrt(a * a + b * b));
    }

    private static String material(int x, int y, int z, Circuit c) {
        int r = radius(x, z);
        // Distance to the nearest of the eight cardinal and diagonal busbars.
        int rail = Math.min(Math.min(x, z), (7 * Math.abs(x - z) + 5) / 10);
        if (y < 2) return apron(y, r, rail, c);
        if (y < 8) return cooling(y, r, rail, c);
        if (y >= 49) return injector(y, r, rail, c);
        if (y >= 13 && y <= 45) {
            String brace = arch(x, Math.abs(y - CORE_Y), z, c);
            if (brace != null) return brace;
        }
        if (y <= 15 || y >= 42) return magnet(y <= 15 ? 15 - y : y - 42, r, rail, c);
        if (y <= 17 && r <= 20 - y) {
            if (r <= 1) return LIGHT;
            return r == 20 - y ? SILVER : COPPER;
        }
        return null;
    }

    private static String apron(int y, int r, int rail, Circuit c) {
        if (r > RADIUS) return null;
        if (y == 0) return r == RADIUS ? GRAPHITE : RIB;
        if (r >= 23) {
            if (rail > 3) return null;
            return rail == 0 ? c.lamp : rail == 3 ? SILVER : GRAPHITE;
        }
        if (r == 22) return rail <= 2 ? CERAMIC : GRAPHITE;
        if (r >= 13 && r <= 16 && rail > 1) return null;
        if (rail == 0) return r % 4 == 0 ? c.lamp : c.stripe;
        if (r == 21 || r == 11) return rail == 1 ? SILVER : VOID;
        if (rail == 1) return GRAPHITE;
        return r == 19 || r == 10 ? COPPER : RIB;
    }

    // Recessed coolant race, radial pump lines and a skirt of heat exchangers.
    private static String cooling(int y, int r, int rail, Circuit c) {
        if (r <= 6) {
            if (r <= 2) return r == 2 ? RIB : null;
            if (r == 5) return y == 4 || y == 6 ? c.lamp : COPPER;
            return rail == 0 || y == 2 || y == 7 ? GRAPHITE : null;
        }
        if (r < 14) {
            if (rail > 1 || y >= 4 && y <= 6) return null;
            return rail == 0 ? (y == 3 ? c.glass : c.lamp) : VENT;
        }
        if (r > 18) {
            if (r > 22 - (y - 2) / 2 || rail > 2) return null;
            if (y == 2 || rail == 2) return GRAPHITE;
            return rail == 1 ? SILVER : y % 3 == 0 ? c.lamp : c.stripe;
        }
        if (y == 2 || y == 7) {
            if (r >= 14 && r <= 16 && rail > 1) return null;
            return r == 18 ? SILVER : GRAPHITE;
        }
        if (rail <= 1) return r == 18 ? CERAMIC : RIB;
        if (r == 14) return rail == 2 ? VENT : null;
        if (r == 16) return y == 3 || y == 6 ? COPPER : y == 4 ? c.lamp : null;
        if (r == 17) return rail % 2 == 0 ? GRAPHITE : c.glass;
        if (r == 18 && rail % 2 == 0) return y == 3 || y == 6 ? SILVER : VOID;
        return null;
    }

    // The annular magnets have a hollow between the eight shoes and the beam lens.
    // Course zero bridges the upper arch feet before the injector can be capped.
    private static String magnet(int h, int r, int rail, Circuit c) {
        if (r <= 6) {
            if (r <= 2) return h == 0 ? LIGHT : r == 2 ? RIB : null;
            if (h == 0) return r == 6 ? GRAPHITE : r == 5 ? c.lamp : SILVER;
            if (h == 1 || h == 5) return r == 6 ? CERAMIC : GRAPHITE;
            if (r == 6) return rail == 0 ? SILVER : h == 3 ? c.glass : COPPER;
            return r == 5 && h == 3 ? c.lamp : null;
        }
        if (r <= 11) {
            if (h == 0 || h == 5) return rail == 0 ? c.lamp : rail == 1 ? GRAPHITE : null;
            return (h == 1 || h == 4) && rail <= 1 ? COPPER : null;
        }
        if (r > 19) return null;
        if (h == 0) {
            if (r > 16 && rail > 1) return null;
            if (r == 12) return c.lamp;
            return rail <= 1 ? SILVER : r == 13 ? VOID : GRAPHITE;
        }
        if (h == 1 || h == 5) {
            if (r == 19 && rail > 2) return null;
            if (r >= 14 && r <= 16 && rail > 1) return null;
            if (r == 18) return rail <= 2 ? CERAMIC : SILVER;
            return r >= 16 ? GRAPHITE : RIB;
        }
        if (h >= 6) {
            if (r > 17 || r < 15 || r < 17 && rail > 2) return null;
            return rail <= 2 ? (rail == 0 ? c.stripe : SILVER) : r == 17 ? VENT : GRAPHITE;
        }
        if (r == 19) return rail <= 1 ? h == 3 ? c.stripe : CERAMIC : null;
        if (r == 18) return rail <= 2 ? h == 3 ? VOID : SILVER : null;
        if (r == 17 || r == 12) return h == 3 ? c.glass : COPPER;
        if (r == 16 || r == 13) return h == 3 ? c.lamp : null;
        return rail <= 1 ? RIB : null;
    }

    // The four outer load paths sweep out and back around the star. Their
    // narrower forward vanes stop short of the equator and leave the core visible.
    private static String arch(int x, int dy, int z, Circuit c) {
        if (x < 12) return null;
        int sweep = (dy * dy + 16) / 32;
        int u = x - (20 - sweep), v = z - (10 + sweep / 3);
        if (Math.abs(u) <= 2 && Math.abs(v) <= 2 && Math.abs(u) + Math.abs(v) <= 3) {
            if (dy == 12 || dy == 4) return u == 0 || v == 0 ? COPPER : GRAPHITE;
            if (v == 2) return u == 0 ? (dy % 5 == 0 ? c.lamp : c.glass) : CERAMIC;
            if (v == 1 && u == 0) return c.lamp;
            if (u == 2) return v == 0 ? c.stripe : SILVER;
            if (u == -2) return v == 0 ? c.lamp : GRAPHITE;
            if (v == -2) return VENT;
            return u == 0 ? c.stripe : RIB;
        }
        if (dy < 8 && x == 12 && z == 18) return dy % 4 == 0 ? c.lamp : c.glass;
        if (dy >= 8) {
            int a = x - (14 - (16 - dy) / 4), b = z - (14 + (16 - dy) / 2);
            if (Math.abs(a) <= 1 && Math.abs(b) <= 1) {
                if (dy == 8) return a == 0 ? c.lamp : GRAPHITE;
                if (dy == 9) return SILVER;
                if (a == 0) return b == 1 ? c.stripe : VOID;
                return b == 1 ? CERAMIC : GRAPHITE;
            }
        }
        return stabilizer(x, dy, z, c);
    }

    // A transverse pair of solenoids, each with a four-spoke rotor and an
    // offset annular race. The central barrel faces into the plasma.
    private static String stabilizer(int x, int dy, int z, Circuit c) {
        if (dy >= 7 && x >= 15 && x <= 18 && z <= 2) {
            if (dy == 7 || dy == 13) return COPPER;
            if (x == 18) return z == 0 ? c.lamp : GRAPHITE;
            if (x == 15) return z == 0 ? c.glass : RIB;
            return z == 2 ? SILVER : VOID;
        }
        int r = radius(dy, z);
        if (r > 9) return null;
        if (r <= 3) {
            if (x == 12 || x == 24) return r <= 1 ? c.lamp : r == 2 ? GRAPHITE : null;
            if (x == 13 || x == 22) return r == 3 ? SILVER : VENT;
            if (x == 15 || x == 20 || x == 23) return r == 3 ? COPPER : RIB;
            return r == 3 ? c.glass : r == 2 ? c.lamp : GRAPHITE;
        }
        if (r <= 6) {
            if (x < 16 || x > 19 || dy > 1 && z > 1) return null;
            return x == 19 ? c.stripe : x == 16 ? c.lamp : GRAPHITE;
        }
        if (x < 16 || x > 22) return null;
        if (x == 22) return r == 8 ? (dy <= 1 || z <= 1 ? c.lamp : SILVER) : null;
        if (x == 21) return r == 8 ? c.stripe : GRAPHITE;
        if (x == 19) return r == 9 ? c.glass : c.lamp;
        if (x == 16) return r == 7 ? COPPER : SILVER;
        return dy <= 1 || z <= 1 ? CERAMIC : VENT;
    }

    private static String injector(int y, int r, int rail, Circuit c) {
        if (y == 49) {
            if (r <= 7) return r == 7 ? SILVER : GRAPHITE;
            if (r < 14) return rail <= 1 ? (rail == 0 ? COPPER : VENT) : null;
            return r <= 17 && rail <= 2 ? CERAMIC : r == 17 ? RIB : null;
        }
        if (r >= 10) {
            int d = r - (15 - (y - 50) / 2);
            if (y > 56 || Math.abs(d) > 1 || rail > 1) return null;
            if (y == 56) return d == 0 ? c.lamp : GRAPHITE;
            if (rail == 0) return d == 1 ? c.glass : c.lamp;
            return d == 1 ? SILVER : GRAPHITE;
        }
        if (y == 59) return r == 0 ? LIGHT : null;
        if (y == 58) return r > 3 ? null : r <= 1 ? LIGHT : GRAPHITE;
        if (y == 57) return r > 6 ? null : r >= 5 ? SILVER : rail == 0 ? c.lamp : GRAPHITE;
        if (y == 56) return r > 8 ? null : r >= 7 ? COPPER : RIB;
        if (r <= 2) return r == 2 ? GRAPHITE : LIGHT;
        if (r <= 5) return r < 5 ? null : rail == 0 ? CERAMIC : y == 51 || y == 54 ? COPPER : VENT;
        if (y == 50 || y == 55) return r <= 8 ? (rail == 0 ? SILVER : GRAPHITE) : null;
        if (r == 6) return y == 53 ? c.lamp : GRAPHITE;
        if (r == 7) return y == 53 ? c.glass : SILVER;
        return r == 8 && rail == 0 ? c.stripe : null;
    }
}
