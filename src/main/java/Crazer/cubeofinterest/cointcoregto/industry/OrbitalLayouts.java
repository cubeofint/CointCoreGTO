package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksLayout.build;
import static java.util.Map.entry;

/** Separate the moving volumes from the supports, leaving the operator's side open. */
final class OrbitalLayouts {
    private OrbitalLayouts() {}

    static ProjectWorksLayout centrifuge() {
        return build(14, 27, 14, OrbitalLayouts::spindle, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('W', "xtonesreworked:lave_block_1"),
                entry('A', "xtonesreworked:vena_block_5"),
                entry('B', "xtonesreworked:vect_block_2"),
                entry('M', "xtonesreworked:korp_block_12"),
                entry('L', "gtceu:orange_lamp"),
                entry('T', "gtocore:titanium_borosilicate_glass"),
                entry('H', "gtocore:integral_framework_ev"),
                entry('U', "gtocore:strengthen_the_base_block")));
    }

    static ProjectWorksLayout collider() {
        return build(19, 21, 8, OrbitalLayouts::accelerator, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('W', "xtonesreworked:lave_block_7"),
                entry('A', "xtonesreworked:myst_block_6"),
                entry('B', "xtonesreworked:vect_block_2"),
                entry('M', "xtonesreworked:zech_block_8"),
                entry('L', "ad_astra:glowing_steel_pillar"),
                entry('T', "gtocore:industrial_frameless_glass"),
                entry('H', "gtocore:stainless_evaporation_casing"),
                entry('U', "gtocore:high_strength_concrete"),
                entry('V', "xtonesreworked:glaxx_block_8")));
    }

    // Two radial end bearings with eight spokes and a tapered central drive.
    private static char spindle(int x, int y, int z) {
        int d = Math.abs(z);
        double r = Math.hypot(x, d);
        int end = Math.min(y, 26 - y);
        boolean spoke = x <= 1 || d <= 1 || Math.abs(x - d) <= 1;
        if (y == 0) {
            if (r > 13.4 && Math.min(x, d) > 2) return ' ';
            if (d >= 13 || x >= 13) return d == 14 ? 'C' : 'U';
            if (r > 11.6) return spoke ? 'C' : 'B';
            if (r > 7 && !spoke) return ' ';
            return x == 0 || d == 0 ? 'A' : 'D';
        }
        if (end < 5) {
            if (r < 3.6 + Math.min(end, 2)) {
                if (end == 4) return r < 2.5 ? 'G' : r < 4.5 ? 'M' : 'C';
                if (end == 3) return r > 4 ? 'A' : 'D';
                if (end == 0) return r < 2 ? 'R' : 'W';
                if (r > 3.5) return spoke ? 'W' : 'B';
                return 'D';
            }
            if (end == 0) return ' ';
            if (end == 1 && y == 1 && d >= 12 && x <= 2)
                return x == 0 ? 'H' : x == 1 ? 'A' : 'W';
            if (r >= 10.6 && r < 12.5 + (end == 2 ? 1 : 0)) {
                if (end == 1) return spoke ? 'C' : 'B';
                if (end == 2) return spoke ? (r > 12 ? 'L' : 'W') : 'A';
                if (end == 3) return spoke ? 'W' : 'M';
                return spoke ? 'C' : 'D';
            }
            if (r < 10.6 && spoke) {
                if (end == 2) return x == 0 || d == 0 ? 'P' : 'B';
                if (end == 3) return x == d || x == 0 || d == 0 ? 'A' : 'D';
                if (end == 4 && r < 8) return 'R';
            }
            return ' ';
        }
        if (r <= 10.6) return '#';

        // Twin stators with stepped vanes, inspection windows and rear feed manifold.
        if (x >= 11 && d <= 3) {
            if (x == 14 && (end < 7 || d > 1)) return ' ';
            if (d == 3 && end > 7) return ' ';
            if (end == 5 || end == 7) return x == 12 ? 'H' : 'C';
            if (end == 6) return x == 12 ? 'L' : 'A';
            if (x == 14) return d == 0 ? 'R' : 'W';
            if (d == 2) return x == 12 ? (y == 13 ? 'H' : 'M') : 'W';
            if (x == 11) return end == 9 || end == 12 ? 'L' : 'A';
            return d == 0 ? 'P' : 'B';
        }
        if (z <= -11 && z >= -12 && x <= 2) {
            if (end == 5 || y == 13) return 'C';
            if (x == 2) return 'A';
            return z == -12 ? 'P' : 'T';
        }
        return ' ';
    }

    // The central detector faces south. Each outer magnetic lens is perpendicular to it.
    private static char accelerator(int x, int y, int z) {
        int d = Math.abs(z);
        int v = Math.abs(y - 10);
        int lens = Math.min(Math.abs(x - 9), Math.abs(x - 14));
        if (y == 0) {
            if (x <= 2) return d == 8 ? 'C' : d >= 6 ? 'U' : 'D';
            if (d == 2 || d == 3) return d == 2 ? 'B' : 'D';
            if (d > 6 || (x < 17 && lens > 1)) return ' ';
            return d >= 5 ? 'U' : 'D';
        }
        if (y <= 2 && (lens <= 1 || x >= 17) && d <= 6)
            return d == 6 ? (y == 1 ? 'M' : 'C') : d == 5 ? 'A' : 'B';
        if (y <= 2 && x <= 3 && d <= 6)
            return d == 6 ? (x == 0 ? 'L' : 'W') : y == 1 ? 'B' : 'C';
        if (y >= 18 && x <= 2 && d <= 3 && x + d + y <= 22)
            return y == 20 ? 'R' : x == 0 ? 'L' : 'H';

        double axis = Math.hypot(v, d);
        if (x <= 16 && axis <= 3.65) return '#';
        if (x < 8) {
            double r = Math.hypot(x, v);
            if (r <= 5 && d <= 5) return '#';
            if (r < 5.3 || r > 7.7 || d > 5) return ' ';
            boolean clamp = x <= 1 || v <= 1 || Math.abs(x - v) <= 1;
            if (d == 5) return clamp ? (r < 6.7 ? 'L' : 'H') : ' ';
            if (d == 4) return r < 6.3 ? 'M' : clamp ? 'W' : 'A';
            if (d == 3) return 'C';
            if (v <= 3) return ' ';
            if (d == 0) return r > 6.6 ? 'P' : 'L';
            return clamp ? 'B' : 'T';
        }
        if (x >= 17) {
            if (axis > 6.65 - (x - 17)) return ' ';
            if (x == 17 && axis < 3.6) return axis < 1.6 ? 'G' : 'M';
            if (x == 19) return axis < 3 ? 'R' : 'C';
            return d <= 1 || v <= 1 ? 'H' : x == 17 ? 'C' : 'A';
        }
        // Longitudinal cooling pipes link the two coils and both end caps.
        if (v == 4 && d == 4) return 'P';
        if (lens > 1 || axis > 6.5 + (lens == 0 ? 1 : 0)) return ' ';
        if (lens == 0) return axis < 4.8 ? 'L' : axis < 6.4 ? 'V' : 'W';
        if (v <= 1 || d <= 1) return axis < 5 ? 'M' : 'H';
        return axis < 4.8 ? 'A' : 'B';
    }
}
