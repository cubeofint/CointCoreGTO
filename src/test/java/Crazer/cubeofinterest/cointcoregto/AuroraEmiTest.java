package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuroraEmiTest {
    @Test void visibleRecipesRetainEveryIntermediateAndAllControllers() {
        int hidden = 0;
        var catalog = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        for (var entry : catalog) {
            var recipe = entry.getAsJsonObject();
            String id = recipe.get("id").getAsString();
            String machine = recipe.get("type").getAsString();
            String viewerId = "gtceu:" + machine.split(":")[1] + "/" + id.replace(':', '/');
            assertEquals(AuroraEmi.hidden(id), AuroraEmi.hidden(viewerId), id);
            if (AuroraEmi.hidden(id)) {
                assertTrue(recipe.has("part"), id);
                hidden++;
                continue;
            }
            assertFalse(AuroraEmi.hidden(machine), machine);
            for (var input : recipe.getAsJsonArray("item_inputs")) {
                String key = input.getAsJsonObject().get("item").getAsString();
                assertFalse(AuroraEmi.hidden(key), id + " needs " + key);
            }
        }
        assertEquals(33, hidden);
        for (var material : HubReactorCargo.manifest(false)) assertFalse(AuroraEmi.hidden(material.id()), material.id());
    }

    @Test void keepsCrossProjectPartsForZenithAndLeavesCustomItemsAlone() {
        assertFalse(AuroraEmi.hidden("cointcoregto:project/portal_halo"));
        assertFalse(AuroraEmi.hidden("cointcoregto:project/boreas_halo"));
        assertFalse(AuroraEmi.hidden("cointcoregto:project/plasma_matrix"));
        assertFalse(AuroraEmi.hidden("coint_recipes:stargate_controller"));
        assertTrue(AuroraEmi.hidden("cointcoregto:project/portal_nucleus"));
        assertTrue(AuroraEmi.hidden("gtceu:project_laser/cointcoregto/project/gate_chamber"));
        assertTrue(AuroraEmi.hidden("cointcoregto:project_parallax"));
        assertTrue(AuroraEmi.hidden("cointcoregto:orbit_deck"));
        assertTrue(AuroraEmi.hidden("cointcoregto:umbra_pickaxe"));
    }
}
