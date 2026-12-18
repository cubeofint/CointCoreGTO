package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.Map;

/** LuV exterior blocks only. Symbols are local to a machine, including the receiver R on Zenith. */
final class OdysseyPalette {
    private static final Map<String, Map<Character, String>> SKINS = Map.of(
            "project_press", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'S', "service", 'B', "frame",
                    'M', "conduit_cyan", 'A', "conduit_amber", 'L', "light_amber", 'F', "vent"),
            "project_compactor", Map.of(
                    'C', "reinforced", 'P', "pipe", 'D', "casing", 'S', "service", 'B', "conduit_cyan",
                    'L', "light_cyan", 'V', "vent", 'A', "conduit_amber", 'T', "glass", 'R', "frame"),
            "project_zenith", Map.of(
                    'D', "casing", 'L', "light_cyan", 'B', "reinforced", 'W', "service", 'A', "conduit_cyan",
                    'K', "conduit_amber", 'F', "frame", 'M', "pipe", 'V', "vent", 'T', "light_amber"));

    private OdysseyPalette() {}

    static String replacement(String machine, char code) {
        var skin = SKINS.get(machine);
        String path = skin == null ? null : skin.get(code);
        return path == null ? null : "cointcoregto:odyssey_" + path;
    }
}
