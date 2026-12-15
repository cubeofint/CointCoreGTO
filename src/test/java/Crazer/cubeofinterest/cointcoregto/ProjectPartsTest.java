package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectPartsTest {
    @Test void assemblerRecipesFormAnAcyclicChain() {
        var recipes = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        assertEquals(36, recipes.size());
        var available = new HashSet<String>();
        var used = new HashSet<String>();
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i).getAsJsonObject();
            var part = ProjectParts.ALL.get(i);
            assertEquals("gtceu:assembler", recipe.get("type").getAsString());
            assertEquals(part.key(), recipe.get("id").getAsString());
            assertEquals(part.section() + 12, recipe.get("circuit").getAsInt());
            assertTrue(part.batch() > 0 && part.batch() <= 64);
            assertFalse(part.name().isBlank() || part.description().isBlank() || part.title().isBlank());
            var inputs = recipe.getAsJsonArray("item_inputs");
            assertTrue(inputs.size() > 0 && inputs.size() <= 8);
            for (var input : inputs) {
                String id = input.getAsJsonObject().get("item").getAsString();
                if (id.startsWith("cointcoregto:project/")) {
                    assertTrue(available.contains(id), part.id() + " needs " + id);
                    used.add(id);
                }
            }
            assertTrue(available.add(part.key()));
        }
        for (var part : ProjectParts.ALL) if (part.section() < 0) assertTrue(used.contains(part.key()));
    }

    @Test void presetsFitBothProfilesAndPreserveIndividualQuotas() {
        for (boolean demo : List.of(true, false)) {
            var rules = HubReactorRules.defaults(demo);
            var bills = new ArrayList<>(rules.bills());
            for (int i = 0; i < bills.size(); i++) {
                var rows = new ArrayList<>(bills.get(i));
                var preset = ProjectParts.missing(i, demo, List.of());
                assertEquals(i < 6 ? 4 : 3, preset.size());
                rows.add(new HubReactorMaterial(preset.get(0).id(), "", 42, 75));
                var additions = ProjectParts.missing(i, demo, rows.stream().map(HubReactorMaterial::id).toList());
                assertEquals(preset.subList(1, preset.size()), additions);
                rows.addAll(additions);
                assertTrue(ProjectParts.missing(i, demo, rows.stream().map(HubReactorMaterial::id).toList()).isEmpty());
                bills.set(i, rows);
            }
            var updated = new HubReactorRules(rules.values(), bills);
            assertEquals(updated, HubReactorRules.parse(updated.serialize()));
        }
    }

    @Test void eachModelReferencesAnAnimatedTexture() throws IOException {
        for (var part : ProjectParts.ALL) {
            String path = "item/project/" + part.id();
            var model = JsonParser.parseString(asset("models/" + path + ".json")).getAsJsonObject();
            assertEquals("cointcoregto:" + path, model.getAsJsonObject("textures").get("layer0").getAsString());
            var meta = JsonParser.parseString(asset("textures/" + path + ".png.mcmeta")).getAsJsonObject();
            assertTrue(meta.getAsJsonObject("animation").get("frametime").getAsInt() > 0);
            try (var in = ProjectParts.class.getResourceAsStream("/assets/cointcoregto/textures/" + path + ".png")) {
                assertNotNull(in, path);
                var texture = ImageIO.read(in);
                assertEquals(32, texture.getWidth());
                assertEquals(256, texture.getHeight());
            }
        }
    }

    private static String asset(String path) throws IOException {
        try (var in = ProjectParts.class.getResourceAsStream("/assets/cointcoregto/" + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
