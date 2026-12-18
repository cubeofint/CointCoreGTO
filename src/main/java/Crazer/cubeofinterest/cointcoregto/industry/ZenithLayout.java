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
        return build(ZenithLayout::elevator);
    }

    static ProjectWorksLayout legacy() {
        return build(ZenithLayout::block);
    }

    private static ProjectWorksLayout build(ProjectWorksLayout.Profile profile) {
        int side = 2 * EDGE + 1;
        String[][] aisles = new String[side][HEIGHT];
        for (int z = -EDGE; z <= EDGE; z++) {
            for (int y = 0; y < HEIGHT; y++) {
                StringBuilder row = new StringBuilder(side);
                for (int x = -EDGE; x <= EDGE; x++) {
                    if (y == 0 && z == EDGE && (x == 0 || x == 1)) row.append(x == 0 ? 'X' : 'R');
                    else row.append(profile.block(Math.abs(x), y, Math.abs(z)));
                }
                aisles[z + EDGE][y] = row.toString();
            }
        }
        return new ProjectWorksLayout(side, HEIGHT, side, aisles, PANELS.keySet(), PANELS);
    }

    // Both the MAX preview and the runtime check consume this exact ordered list. No
    // additional GT air predicates: missing or partial towers never disable the base.
    static ProjectWorksLayout upgraded(ProjectWorksLayout base, IntFunction<String> coreId) {
        return upgraded(base, coreId, false);
    }

    // The full terminal page includes both the LuV base and eight modules. They used
    // to share letters. Give module materials their own keys so swapping a base panel
    // cannot also change an upgrade or make the projection disagree with the scanner.
    static ProjectWorksLayout upgraded(ProjectWorksLayout base, IntFunction<String> coreId, boolean splitModules) {
        return upgraded(base, coreId, splitModules, false);
    }

    // Keep distinct GT symbols for identical-looking materials on different tower levels.
    // The human-readable plans, module cores, controller and receiver keep their usual keys.
    static char stageCode(int stage, char code) {
        return Character.isDigit(code) ? code : (char) (stage * 128 + code);
    }

    static ProjectWorksLayout upgraded(ProjectWorksLayout base, IntFunction<String> coreId, boolean splitModules,
                                       boolean perStage) {
        var panels = new HashMap<>(PANELS);
        for (int stage = 1; stage <= STAGES; stage++) panels.put((char) ('0' + stage), coreId.apply(stage));
        String[][] aisles = base.aisles().clone();
        for (int z = 0; z < aisles.length; z++) aisles[z] = aisles[z].clone();
        for (var part : MODULES) {
            var aisle = aisles[part.z + EDGE];
            var row = new StringBuilder(aisle[part.y]);
            int x = part.x + EDGE;
            if (row.charAt(x) != ' ') throw new IllegalStateException("Zenith module collision " + part);
            char code = perStage ? stageCode(part.stage, part.code)
                    : splitModules ? Character.toLowerCase(part.code) : part.code;
            if (code != part.code) panels.putIfAbsent(code, PANELS.get(part.code));
            row.setCharAt(x, code);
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
            char code = full.aisles()[part.z + EDGE][part.y].charAt(part.x + EDGE);
            row.setCharAt(part.x + EDGE, code);
            aisle[part.y] = row.toString();
            panels.put(code, full.panels().get(code));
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

    // Paired ribs flare around the cargo track. The inner chord carries the accelerator
    // collars, the outer chord bends back into each of their bearings.
    private static char elevator(int x, int y, int z) {
        int a = Math.max(x, z), b = Math.min(x, z);
        if (y < 3) return apron(a, b, y);
        if (a <= 6 || y <= 11 && z <= 4 && x <= 15) return '#';
        if (y <= 12 && x >= 16 && z <= 5) return hangar(x, y, z);
        int joint = y < 26 ? 16 : y < 46 ? 37 : 55;
        int radius = joint == 16 ? 12 : joint == 37 ? 10 : 9;
        int rise = Math.abs(y - joint);
        double r = Math.hypot(a, b);
        if (rise <= 1 && Math.abs(r - radius) < 1.2) return '#';
        if (y >= 57) return crown(a, b, y, r);
        int axis = y < 16 ? 16 - y / 4 : y < 37 ? 12 - (y - 16) / 8 : y < 47 ? 10 : 9;
        int span = a - b;
        int seat = Math.abs(a - axis) + Math.abs(b - axis);
        if (rise <= 1 && r >= radius + 1.2 && r <= radius + 2.8) {
            if (rise == 0) return b == 0 ? 'M' : b < 3 || span < 3 ? 'D' : 'L';
            return b < 3 || span < 3 ? 'F' : y < joint ? 'B' : 'W';
        }
        // Eight forked brackets extend from the inner chord to the underside
        // of each lens. The lip sits outside the swept radius of the carriage.
        if (rise >= 2 && rise <= 5 && a == radius + 1 && b >= axis - 7 + rise && b < axis) {
            return b == axis - 7 + rise ? 'W' : rise == 3 ? 'K' : 'D';
        }
        if (rise == 2 && a == radius + 2 && b <= 2) return b == 2 ? 'W' : b == 1 ? 'D' : 'M';
        if (rise <= 2 && seat <= 3) {
            if (rise == 0 && a == axis + 1 && b == axis) return 'H';
            if (rise == 2) return seat == 3 ? ' ' : span == 0 ? 'M' : 'B';
            return seat == 3 ? (rise == 0 ? 'K' : 'W') : 'D';
        }
        if (rise <= 1 && span <= 1 && r >= radius + 1.2 && a <= axis) return 'F';
        if (seat <= 2) {
            if (a == axis && b == axis - 2) return 'L';
            if (span == 0) return a == axis ? ' ' : 'B';
            return seat == 2 ? 'W' : 'F';
        }
        // Swept outer blades flank the open loading galleries.
        int reach = y < 16 ? 24 - (y + 1) / 2 : y < 37 ? 14 + (10 - Math.abs(y - 26)) / 2
                : 12 + (9 - Math.abs(y - 46)) / 2;
        int wing = reach - a;
        int rail = b - axis + 1;
        if (rail >= 0 && rail <= 1 && wing >= 0 && wing <= 2) {
            if (rise <= 2) return rise == 0 ? 'M' : 'B';
            if (wing == 0) return rail == 1 ? 'W' : 'A';
            if (wing == 1 && rail == 0) return 'L';
            return wing == 2 ? 'B' : ' ';
        }
        // Heat exchangers brace the widest point of each bow.
        if (y >= 4 && y <= 7 || y >= 25 && y <= 27 || y >= 45 && y <= 47) {
            if (b == axis && a > axis && wing >= 3) return y == 5 || y == 26 || y == 46 ? 'V' : 'D';
        }
        return ' ';
    }

    // Open galleries beneath a machined octagonal lift table. Twin light strips
    // lead out to the controller, leaving the receiver recess clear.
    private static char apron(int a, int b, int y) {
        int radius = (int) Math.round(Math.hypot(a, b));
        if (a <= 8 && a + b <= 13) {
            if (y == 0) return a == b || b <= 1 ? 'F' : ' ';
            if (y == 1) return a == b || b == 0 || a == 8 ? 'B' : ' ';
            if (a == 8 || a + b == 13) return b <= 1 ? 'F' : 'Y';
            if (a == 6 || a == 2) return b <= 1 ? 'L' : 'A';
            return a == b ? 'W' : 'D';
        }
        if (b <= 3) {
            if (y == 0) return a == EDGE ? 'U' : b == 3 ? 'F' : 'B';
            if (y == 1 && a <= 22) return b == 3 ? 'W' : b <= 1 ? 'D' : ' ';
            if (y == 2 && a <= 20) return b == 3 ? ' ' : b == 2 ? 'L' : 'F';
            return b == 3 && a == 23 ? (y == 2 ? 'T' : 'W') : ' ';
        }
        if (a - b <= 2 && a <= 20 && y == 0) return a == b ? 'K' : 'D';
        int pad = Math.abs(a - 16) + Math.abs(b - 16);
        if (pad <= 3) return pad == 3 ? (y == 1 ? 'A' : 'F') : 'U';
        if (b >= 14 && b <= 16 && a >= 18 && a <= 23) {
            if (y == 1) return a == 23 ? 'L' : 'B';
            return b == 15 ? 'D' : 'W';
        }
        if (y == 0 && (radius == 22 || radius == 21)) return radius == 22 ? 'B' : 'F';
        if (y == 1 && radius == 21 && b < 12) return b == 4 || b == 11 ? 'L' : 'D';
        return ' ';
    }

    // A flared injection nozzle and a second, thinner illumination ring.
    private static char crown(int a, int b, int y, double r) {
        int span = a - b;
        int seat = Math.abs(a - 9) + Math.abs(b - 9);
        if (y == 60 && r >= 11 && r <= 12.6) return b <= 1 ? 'M' : span <= 2 ? 'F' : 'L';
        if (y == 61 && r >= 11 && r <= 12.6) return b <= 2 ? 'W' : 'B';
        if (seat == 0) return y == 63 ? 'T' : y <= 60 ? 'D' : 'L';
        if (y <= 61 && seat <= 2) return y == 61 ? 'W' : 'B';
        int shift = a - 11 - Math.min(2, (y - 57) / 2);
        if (b == 9 && shift >= 0 && shift <= 2) {
            if (shift == 2) return y == 63 ? 'T' : 'W';
            return y == 63 ? ' ' : shift == 1 ? 'A' : 'D';
        }
        return ' ';
    }

    // Original pattern. Its exact fingerprint is pinned by ZenithLayoutTest.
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
