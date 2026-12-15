package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static java.util.Map.entry;

/** Zenith launch pad. The controller and ME receiver sit together on the south apron. */
final class ZenithLayout {
    static final int EDGE = 24;
    private static final int HEIGHT = 64;
    static final int TOWER = 20;
    static final int STAGE_HEIGHT = 7;
    static final int FIRST_CORE = 4;
    static final int STAGES = 8;
    private static final Map<Character, String> PANELS = Map.ofEntries(
            entry('D', "ad_astra:steel_plating"),
            entry('L', "ad_astra:glowing_iron_pillar"),
            entry('B', "xtonesreworked:vect_block_2"),
            entry('W', "xtonesreworked:lave_block_1"),
            entry('A', "xtonesreworked:azur_block_1"),
            entry('K', "xtonesreworked:korp_block_12"),
            entry('F', "factory_blocks:sturdy"),
            entry('Y', "factory_blocks:hazard"),
            entry('M', "factory_blocks:wopanel"),
            entry('V', "factory_blocks:exhaust"),
            entry('H', "gtocore:integral_framework_luv"),
            entry('U', "gtocore:strengthen_the_base_block"),
            entry('T', "gtceu:orange_lamp"));

    record Part(int stage, int x, int y, int z, char code) {}
    static final List<Part> MODULES = modules();

    private ZenithLayout() {}

    static ProjectWorksLayout build() {
        int side = 2 * EDGE + 1;
        String[][] aisles = new String[side][HEIGHT];
        for (int z = -EDGE; z <= EDGE; z++) {
            for (int y = 0; y < HEIGHT; y++) {
                StringBuilder row = new StringBuilder(side);
                for (int x = -EDGE; x <= EDGE; x++) {
                    if (y == 0 && z == EDGE && (x == 0 || x == 1)) row.append(x == 0 ? 'X' : 'R');
                    else row.append(block(Math.abs(x), y, Math.abs(z)));
                }
                aisles[z + EDGE][y] = row.toString();
            }
        }
        return new ProjectWorksLayout(side, HEIGHT, side, aisles, PANELS.keySet(), PANELS);
    }

    // Both the MAX preview and the runtime check consume this exact ordered list. No
    // additional GT air predicates: missing or partial towers never disable the base.
    static ProjectWorksLayout upgraded(ProjectWorksLayout base, IntFunction<String> coreId) {
        var panels = new HashMap<>(PANELS);
        for (int stage = 1; stage <= STAGES; stage++) panels.put((char) ('0' + stage), coreId.apply(stage));
        String[][] aisles = base.aisles().clone();
        for (int z = 0; z < aisles.length; z++) aisles[z] = aisles[z].clone();
        for (var part : MODULES) {
            var aisle = aisles[part.z + EDGE];
            var row = new StringBuilder(aisle[part.y]);
            int x = part.x + EDGE;
            if (row.charAt(x) != ' ') throw new IllegalStateException("Zenith module collision " + part);
            row.setCharAt(x, part.code);
            aisle[part.y] = row.toString();
        }
        var frozen = Map.copyOf(panels);
        return new ProjectWorksLayout(base.width(), base.height(), base.depth(), aisles, frozen.keySet(), frozen);
    }

    // The Advanced Terminal addresses each stage independently. Anchor it to the same X
    // as the main pattern. Everything outside the four new sections must remain unconstrained.
    static ProjectWorksLayout module(ProjectWorksLayout full, int stage) {
        if (stage < 1 || stage > STAGES) throw new IllegalArgumentException("Invalid Zenith module " + stage);
        int height = stage * STAGE_HEIGHT + 1;
        var aisles = new String[full.depth()][height];
        String empty = " ".repeat(full.width());
        for (String[] aisle : aisles) Arrays.fill(aisle, empty);
        aisles[2 * EDGE][0] = " ".repeat(EDGE) + 'X' + " ".repeat(EDGE);
        var panels = new HashMap<Character, String>();
        for (var part : MODULES) {
            if (part.stage != stage) continue;
            var aisle = aisles[part.z + EDGE];
            var row = new StringBuilder(aisle[part.y]);
            row.setCharAt(part.x + EDGE, part.code);
            aisle[part.y] = row.toString();
            panels.put(part.code, full.panels().get(part.code));
        }
        var frozen = Map.copyOf(panels);
        return new ProjectWorksLayout(full.width(), height, full.depth(), aisles, frozen.keySet(), frozen);
    }

