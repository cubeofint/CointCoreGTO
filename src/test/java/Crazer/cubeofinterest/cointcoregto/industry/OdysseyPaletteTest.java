package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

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
    void zenithBaseKeepsItsReceiverAndLuVTechnology() {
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
    void maxPreviewAndTerminalUseWhiteSectionsWithoutChangingCoresOrClassicMaterials() {
        var base = ZenithLayout.build();
        var original = ZenithLayout.upgraded(base, i -> "core_" + i);
        var full = ZenithLayout.upgraded(base, i -> "core_" + i, true, true);
        assertEquals(bill(ZENITH, base), bill(ZENITH, full));
        String[] tiers = {"zpm", "uv", "uhv", "uev", "uiv", "uxv", "opv", "max"};
        for (int i = 1; i <= 8; i++) {
            String id = ZENITH + "_" + tiers[i - 1];
            var module = ZenithLayout.module(full, i);
            assertEquals('X', module.aisles()[48][0].charAt(24));
            var panels = new HashMap<String, Integer>();
            int cores = 0;
            for (var part : ZenithLayout.MODULES) {
                if (part.stage() != i) continue;
                int z = part.z() + 24, x = part.x() + 24;
                char code = module.aisles()[z][part.y()].charAt(x);
                assertEquals(code, full.aisles()[z][part.y()].charAt(x));
                assertEquals(ZenithLayout.stageCode(i, part.code()), code);
                if (Character.isDigit(code)) {
                    assertEquals('0' + i, (int) code);
                    assertNull(OdysseyPalette.replacement(id, code));
                    cores++;
                } else {
                    assertEquals(i, code / 128);
                    var skin = OdysseyPalette.replacement(id, (char) (code % 128));
                    assertNotNull(skin);
                    assertEquals(OdysseyPalette.replacement(ZENITH, part.code()), skin);
                    panels.merge(skin.substring(PREFIX.length()), 1, Integer::sum);
                }
                String originalId = original.panels().get(part.code());
                assertNotNull(originalId);
                assertEquals(originalId, module.panels().get(code));
                assertEquals(originalId, full.panels().get(code));
            }
            assertEquals(4, cores);
            assertEquals(Map.of("casing", 16, "pipe", 24, "frame", 8, "vent", 32, "conduit_cyan", 32,
                    "conduit_amber", 32, "service", i == 1 ? 64 : 48, "light_cyan", i == 8 ? 40 : 24), panels);
        }
    }

    @Test
    void allLaterWorkshopsKeepTheirFootprintAndTechnology() {
        verify("project_laser", ProjectWorksLayout.laser(), 1170317161, 1343);
        verify("project_field", ProjectWorksLayout.field(), 732698529, 2390);
        verify("project_loom", WeavingLayouts.loom(), 832973157, 2048);
        verify("project_forge", WeavingLayouts.forge(), -1291859273, 2294);
        verify("project_centrifuge", OrbitalLayouts.centrifuge(), 249457906, 3654);
        verify("project_collider", OrbitalLayouts.collider(), 124313768, 3146);
        verify("project_heliosphere", HorizonLayouts.heliosphere(), -310072255, 2987);
        verify("project_architect", HorizonLayouts.architect(), 1693274158, 3617);
    }

    private static void verify(String id, ProjectWorksLayout layout, int hash, int total) {
        assertTrue(OdysseyPalette.previewMachines().contains(id));
        assertEquals(hash, fingerprint(layout), id);
        var panels = bill(id, layout);
        assertEquals(total, panels.values().stream().mapToInt(Integer::intValue).sum(), id);
        for (char code : "XIOEGHU".toCharArray()) assertNull(OdysseyPalette.replacement(id, code), id);
        for (char code : layout.materials()) {
            if ("GHU".indexOf(code) < 0) assertNotNull(OdysseyPalette.replacement(id, code), id + " " + code);
        }
        assertEquals(layout.materials().stream().filter(c -> "GHU".indexOf(c) < 0).count(), panels.size(),
                "The designer needs a distinct block for each editable exterior material on " + id);
    }

    @Test
    void independentSchematicsNeverInheritFactoryColours() {
        for (String id : Set.of("project_parallax", "project_custom_01", "project_zenith_custom")) {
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
