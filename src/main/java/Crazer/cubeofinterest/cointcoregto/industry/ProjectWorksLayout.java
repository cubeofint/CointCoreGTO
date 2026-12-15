package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

/** GT aisles run back to front and rows bottom to top. Coordinates refer to block centres.
 * The controller faces south in the preview. Outside the actual structure, spaces are
 * unconstrained, while # reserves the moving parts' swept volume. */
record ProjectWorksLayout(int width, int height, int depth, String[][] aisles,
                          Set<Character> materials, Map<Character, String> panels) {
    // C, G and P are the tier's GT casing, gearbox and pipe. All other solids are
    // resolved by registry name so the mod never needs to ship the pack's assets.
    static ProjectWorksLayout press() {
        return build(8, 14, 5, ProjectWorksLayout::pressBlock, Map.ofEntries(
                entry('D', "factory_blocks:sturdy"),
                entry('S', "ad_astra:iron_plating"),
                entry('B', "factory_blocks:scaffold"),
                entry('M', "factory_blocks:wopanel"),
                entry('A', "factory_blocks:hazard"),
                entry('F', "factory_blocks:vent"),
                entry('V', "factory_blocks:exhaust"),
                entry('L', "gtceu:orange_lamp"),
                entry('H', "gtocore:steam_assembly_block"),
                entry('U', "gtocore:ulv_hermetic_casing")));
    }

    static ProjectWorksLayout laser() {
        return build(15, 11, 6, ProjectWorksLayout::laserBlock, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('B', "ad_astra:steel_panel"),
                entry('W', "xtonesreworked:lave_block_1"),
                entry('A', "xtonesreworked:vena_block_5"),
                entry('M', "xtonesreworked:azur_block_1"),
                entry('L', "ad_astra:glowing_iron_pillar"),
                entry('T', "gtocore:industrial_frameless_glass"),
                entry('H', "gtocore:stainless_evaporation_casing"),
                entry('U', "gtocore:high_strength_concrete"),
                entry('V', "xtonesreworked:korp_block_12")));
    }

    static ProjectWorksLayout field() {
        return build(15, 29, 12, ProjectWorksLayout::fieldBlock, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('W', "xtonesreworked:lave_block_7"),
                entry('B', "xtonesreworked:vect_block_2"),
                entry('A', "xtonesreworked:myst_block_6"),
                entry('M', "xtonesreworked:zech_block_8"),
                entry('L', "ad_astra:glowing_steel_pillar"),
                entry('T', "gtocore:titanium_borosilicate_glass"),
                entry('H', "gtocore:integral_framework_ev"),
                entry('U', "gtocore:strengthen_the_base_block"),
                entry('V', "xtonesreworked:glaxx_block_8")));
    }

    @FunctionalInterface
    private interface Profile { char block(int x, int y, int z); }

    private static ProjectWorksLayout build(int radius, int height, int back, Profile profile,
                                            Map<Character, String> panels) {
        String[][] aisles = new String[2 * back + 1][height];
        Set<Character> palette = new LinkedHashSet<>();
        for (int z = -back; z <= back; z++) {
            for (int y = 0; y < height; y++) {
                StringBuilder row = new StringBuilder(2 * radius + 1);
                for (int x = -radius; x <= radius; x++) {
                    if (y == 0 && z == back && Math.abs(x) <= 1) {
                        row.append("IXO".charAt(x + 1));
                    } else if (y == 0 && z == -back && x == 0) {
                        row.append('E');
                    } else {
                        char block = profile.block(Math.abs(x), y, z);
                        if (block != ' ' && block != '#') palette.add(block);
                        row.append(block);
                    }
                }
                aisles[z + back][y] = row.toString();
            }
        }
        return new ProjectWorksLayout(2 * radius + 1, height, 2 * back + 1, aisles, Set.copyOf(palette), panels);
    }

    // Twin hydraulic towers, recessed wheel bearings, anvil and a stepped crown.
    private static char pressBlock(int x, int y, int z) {
        int d = Math.abs(z);
        if (y == 0) {
            if (x + d > 11) return ' ';
            if (d == 5) return x == 2 ? 'C' : x == 5 ? 'A' : 'D';
            return x == 8 || d == 4 ? 'S' : 'D';
        }
        if (y == 1) {
            if (x + d > 10 || d == 5 && x > 2) return ' ';
            if (d == 5) return x == 0 ? 'G' : x == 1 ? 'U' : 'M';
            if (d == 4) return x < 4 ? (x % 2 == 0 ? 'A' : 'B') : 'C';
            if (x == 8) return 'M';
            return x <= 3 ? 'D' : 'S';
        }
        if (y <= 8 && x <= 3 && d <= 3) return '#';
        if (z >= 4 && y >= 4 && y <= 9 && x >= 3) return '#';
        if (y <= 8) {
            if (x < 4) return ' ';
            if (x == 8) {
                if (d > 1) return ' ';
                if (y == 2 || y == 8) return 'C';
                return d == 1 ? 'M' : y == 5 ? 'H' : 'F';
            }
            if (d <= 3) {
                if (y == 2 || y == 8) return x == 4 || x == 7 ? 'M' : 'C';
                if (d == 3 && x >= 5 && x <= 6) return y == 6 || y == 7 ? 'G' : 'D';
                if (d == 2 || x == 4) return y == 4 ? 'C' : 'S';
                return x == 7 ? (d == 0 ? 'P' : 'B') : 'D';
            }
            if (z == -4) return x == 5 || x == 6 ? 'P' : 'M';
            if (z == 4 && y < 4) return y == 2 ? 'D' : x == 5 || x == 6 ? 'L' : 'M';
            return ' ';
        }
        if (y <= 10 && x <= 7 && d <= 3) {
            if (d == 3) {
                if (y == 9) return x <= 2 ? 'A' : 'D';
                if (x == 0) return 'H';
                if (x == 2 || x == 6) return 'L';
                return x == 4 ? 'U' : 'M';
            }
            if (x == 7 || d == 2) return 'C';
            return y == 9 ? 'D' : 'S';
        }
        if (x >= 5 && x <= 6 && d <= 1 && y <= 12) return y == 11 ? 'M' : 'V';
        if (x + y > 14 || d > 2 || y < 11) return ' ';
        if (d == 2) return y == 11 ? 'C' : y == 12 ? (x == 0 ? 'H' : 'F') : 'M';
        return y == 13 ? 'F' : x == 1 ? 'M' : 'D';
    }

    // Three C-shaped gantries leave the operator's side of the assembly belt open.
    private static char laserBlock(int x, int y, int z) {
        int bay = Math.abs(x - (x < 5 ? 0 : 10));
        if (y == 0) {
            if (z >= 5) return x <= 2 ? (x == 2 ? 'C' : 'W') : ' ';
            if (z < -2 && bay > 2) return ' ';
            if (bay > 2 && x < 14 && z != 0 && z != 3) return ' ';
            if (z == 4 || z == -6) return bay == 1 ? 'A' : bay == 0 ? 'U' : 'D';
            return 'D';
        }
        if (y == 1) {
            if (z > 4) return x < 3 && z == 5 ? (x == 0 ? 'G' : 'A') : ' ';
            if (z < -2 && bay > 2) return ' ';
            if (z == 4 || z == -2) return bay == 0 ? 'C' : bay == 1 ? 'W' : bay == 4 ? 'L' : 'M';
            return x == 15 ? 'C' : z == 1 ? 'R' : 'B';
        }
        if (y <= 7 && z >= -1 && z <= 3) {
            if (x < 15) return '#';
            return y == 2 ? 'W' : y == 3 ? (z == 1 ? 'L' : 'A') : ' ';
        }
        if (z == 4 && y == 2) return x == 15 ? 'W' : bay == 0 ? 'M' : 'T';
        if (z <= -2 && y <= 7) {
            if (bay > 2) {
                if (z == -3 && y <= 3) return y == 3 ? 'M' : 'T';
                if (z == -5 && y == 6 && x < 10) return 'P';
                return ' ';
            }
            if (z == -6 && bay == 2) return ' ';
            if (z == -2) return bay == 0 ? 'L' : bay == 1 ? (y == 4 ? 'H' : 'M') : 'W';
            if (z == -6) return bay == 0 ? 'R' : 'C';
            if (bay == 2 && z == -4) return 'M';
            return y == 4 || y == 7 ? 'C' : 'W';
        }
        if (y < 8 || z > 3 || z < -5) return ' ';
        if (bay > 2) {
            // Bridge each pair of laser heads with a twin optical bus.
            if (x >= 10 || (z != -2 && z != 1)) return ' ';
            return y == 8 ? 'A' : y == 9 ? (bay == 3 ? 'W' : 'V') : ' ';
        }
        if (y == 10) {
            if (bay == 2 || z > 1 || z < -4) return ' ';
            return bay == 0 ? 'R' : 'M';
        }
        if (y == 9 && z == 3 && bay == 2) return ' ';
        if (z == 3) return bay == 0 ? (y == 9 ? 'G' : 'V') : bay == 1 ? 'L' : 'M';
        if (bay == 2) {
            if (z == 2 || z == -4) return y == 9 ? 'H' : 'M';
            return y == 8 ? 'A' : 'W';
        }
        if (y == 8 && z >= 0 && bay == 0) return 'C';
        return z == -2 || z == 2 ? 'M' : 'W';
    }

    // Faceted dais with four paired power spires. Keep the centre clear for the accretion disc.
    private static char fieldBlock(int x, int y, int z) {
        int d = Math.abs(z);
        int radial = Math.max(x, d) * 2 + Math.min(x, d);
        int outer = Math.abs(x - 12) + Math.abs(d - 6);
        int inner = Math.abs(x - 8) + Math.abs(d - 9);
        int v = Math.abs(y - 15);
        double r = Math.hypot(x, v);
        if (r <= 10.1 && d <= 8) return '#';
        if (outer <= 2 && y >= 20 && y <= 23) return '#';
        if (inner <= 1 && y >= 9 && y <= 11) return '#';
        if (y == 0) {
            if (outer == 0 || inner == 0) return 'U';
            if (outer <= 3 || inner <= 2) return outer == 3 || inner == 2 ? 'C' : 'D';
            if (radial > 26) return ' ';
            if (d == 12) return 'C';
            if (radial >= 24) return x % 4 == 0 || d % 4 == 0 ? 'M' : 'B';
            return radial == 22 || radial == 21 ? 'A' : 'D';
        }
        if (outer <= 2) {
            if (outer == 2) return y <= 3 ? (y == 2 ? 'A' : 'W') : ' ';
            if (y == 18 || y == 19) return outer == 0 ? (y == 19 ? 'M' : 'L') : ' ';
            if (y > 17) return ' ';
            if (y == 4 || y == 13 || y == 17) return y == 17 && outer == 0 ? 'H' : 'C';
            if (y == 3 || y == 12 || y == 16) return 'M';
            if (x != 12) return y == 8 ? 'M' : 'B';
            if (d == 6) return 'P';
            if (y == 5 || y == 11 || y == 14) return 'T';
            return y < 5 || y == 15 ? 'L' : 'V';
        }
        if (inner <= 1 && y <= 8) {
            if (y >= 7) return inner == 0 ? (y == 8 ? 'L' : 'M') : ' ';
            if (y == 6 || y == 1) return 'C';
            return x == 8 ? 'A' : 'W';
        }
        if (y <= 4 && radial <= 16 - 2 * y) {
            if (y == 4) return radial > 6 ? 'M' : radial >= 3 ? 'G' : 'L';
            if (y == 3) return radial == 10 ? 'U' : 'C';
            return radial >= 15 - 2 * y ? (y == 1 ? 'W' : 'A') : 'B';
        }
        if (y == 1 && (x <= 1 && d <= 11 || d <= 1 && x <= 11))
            return x == 0 || d == 0 ? 'L' : 'W';
        if (y <= 4 && x <= 8 && d <= 2 && x + y <= 12) return d == 2 ? 'W' : 'B';

        // Vertical torus. Raised armour plates alternate with exposed illuminated coils.
        if (r < 10.5 || r > 13.45) return ' ';
        boolean brace = x <= 1 || v <= 1 || Math.abs(x - v) <= 1;
        if (d == 0) return r >= 12.6 ? 'D' : r < 11.6 ? 'M' : 'B';
        if (d == 1) {
            if (brace) return 'C';
            return r < 11.5 ? 'B' : r > 12.6 ? 'W' : 'A';
        }
        if (d == 2 && brace) return r < 11.45 ? 'M' : r >= 12.6 ? 'W' : 'L';
        if (d == 2 && r >= 11.5 && r < 12.6) return 'V';
        if (d == 3 && (x == 0 || v == 0) && r == 12) return 'H';
        return ' ';
    }
}