    private static List<Part> modules() {
        var parts = new ArrayList<Part>();
        // Front left, front right, back right, back left in the controller's local frame.
        for (int stage = 1; stage <= STAGES; stage++) {
            for (int corner = 0; corner < 4; corner++) {
                int sx = corner == 0 || corner == 3 ? -1 : 1, sz = corner < 2 ? 1 : -1;
                for (int h = 0; h < STAGE_HEIGHT; h++) {
                    int y = 1 + (stage - 1) * STAGE_HEIGHT + h;
                    for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                        char code = module(stage, h, Math.abs(dx), Math.abs(dz));
                        if (code != ' ') parts.add(new Part(stage, sx * (TOWER + dx), y, sz * (TOWER + dz), code));
                    }
                }
            }
        }
        return List.copyOf(parts);
    }

    // Four glowing corner rails frame a core visible from all four sides. The bottom
    // flange overhangs the diagonal footing, the top interlocks with the next stage.
    private static char module(int stage, int h, int dx, int dz) {
        int a = Math.max(dx, dz), b = Math.min(dx, dz);
        int distance = Math.abs(h + 1 - FIRST_CORE);
        if (a == 0) return switch (distance) {
            case 0 -> (char) ('0' + stage);
            case 1 -> 'L';
            case 2 -> 'M';
            default -> 'F';
        };
        if (a == 1 && b == 1) return switch (distance) {
            case 0 -> 'L';
            case 1 -> 'A';
            case 2 -> 'W';
            default -> 'K';
        };
        if (b == 0 && distance == 3) {
            if (a == 1) return h == 0 ? 'D' : 'M';
            if (h == 0 && stage == 1) return 'W';
            return h == STAGE_HEIGHT - 1 && stage == STAGES ? 'L' : ' ';
        }
        if (distance == 2 && b == 0 && a == 1) return 'V';
        if (a == 2 && b == 1 && h == 1 && (dx == 2) == (stage % 2 == 0)) return 'W';
        return ' ';
    }

    private static char block(int x, int y, int z) {
        int a = Math.max(x, z), b = Math.min(x, z);
        if (y < 3) return deck(a, b, y);
        if (a <= 6) return '#'; // Platform, cargo and guide cables
        if (y <= 11 && z <= 4 && x <= 15) return '#'; // Side loaders
        if (y <= 12 && x >= 16 && z <= 5) return hangar(x, y, z);

        // Three accelerator collars are supported at the diagonal pylon joints.
        int joint = y < 26 ? 16 : y < 46 ? 37 : 55;
        int offset = Math.abs(y - joint);
        int axis = y < 7 ? 15 : y < 11 ? 14 : y < 15 ? 13 : y < 22 ? 12
                : y < 29 ? 11 : y < 36 ? 10 : 9;
        if (offset <= 1) {
            int radius = joint == 16 ? 12 : joint == 37 ? 10 : 9;
            double gap = Math.hypot(a, b) - radius;
            // Allow ~0.71 for a block corner plus the thickness of a moving light segment.
            if (gap >= -1.1 && gap < 1.2) return '#';
            if (gap >= 1.2 && (gap <= 2.8 || a - b <= 2 && a <= axis)) {
                if (offset == 0) {
                    if (b == 0) return joint == 37 ? 'L' : 'T';
                    if (b <= 2) return joint == 37 ? 'A' : 'M';
                    return a - b <= 2 ? 'A' : joint == 55 ? 'L' : 'K';
                }
                if (b <= 2 || a - b <= 2) return 'W';
                return gap < 2 ? 'D' : 'F';
            }
        }
        char column = pylon(a, b, y, axis, offset);
        return column == ' ' ? brace(a, b, y) : column;
    }

    // Concentric service track, radial walkways, diagonal anchor pads and raised cargo deck.
    private static char deck(int a, int b, int y) {
        double r = Math.hypot(a, b);
        int pad = Math.abs(a - 15) + Math.abs(b - 15);
        if (pad <= 5) {
            if (pad == 5) return y == 1 ? 'A' : 'D';
            if (y == 2 && pad == 4) return a == b ? 'T' : 'M';
            return 'U';
        }
        if (a <= 8 && a + b <= 13) {
            if (y == 0) return 'B';
            if (y == 1) return a == b || b == 0 ? 'F' : a == 8 ? 'K' : ' ';
            if (a == 8 || a + b == 13) return b <= 1 ? 'M' : 'Y';
            if (a == 6 || a == 2) return b == 0 ? 'L' : 'A';
            return a == b ? 'K' : 'D';
        }
        if (y == 0 && a <= 19 && a - b <= 2) return a == b ? 'K' : 'D';
        if (a >= 23 && b >= 2 && b <= 3) {
            if (y == 2) return a == 23 ? 'W' : b == 2 ? 'T' : ' ';
            if (y == 1) return b == 2 ? 'A' : 'W';
        }
        if (b <= 3 && a <= EDGE - 2 * y) {
            if (y == 0) return b == 3 ? 'W' : a == EDGE ? 'U' : 'D';
            if (b == 3) return y == 2 ? ' ' : a % 4 == 0 ? 'T' : 'W';
            if (y == 1) return 'B';
            return b == 2 ? 'K' : b == 0 && a % 3 == 0 ? 'M' : 'F';
        }
        if (y == 0 && r > 20.5 && r <= 22) return r > 21.3 ? 'B' : 'A';
        if (y == 0 && r < 11) return r < 9.5 ? 'D' : 'F';
        return ' ';
    }

    // The recessed faces at x = ±16 carry the retracting manipulators.
    private static char hangar(int x, int y, int z) {
        if (x == 16) {
            if (y == 12) return z <= 2 ? 'M' : 'W';
            if (z == 5) return y == 3 || y == 11 ? 'M' : 'W';
            if (y == 3 || y == 11) return z == 4 ? 'T' : 'Y';
            if (z == 4) return 'L';
            return y == 6 || y == 8 ? 'K' : 'B';
        }
        if (x == 17 && (z == 5 || y == 11 || y == 3)) return 'D';
        if (x > 21 - y / 3 || z > 2 || y > 10) return ' ';
        if (z == 2) return y == 4 || y == 9 ? 'A' : 'W';
        return x == 21 - y / 3 ? (z == 1 ? 'V' : 'L') : 'F';
    }

    // Paired flying buttresses at the foot, armoured rails along the taper and
    // split signal fins on the crown. Each feature steps into the pylon at its root.
    private static char brace(int a, int b, int y) {
        if (y <= 15) {
            int reach = 22 - y / 2 - a;
            int side = Math.abs(b - Math.max(12, 16 - y / 2));
            if (reach < 0 || reach > 2 || side > 1) return ' ';
            if (y == 5 || y == 13) return reach == 0 && side == 0 ? 'T' : 'M';
            return reach == 0 ? (side == 0 ? 'A' : 'W') : side == 0 ? 'F' : 'D';
        }
        if (y >= 19 && y <= 34) {
            int shift = a - (16 - (y - 19) / 4);
            int side = b - (12 - (y - 19) / 6);
            if (shift < -2 || shift > 0 || side < 0 || side > 1) return ' ';
            if (y == 19 || y == 34) return 'M';
            return shift == 0 ? (side == 0 ? 'K' : 'W') : side == 0 ? 'D' : 'A';
        }
        if (y >= 38 && y <= 58 && b == 9) {
            int length = Math.min(7, 3 + (y - 38) / 3);
            int ridge = 9 + length - a;
            if (ridge < 0 || ridge > (y >= 55 ? 1 : 2)) return ' ';
            if (y == 58) return 'T';
            if (y == 40 || y == 54 || y == 57) return 'M';
            return ridge == 0 ? 'W' : ridge == 1 ? 'A' : 'K';
        }
        return ' ';
    }

    // Four folded pylons, with a bright inner guide rail and a forked tip above the top collar.
    private static char pylon(int a, int b, int y, int axis, int offset) {
        int u = a - axis, v = b - axis;
        int distance = Math.abs(u) + Math.abs(v);
        if (y >= 57) {
            if (distance == 0) return y == 63 ? 'T' : y <= 59 ? 'W' : 'L';
            if (y <= 60 && u == 1 && v == 0) return y == 60 ? 'M' : 'A';
            if (y <= 61 && u == 2 && v == 0) return y == 61 ? 'T' : 'W';
            return ' ';
        }
        if (offset <= 1 && distance <= 3) {
            if (distance == 3) return offset == 0 ? 'M' : 'W';
            if (offset == 0 && distance == 1) return 'H';
            return offset == 0 ? 'A' : 'D';
        }
        if (y <= 12 && distance <= (y <= 6 ? 4 : 3)) {
            if (y == 6 || y == 12) return distance <= 2 ? 'D' : 'M';
            if (distance <= 1) return 'U';
            if (u == 0 || v == 0) return y == 4 ? 'V' : 'L';
            return u + v == 0 ? 'A' : 'W';
        }
        if (distance > 2) return ' ';
        if (distance == 0) return 'F';
        if (offset == 2) return 'B';
        if (u == 0 && v == -2) return 'L';
        if (u == 2 && v == 0) return 'K';
        if (u == 1 && v == -1) return 'A';
        return distance == 2 ? 'W' : 'D';
    }
}
