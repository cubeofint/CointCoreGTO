package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksLayout.build;
import static java.util.Map.entry;

/** The spindle bearings and the six tips of the crucible are in the block pattern.
 * The yarn, moving tools and plasma occupy the reserved air between them. */
final class WeavingLayouts {
    private WeavingLayouts() {}

    static ProjectWorksLayout loom() {
        return build(17, 24, 8, WeavingLayouts::loomBlock, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('W', "xtonesreworked:lave_block_1"),
                entry('B', "xtonesreworked:zech_block_8"),
                entry('A', "xtonesreworked:myst_block_6"),
                entry('M', "xtonesreworked:korp_block_12"),
                entry('L', "ad_astra:glowing_iron_pillar"),
                entry('T', "gtocore:titanium_borosilicate_glass"),
                entry('H', "gtocore:integral_framework_ev")));
    }

    static ProjectWorksLayout forge() {
        return build(14, 27, 14, WeavingLayouts::forgeBlock, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('B', "xtonesreworked:vect_block_2"),
                entry('M', "factory_blocks:wopanel"),
                entry('L', "gtceu:orange_lamp"),
                entry('H', "gtocore:integral_framework_ev"),
                entry('U', "gtocore:strengthen_the_base_block"),
                entry('F', "factory_blocks:exhaust")));
    }

    private static int octagon(int a, int b) {
        return 2 * Math.max(a, b) + Math.min(a, b);
    }

    private static char loomBlock(int x, int y, int z) {
        int d = Math.abs(z);
        int spindle = octagon(Math.abs(x - 12), d);
        if (y < 3) {
            if (spindle <= 10 - y) {
                if (y == 0) return spindle >= 9 ? 'C' : 'D';
                if (y == 1) return spindle >= 8 ? (x == 12 ? 'L' : 'A') : 'B';
                return spindle >= 7 ? 'W' : spindle <= 2 ? 'G' : 'M';
            }
            if (x + d <= 10 - y && x <= 8 && d <= 8 - y) {
                if (y == 0) return d >= 7 || x + d == 10 ? 'C' : 'D';
                if (d == 8 - y) return x == 0 ? 'H' : x == 1 ? 'L' : 'W';
                if (d > 3) return x == 0 ? 'P' : x == 2 ? 'M' : 'W';
            } else if (x > 9 || d > 3) return ' ';
            if (y == 2) return d == 3 ? (x % 3 == 0 ? 'M' : 'B') : z == 2 ? 'R' : 'W';
            return d == 3 ? 'W' : 'D';
        }
        if (y <= 17 && x <= 15 && d <= 3) return '#';

        // Swept outriggers rise behind each bobbin. Keep the front and sides open.
        if (y <= 17) {
            int rib = Math.abs(x - (10 + Math.abs(10 - y) / 2));
            if (z >= -6 && z <= -4 && rib <= 2) {
                if (y == 3 || y == 10 || y == 17) return rib == 2 ? 'W' : 'C';
                if (rib == 2) return z == -5 ? 'W' : ' ';
                if (rib == 0) return z == -5 ? 'P' : z == -4 ? 'L' : 'M';
                return z == -5 ? 'A' : 'B';
            }
            if (z == -5 && x <= 10 && (y == 6 || y == 14)) return x % 4 == 0 ? 'M' : 'D';
            if (z == -5 && x <= 8 && y > 6 && y < 14) return x % 4 == 0 ? 'W' : 'T';
            return ' ';
        }
        if (y == 18 && spindle <= 8) return spindle >= 7 ? 'W' : spindle <= 2 ? 'G' : 'M';
        if (y == 19 && spindle <= 6) return spindle >= 5 ? 'A' : 'C';
        if (y <= 19 && x <= 10 && d <= 3) {
            if (d == 3) return x == 0 ? 'H' : x % 4 == 0 ? 'L' : y == 18 ? 'B' : 'W';
            return y == 18 ? (z == 2 ? 'R' : 'D') : 'M';
        }
        // Three staggered silver vanes above each half of the loom.
        if (d <= 2) {
            int lift = (x + 1) / 4;
            if (y == 19 + lift) return d == 1 ? 'M' : 'W';
            if (y == 18 + lift) return d == 1 ? 'B' : 'A';
        }
        return ' ';
    }

    private static char forgeBlock(int x, int y, int z) {
        int d = Math.abs(z);
        int radius = octagon(x, d);
        int spoke = Math.min(Math.min(x, d), Math.abs(x - d));
        if (y < 4) {
            // Eight buttresses surround a narrow vented throat.
            if (y == 0 && x <= 2 && d >= 10) return x == 2 ? 'C' : 'D';
            if (radius > 22 - y * 2 || radius > 13 && spoke > 1) return ' ';
            if (radius >= 20 - y * 2) return spoke == 0 ? 'M' : 'C';
            if (y == 0) return radius > 9 ? 'U' : 'D';
            if (spoke == 0) return radius > 8 ? 'P' : 'G';
            return radius >= 10 ? (y == 2 ? 'L' : 'F') : 'B';
        }
        // Hollow, flared crucible with radial ceramic ribs and a two-step copper lip.
        if (y <= 10) {
            int lip = 2 * y + 8;
            if (radius > lip) return ' ';
            if (radius <= 8 && y == 5) return radius <= 3 ? 'H' : 'L';
            if (y > 5 && radius < lip - 6) return '#';
            if (radius == lip || radius == lip - 1) {
                if (y == 10 || y == 8) return spoke == 0 ? 'L' : 'M';
                if (spoke == 0) return 'M';
                return spoke == 1 ? 'C' : 'B';
            }
            if (y == 10) return radius >= 25 ? 'R' : spoke == 0 ? 'G' : 'M';
            if (radius == lip - 6) return 'L';
            return spoke == 0 ? 'P' : 'D';
        }
        // Three opposing pairs of claws. Rear and side claws curl inward above the star.
        int inset = Math.max(0, (y - 19) / 2);
        int side = Math.abs(x - (13 - inset)) + Math.abs(z + 1);
        int rear = Math.abs(x - 6) + Math.abs(z + 10 - inset);
        int front = Math.abs(x - 7) + Math.abs(z - 9);
        int tip = side <= 2 ? 26 : rear <= 2 ? 22 : 14;
        int distance = Math.min(side, Math.min(rear, front));
        if (y <= tip && distance <= 2) {
            if (y >= tip - 1) return distance == 0 ? (y == tip ? 'L' : 'H') : ' ';
            if (distance == 2) return y <= 12 ? 'C' : ' ';
            if (y == 13 || y == tip - 2 || y == 18) return distance == 0 ? 'L' : 'M';
            if (distance == 0) return 'P';
            if (side <= 2 ? x == 12 - inset : z == -9 + inset) return 'L';
            return 'B';
        }
        if (y <= 25 && x * x + d * d <= 100) return '#';
        return ' ';
    }
}
