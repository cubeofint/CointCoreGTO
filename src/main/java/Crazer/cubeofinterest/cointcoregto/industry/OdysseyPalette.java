package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

/** Factory exteriors only. Never substitute gearboxes, technology blocks, ports or upgrade cores. */
public final class OdysseyPalette {
    // The later workshops share the same shell notation. Their orange lamps and exhausts differ.
    private static final Map<Character, String> WORKSHOP = Map.ofEntries(
            entry('C', "reinforced"), entry('P', "pipe"), entry('D', "casing"), entry('B', "frame"),
            entry('W', "service"), entry('R', "vent"), entry('T', "glass"), entry('M', "conduit_cyan"),
            entry('A', "conduit_amber"), entry('L', "light_cyan"), entry('V', "light_amber"));

    private static final Map<String, Map<Character, String>> SKINS = Map.ofEntries(
            entry("project_press", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'S', "service", 'B', "frame",
                    'M', "conduit_cyan", 'A', "conduit_amber", 'L', "light_amber", 'F', "vent")),
            entry("project_compactor", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'S', "service", 'B', "conduit_cyan",
                    'L', "light_cyan", 'V', "vent", 'A', "conduit_amber", 'T', "glass", 'R', "frame")),
            entry("project_laser", WORKSHOP),
            entry("project_field", WORKSHOP),
            entry("project_loom", WORKSHOP),
            entry("project_forge", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'B', "frame", 'R', "service",
                    'M', "conduit_cyan", 'L', "light_amber", 'F', "vent")),
            entry("project_centrifuge", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'B', "frame", 'W', "service",
                    'R', "vent", 'T', "glass", 'M', "conduit_cyan", 'A', "conduit_amber", 'L', "light_amber")),
            entry("project_collider", WORKSHOP),
            entry("project_heliosphere", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'B', "frame", 'W', "service",
                    'R', "vent", 'T', "glass", 'A', "conduit_cyan", 'L', "light_amber")),
            entry("project_architect", WORKSHOP),
            entry("project_zenith", Map.of(
                    'D', "casing", 'L', "light_cyan", 'B', "reinforced", 'W', "service", 'A', "conduit_cyan",
                    'K', "conduit_amber", 'F', "frame", 'M', "pipe", 'V', "vent", 'T', "light_amber")));

    private OdysseyPalette() {}

    public static Set<String> previewMachines() { return SKINS.keySet(); }

    static String replacement(String machine, char code) {
        // Only share the factory colours. ProjectMaterial keeps the original per-stage editor key.
        var skin = switch (machine) {
            case "project_zenith_zpm", "project_zenith_uv", "project_zenith_uhv", "project_zenith_uev",
                    "project_zenith_uiv", "project_zenith_uxv", "project_zenith_opv", "project_zenith_max" ->
                    "ADFKLMVW".indexOf(code) >= 0 ? SKINS.get("project_zenith") : null;
            default -> SKINS.get(machine);
        };
        String path = skin == null ? null : skin.get(code);
        return path == null ? null : "cointcoregto:odyssey_" + path;
    }
}
