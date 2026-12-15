package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksLayout.build;
import static java.util.Map.entry;

final class HorizonLayouts {
    private HorizonLayouts() {}

    static ProjectWorksLayout heliosphere() {
        return build(18, 31, 17, HorizonLayouts::collector, Map.ofEntries(
                entry('D', "ad_astra:steel_plating"),
                entry('B', "xtonesreworked:vect_block_2"),
                entry('W', "xtonesreworked:lave_block_1"),
                entry('A', "factory_blocks:wopanel"),
                entry('H', "gtocore:steam_assembly_block"),
                entry('T', "gtocore:titanium_borosilicate_glass"),
                entry('U', "gtocore:strengthen_the_base_block"),
                entry('L', "gtceu:orange_lamp")));
    }

    static ProjectWorksLayout architect() {
        return build(19, 35, 17, HorizonLayouts::cathedral, Map.ofEntries(
                entry('D', "ad_astra:steel_panel"),
                entry('B', "xtonesreworked:zech_block_8"),
                entry('W', "xtonesreworked:lave_block_7"),
                entry('A', "xtonesreworked:myst_block_6"),
                entry('M', "xtonesreworked:azur_block_1"),
                entry('H', "gtocore:integral_framework_ev"),
                entry('T', "gtocore:industrial_frameless_glass"),
                entry('L', "ad_astra:glowing_iron_pillar"),
                entry('V', "ad_astra:glowing_steel_pillar")));
    }

    // Six curving mirrors rise from a lobed foundation. Cut the south pair low so the
    // rotating sails can be seen over the controller, even from the ground.
    private static char collector(int x, int y, int z) {
        int d = Math.abs(z);
        double radius = Math.hypot(x, d);
        double diagonal = Math.abs(.8 * x - .6 * d);
        double rib = Math.min(d, diagonal);
        if (y == 0) {
            if (radius > 15.5 && (x > 2 || d < 14)) return ' ';
            if (radius > 13 && rib > 4 && x > 2) return ' ';
            if (radius > 14 || x <= 2 && d > 12) return x == 2 ? 'C' : 'D';
            if (radius > 12) return rib < 1 ? 'L' : 'W';
            if (radius < 6 || rib < 4) return 'U';
            return radius < 7 || radius > 11 ? 'A' : 'B';
        }
        if (y <= 5 && radius < 8 - y) {
            if (y == 5) return radius < 1.5 ? 'L' : 'H';
            if (radius >= 6.8 - y) return y == 1 || y == 4 ? 'W' : y == 2 ? 'A' : 'C';
            return radius < 1.5 ? 'P' : y == 4 ? 'G' : 'D';
        }
        if (radius * radius + (y - 16) * (y - 16) <= 11 * 11) return '#';
        if (y == 1 && x <= 2 && d >= 13) return d == 17 ? 'C' : x == 0 ? 'L' : 'W';
        if (y == 1 && radius < 10 && rib < 1.5) return 'R';

        int tip = d <= diagonal ? 30 : z < 0 ? 26 : 11;
        if (y > tip || rib > Math.min(4, 1 + (tip - y) * .5)) return ' ';
        int shell = (int) radius - Math.min(16, Math.min(8 + y, 37 - y));
        if (shell < 0 || shell > 2) return ' ';
        if (y == tip) return rib < .65 ? 'L' : 'H';
        if (shell == 2) {
            if (rib > 1.5 && y != 5 && y != 13 && y != 21) return ' ';
            return rib < .65 ? y % 6 == 0 ? 'G' : 'P' : y % 4 == 1 ? 'H' : 'A';
        }
        if (y == 5 || y == 13 || y == 21) return rib < .65 ? 'L' : shell == 1 ? 'C' : 'H';
        if (rib < .65) return shell == 0 ? 'L' : 'A';
        if (rib > 3) return shell == 0 ? 'A' : 'B';
        if (rib > 2 && y > 6 && y % 8 != 6) return 'T';
        return 'W';
    }

    // A stepped cathedral with four diagonal emitters. Two detached-looking side
    // needles tie into the same foundation, with a split arch at the back.
    private static char cathedral(int x, int y, int z) {
        int d = Math.abs(z);
        int tower = Math.abs(x - 14) + Math.abs(d - 11);
        int needle = Math.abs(x - 17) + d;
        int edge = Math.max(x, d);
        if (y == 0) {
            if (tower <= 5 || needle <= 4) return tower == 5 || needle == 4 ? 'W' : 'D';
            if (edge > 17 || x + d > 26) return ' ';
            if (edge >= 15) return edge == 16 ? (x % 5 == 0 || d % 5 == 0 ? 'V' : 'A') : 'B';
            if (edge < 8) return 'D';
            if (x <= 1 || d <= 1) return x == 0 || d == 0 ? 'L' : 'M';
            if (Math.abs(x - d) <= 2) return x == d ? 'V' : 'C';
            return ' ';
        }
        if (y <= 5 && edge <= 8 - y && x + d <= 13 - 2 * y) {
            if (y == 5) return edge == 0 ? 'L' : x == 0 || d == 0 ? 'H' : 'A';
            if (edge == 8 - y || x + d == 13 - 2 * y) return y == 1 || y == 4 ? 'W' : 'B';
            return x == d ? 'V' : y == 4 ? 'G' : 'D';
        }
        if (edge <= 11 && y >= 6 && y <= 27) return '#';
        if (needle <= 2 && y <= 26) {
            if (needle == 2 && y > 8 || needle == 1 && y > 21) return ' ';
            if (y == 8 || y == 21) return 'H';
            if (needle == 0) return y > 21 ? 'L' : 'P';
            return d == 0 ? 'W' : y % 5 == 0 ? 'A' : 'B';
        }
        if (z <= -12 && z >= -14 && x <= 13) {
            int band = y - 25 - x / 2;
            if (band >= 0 && band <= 2) {
                if (z == -13) return band == 1 ? 'P' : 'C';
                return band == 1 ? (x % 4 == 0 ? 'L' : 'A') : 'W';
            }
            if (x <= 1 && z == -13 && y >= 21 && y < 25) return x == 0 ? 'L' : 'M';
        }
        int top = z < 0 ? 34 : 20;
        if (tower > 4 || y > top) return ' ';
        if (tower == 4) return y <= 4 ? (y == 3 ? 'M' : 'B') : ' ';
        if (y >= top - 2) return tower == 0 ? (y == top ? 'L' : 'V') : ' ';
        if (y == 16 && d == 11 && x <= 14) return x == 12 ? 'L' : 'G';
        if (y == 5 || y == 15 || y == top - 3) return tower == 3 ? 'W' : 'H';
        if (tower == 3) {
            if (x != 14 && d != 11) return ' ';
            return y % 5 == 0 ? 'A' : 'W';
        }
        if (tower <= 1) return tower == 0 ? 'P' : y % 5 == 0 ? 'G' : 'B';
        if (x == 14 || d == 11) return y % 5 == 0 ? 'C' : 'V';
        return y % 5 == 0 ? 'R' : y % 5 == 1 ? 'A' : 'T';
    }
}
