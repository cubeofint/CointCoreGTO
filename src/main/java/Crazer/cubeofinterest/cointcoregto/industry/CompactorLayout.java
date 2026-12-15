package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

import static java.util.Map.entry;

/** Four splayed columns suspend two field generators over the same octagonal throat. */
final class CompactorLayout {
    private CompactorLayout() {}

    static ProjectWorksLayout build() {
        return ProjectWorksLayout.build(12, 19, 9, CompactorLayout::block, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('S', "xtonesreworked:lave_block_1"),
                entry('B', "xtonesreworked:azur_block_1"),
                entry('L', "ad_astra:glowing_iron_pillar"),
                entry('V', "factory_blocks:exhaust"),
                entry('A', "factory_blocks:hazard"),
                entry('T', "gtocore:industrial_frameless_glass"),
                entry('H', "gtocore:integral_framework_luv"),
                entry('U', "gtceu:luv_machine_casing")));
    }

    private static char block(int x, int y, int z) {
        int d = Math.abs(z);
        int r = Math.max(x, d), sum = x + d;
        if (y == 0) {
            if (sum > 17 || d == 9 && x > 3) return ' ';
            if (d == 9) return z > 0 && x == 2 ? 'A' : 'C';
            if (d == 8 || sum == 17 || x == 12) return 'D';
            if (x == 3 && d >= 6) return 'B';
            return r < 5 ? 'C' : 'S';
        }
        // Opposed generator decks. The top has a recessed radiator under its lifting lugs.
        if (y <= 2 || y >= 15) {
            int layer = y <= 2 ? 2 - y : y - 15;
            if (r <= 6 - layer && sum <= 9 - layer) {
                if (layer == 0) {
                    if (r == 6 || sum == 9) return r == 6 && sum <= 7 ? 'L' : 'D';
                    if (r == 5 || sum == 8) return 'B';
                    return r < 2 ? 'G' : 'C';
                }
                if (r == 6 - layer || sum == 9 - layer) return 'S';
                if (layer == 2) return r == 3 ? 'D' : r == 2 ? 'L' : 'V';
                if (layer == 3) return ' ';
                return r == 2 ? 'P' : 'D';
            }
            if (x <= 2 && d == 7 && layer == 0) return x == 2 ? 'A' : 'V';
            if (y == 1 && x <= 2 && d >= 6) return d == 9 ? ' ' : x == 2 ? 'S' : 'R';
        }

        // Separate booms tie the decks to the pressure columns. The corners narrow towards
        // the opening and keep both the front and back clear for the operator.
        int shoulder = Math.min(y - 2, 15 - y);
        if (shoulder >= -1 && shoulder <= 4 && d >= 5 && d <= 7) {
            int edge = Math.max(3, 3 + shoulder);
            if (x >= edge && x <= (shoulder <= 1 ? 9 : 8)) {
                if (x == edge) return d == 6 ? 'L' : 'D';
                if (d == 7) return x == edge + 1 ? 'S' : 'D';
                return d == 6 ? 'B' : 'C';
            }
        }
        // Outboard, faceted capacitors with exposed feed pipes and LuV pole pieces.
        if (x >= 7 && y <= 16) {
            int a = Math.abs(x - 9), b = Math.abs(d - 4);
            int spread = a + b;
            if (spread <= 2 && b <= 1) {
                if (y == 1 || y == 16) return spread == 0 ? 'V' : 'D';
                if (y == 2 || y == 15) return spread == 0 ? 'H' : 'S';
                if (y == 4 || y == 13) return spread == 0 ? 'U' : 'B';
                if (y == 7 || y == 10) return 'D';
                if (b == 0) return a == 0 ? 'P' : a == 1 ? 'S' : 'L';
                return a == 0 ? 'L' : 'T';
            }
            if (d == 6 && a == 0 && y > 2 && y < 15)
                return y == 8 || y == 9 ? 'G' : 'P';
            if (d <= 2) {
                if (y == 1 || y == 16) return x < 11 ? 'V' : ' ';
                if (y == 2 || y == 15) return x < 11 ? 'D' : ' ';
                int dy = Math.min(Math.abs(y - 8), Math.abs(y - 9));
                if (dy + d <= 3 && (x != 12 || dy + d < 3)) {
                    if (x == 12) return dy + d == 0 ? 'L' : 'V';
                    if (x == 11) return 'S';
                    if (x == 10) return 'B';
                    if (x == 7) return dy + d < 2 ? 'G' : 'D';
                    return dy + d == 3 ? 'C' : 'P';
                }
            }
        }
        if (y >= 3 && y < 15 && r <= 6 && sum <= 9) return '#';
        return ' ';
    }
}
