package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProjectPartsTest {
    private static final String COMPACTOR = "cointcoregto:project_compactor";
    private static final String PARALLAX = "cointcoregto:project_parallax";
    private static final String CRYSTAL = "cointcoregto:umbra_crystal";
    private static final Map<String, String> DENSE_PLATES = Map.of(
            "cointcoregto:project/dense_iron", "minecraft:iron_ingot",
            "cointcoregto:project/dense_copper", "minecraft:copper_ingot",
            "cointcoregto:project/dense_steel", "ad_astra:steel_plate");

    @Test void onlyOurMultiblocksProducePartsAndLaterControllers() {
        var recipes = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        assertEquals(111, ProjectParts.ALL.size());
        assertEquals(120, recipes.size());
        var registered = ProjectParts.ALL.stream().collect(java.util.stream.Collectors.toMap(ProjectParts.Part::key, item -> item));
        var tiers = List.of("press", "laser", "field", "loom", "forge", "centrifuge", "collider",
                "heliosphere", "architect").stream().map(k -> "cointcoregto:project_" + k).toList();
        int max = 0;
        int lastControllerDuration = 0;
        var combinations = new HashSet<String>();
        var available = new HashSet<String>();
        var used = new HashSet<String>();
        available.add(tiers.get(0));
        var production = new HashSet<String>();
        var firstAvailable = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < recipes.size(); i++) {
            var recipe = recipes.get(i).getAsJsonObject();
            String id = recipe.get("id").getAsString();
            assertNotEquals(PARALLAX, id);
            assertNotEquals(CRYSTAL, id);
            String machine = recipe.get("type").getAsString();
            int tier = machine.equals(COMPACTOR) ? 0 : tiers.indexOf(machine);
            assertTrue(tier >= 0 && available.contains(machine), id);
            var output = recipe.getAsJsonArray("item_outputs").get(0).getAsJsonObject();
            assertEquals(id, output.get("item").getAsString());
            int eut = recipe.get("eut").getAsInt();
            assertEquals(30_720 << (tier * 2), eut, id);
            max = Math.max(max, eut);
            assertFalse(recipe.has("circuit"));
            if (registered.containsKey(id)) {
                var part = registered.get(id);
                production.add(machine);
                firstAvailable.put(id, tier);
                assertTrue(part.batch() > 0 && part.batch() <= 64);
                assertFalse(part.name().isBlank() || part.description().isBlank() || part.title().isBlank());
            } else if (id.equals(COMPACTOR)) {
                assertEquals(tiers.get(0), machine);
            } else {
                assertNotEquals(COMPACTOR, machine);
                assertEquals(tier + 1, tiers.indexOf(id), id);
            }
            var keys = new java.util.TreeSet<String>();
            var inputs = recipe.getAsJsonArray("item_inputs");
            assertTrue(inputs.size() > 0 && inputs.size() <= 8);
            for (var input : inputs) {
                int count = input.getAsJsonObject().get("count").getAsInt();
                assertTrue(count > 0 && count <= 64, id);
                String ingredient = input.getAsJsonObject().get("item").getAsString();
                assertTrue(keys.add(ingredient));
                assertNotEquals(CRYSTAL, ingredient, id);
                assertNotEquals(PARALLAX, ingredient, id);
                if (ingredient.startsWith("cointcoregto:")) {
                    assertTrue(available.contains(ingredient), id + " needs " + ingredient);
                    assertTrue(firstAvailable.get(ingredient) <= tier, id);
                    used.add(ingredient);
                }
            }
            if (!registered.containsKey(id)) {
                assertEquals(8, keys.size(), id);
                assertEquals(1, output.get("count").getAsInt(), id);
                int duration = recipe.get("duration").getAsInt();
                assertTrue(duration > lastControllerDuration, id);
                lastControllerDuration = duration;
                // The compactor itself must be buildable before the first dense plate.
                assertEquals(!id.equals(COMPACTOR), keys.stream().anyMatch(DENSE_PLATES::containsKey), id);
                if (!id.equals(COMPACTOR)) assertTrue(keys.contains(HubReactorPhase.ALL.get(tier).component), id);
            }
            assertTrue(combinations.add(machine + keys), id);
            assertTrue(available.add(id));
            if (id.equals(HubReactorPhase.IGNITION.component)) {
                assertEquals("cointcoregto:project_architect", machine);
                assertTrue(keys.contains("cointcoregto:project/dyson_halo"));
                assertEquals(7, firstAvailable.get("cointcoregto:project/dyson_halo"));
                assertEquals(1, output.get("count").getAsInt());
            }
        }
        assertTrue(available.containsAll(registered.keySet()));
        assertTrue(production.remove(COMPACTOR));
        assertEquals(new HashSet<>(tiers), production);
        assertEquals(0, firstAvailable.get("cointcoregto:project/reactor_nucleus"));
        assertEquals(8, firstAvailable.get("cointcoregto:project/portal_nucleus"));
        for (var phase : HubReactorPhase.ALL) {
            assertEquals(phase.ordinal(),firstAvailable.get(phase.component),phase.label());
            assertEquals(phase.itemName,registered.get(phase.component).name());
        }
        assertEquals(2013265920, max);
        var reactor = HubReactorRules.defaults(false).forNewSeason(true).bill(HubReactorChain.REACTOR);
        reactor.forEach(row -> used.add(row.id()));
        for (var part : ProjectParts.ALL) if (part.goal() == 0) assertTrue(used.contains(part.key()), part.key());
    }

    @Test void compactorOnlyTurnsFullStacksIntoDenseReactorPlates() {
        var recipes = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        var produced = new HashSet<String>();
        for (var entry : recipes) {
            var recipe = entry.getAsJsonObject();
            if (!COMPACTOR.equals(recipe.get("type").getAsString())) continue;
            String id = recipe.get("id").getAsString();
            assertTrue(produced.add(id), id);
            assertEquals("reactor", recipe.getAsJsonObject("part").get("section").getAsString());
            assertEquals(0, recipe.getAsJsonObject("part").get("goal").getAsInt());
            var inputs = recipe.getAsJsonArray("item_inputs");
            var outputs = recipe.getAsJsonArray("item_outputs");
            assertEquals(1, inputs.size());
            assertEquals(1, outputs.size());
            var input = inputs.get(0).getAsJsonObject();
            assertEquals(DENSE_PLATES.get(id), input.get("item").getAsString());
            assertEquals(64, input.get("count").getAsInt());
            assertEquals(1, outputs.get(0).getAsJsonObject().get("count").getAsInt());
        }
        assertEquals(DENSE_PLATES.keySet(), produced);
        var fresh = HubReactorRules.defaults(false).forNewSeason(true).bill(HubReactorChain.REACTOR);
        assertTrue(fresh.stream().map(HubReactorMaterial::id).toList().containsAll(produced));
    }

    @Test void newSeasonRequiresAnActualProductFromEachServerWithoutRewritingLegacyBills() {
        var legacy = HubReactorRules.defaults(false);
        var fresh = legacy.forNewSeason(true);
        assertFalse(legacy.includesReactorCapsule());
        assertFalse(HubReactorRules.defaults(true).includesReactorCapsule());
        assertEquals(legacy, HubReactorRules.parse(legacy.serialize()));
        assertEquals(fresh, HubReactorRules.parse(fresh.serialize()));
        for (var stage : HubReactorChain.ALL) {
            var part = ProjectParts.ALL.stream().filter(p -> p.key().equals(HubReactorRules.nucleus(stage)))
                    .findFirst().orElseThrow();
            assertTrue(fresh.bill(stage).contains(part.material(false)));
        }
        var draft = new ArrayList<>(legacy.bills());
        var full = new ArrayList<>(legacy.bill(HubReactorChain.REACTOR));
        while (full.size() < HubReactorMaterial.LIMIT)
            full.add(new HubReactorMaterial("test:resource_" + full.size(), "", 4, 7));
        draft.set(0, full);
        var filled = new HubReactorRules(legacy.values(), draft);
        assertThrows(IllegalArgumentException.class, () -> filled.forNewSeason(false));
        full.set(0, new HubReactorMaterial(HubReactorRules.nucleus(HubReactorChain.REACTOR), "", 3, 5));
        var custom = new HubReactorRules(legacy.values(), draft);
        assertEquals(custom, custom.forNewSeason(false));
        assertEquals(legacy.bill(HubReactorChain.GATE), legacy.forNewSeason(false).bill(HubReactorChain.GATE));
    }

    @Test void presetsFitBothProfilesAndPreserveIndividualQuotas() {
        for (boolean demo : List.of(true, false)) {
            var rules = HubReactorRules.defaults(demo);
            var bills = new ArrayList<>(rules.bills());
            for (int i = 0; i < bills.size(); i++) {
                var rows = new ArrayList<>(bills.get(i));
                var preset = ProjectParts.missing(i, demo, List.of());
                assertEquals(i < 6 ? 7 : 6, preset.size());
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
