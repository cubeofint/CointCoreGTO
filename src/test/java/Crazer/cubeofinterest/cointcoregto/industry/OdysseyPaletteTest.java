package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OdysseyPaletteTest {
    private static final String ZENITH = "project_zenith";
    private static final String PREFIX = "cointcoregto:odyssey_";

    @Test
    void workshopsKeepTheirFootprintPortsAndLuVTechnology() {
        var press = ProjectWorksLayout.press();
        var compactor = CompactorLayout.build();
        assertEquals(394153588, fingerprint(press));
        assertEquals(926585677, fingerprint(compactor));
        for (var layout : new ProjectWorksLayout[]{press, compactor}) {
            assertEquals("gtocore:integral_framework_luv", layout.panels().get('H'));
            assertEquals("gtceu:luv_machine_casing", layout.panels().get('U'));
        }
        assertEquals(Map.of("reinforced", 196, "pipe", 38, "casing", 343, "service", 243, "frame", 48,
                "conduit_cyan", 168, "conduit_amber", 20, "light_amber", 12, "vent", 25),
                bill("project_press", press));
        assertEquals(Map.of("reinforced", 441, "pipe", 168, "casing", 750, "service", 604,
                "conduit_cyan", 384, "light_cyan", 204, "vent", 141, "conduit_amber", 10, "glass", 104,
                "frame", 18), bill("project_compactor", compactor));
    }

    @Test
    void onlyTheBaseOfZenithOffersOptionalPanelsAndTheReceiverStaysAReceiver() {
        var base = ZenithLayout.build();
        assertEquals(1931201623, fingerprint(base));
        assertEquals(ZenithLayout.legacy().panels(), base.panels());
        assertEquals("gtocore:integral_framework_luv", base.panels().get('H'));
        assertEquals("gtocore:strengthen_the_base_block", base.panels().get('U'));
        assertEquals('R', base.aisles()[48][0].charAt(25));
        assertNull(OdysseyPalette.replacement(ZENITH, 'R'));
        assertEquals(Map.of("casing", 1672, "light_cyan", 1132, "reinforced", 2287, "service", 2029,
                "conduit_cyan", 480, "conduit_amber", 316, "frame", 1557, "pipe", 142, "vent", 72,
                "light_amber", 28), bill(ZENITH, base));
    }

    @Test
    void maxPreviewAndAllEightTerminalStagesKeepOriginalUpgradeMaterials() {
        var base = ZenithLayout.build();
        var original = ZenithLayout.upgraded(base, i -> "core_" + i);
        var full = ZenithLayout.upgraded(base, i -> "core_" + i, true);
        assertEquals(bill(ZENITH, base), bill(ZENITH, full));
        for (int i = 1; i <= 8; i++) {
            var module = ZenithLayout.module(full, i);
            assertEquals('X', module.aisles()[48][0].charAt(24));
            assertTrue(bill(ZENITH, module).isEmpty());
            for (var part : ZenithLayout.MODULES) {
                if (part.stage() != i) continue;
                int z = part.z() + 24, x = part.x() + 24;
                char code = module.aisles()[z][part.y()].charAt(x);
                assertEquals(code, full.aisles()[z][part.y()].charAt(x));
                String originalId = original.panels().get(part.code());
                assertNotNull(originalId);
                assertEquals(originalId, module.panels().get(code));
                assertEquals(originalId, full.panels().get(code));
            }
        }
    }

    @Test
    void otherMachineTiersAreNotRecolouredByReusedLetters() {
        for (String id : new String[]{"project_laser", "project_field", "project_loom", "project_forge",
                "project_centrifuge", "project_collider", "project_heliosphere", "project_architect",
                "project_parallax"}) {
            for (char code = 'A'; code <= 'Z'; code++) assertNull(OdysseyPalette.replacement(id, code), id);
        }
    }

    // Frozen row hashes from the last pre-Odyssey layouts include the ports and reserved air.
    private static int fingerprint(ProjectWorksLayout layout) {
        int hash = 1;
        for (var aisle : layout.aisles()) for (String row : aisle) hash = hash * 31 + row.hashCode();
        return hash;
    }

    private static Map<String, Integer> bill(String machine, ProjectWorksLayout layout) {
        var counts = new HashMap<Character, Integer>();
        for (var aisle : layout.aisles()) for (String row : aisle) {
            for (int i = 0; i < row.length(); i++) counts.merge(row.charAt(i), 1, Integer::sum);
        }
        var result = new HashMap<String, Integer>();
        counts.forEach((code, amount) -> {
            var id = OdysseyPalette.replacement(machine, code);
            if (id == null) return;
            assertTrue(layout.materials().contains(code), machine + " " + code);
            assertTrue(id.startsWith(PREFIX), id);
            result.merge(id.substring(PREFIX.length()), amount, Integer::sum);
        });
        return result;
    }
}
