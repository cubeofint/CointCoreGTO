package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Client catalogue for the reactor season. Never changes the registered items or machine recipes. */
public final class AuroraEmi {
    private static final String PARALLAX = "cointcoregto:project_parallax";
    private static final Set<String> HIDDEN = hiddenIds();

    private AuroraEmi() {}

    public static boolean hidden(String id) {
        return id.startsWith("cointcoregto:orbit_") || HIDDEN.contains(id);
    }

    private static Set<String> hiddenIds() {
        Set<String> needed = new HashSet<>();
        for (var material : HubReactorCargo.manifest(false)) needed.add(material.id());
        try {
            addIngredients(needed, "project_press");
            addIngredients(needed, "project_receiver");
            addIngredients(needed, "project_zenith");
            for (var tier : ZenithTier.values()) {
                if (tier != ZenithTier.LUV) addIngredients(needed, "project_zenith_" + tier.name().toLowerCase(Locale.ROOT));
            }
        } catch (IOException | RuntimeException e) {
            // Do not hide potential prerequisites when a bundled recipe cannot be read.
            org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:EMI")
                    .warn("Keeping the full parts catalogue visible in EMI", e);
            ProjectParts.ALL.forEach(part -> needed.add(part.key()));
        }

        var hidden = new HashSet<>(Set.of(PARALLAX, "cointcoregto:umbra_crystal",
                "cointcoregto:umbra_pickaxe", "cointcoregto:umbra_tuning_fork"));
        // The catalogue is ordered by dependency (checked in ProjectPartsTest).
        // Trace inputs backwards from all controllers and the items needed by Aurora and Zenith.
        var catalog = JsonParser.parseString(ProjectParts.RECIPES).getAsJsonObject().getAsJsonArray("recipes");
        for (int i = catalog.size() - 1; i >= 0; i--) {
            var recipe = catalog.get(i).getAsJsonObject();
            String id = recipe.get("id").getAsString();
            if (recipe.has("part") && !needed.contains(id)) {
                hidden.add(id);
                // GT prefixes the recipe ID with the producing machine's path.
                String type = recipe.get("type").getAsString();
                hidden.add("gtceu:" + type.substring(type.indexOf(':') + 1) + "/" + id.replace(':', '/'));
            } else {
                for (var input : recipe.getAsJsonArray("item_inputs"))
                    needed.add(input.getAsJsonObject().get("item").getAsString());
            }
        }
        return Set.copyOf(hidden);
    }

    private static void addIngredients(Set<String> needed, String name) throws IOException {
        String path = "/data/cointcoregto/recipes/" + name + ".json";
        try (var in = AuroraEmi.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException("Missing " + path);
            var recipe = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            var inputs = recipe.has("key") ? recipe.getAsJsonObject("key").asMap().values()
                    : recipe.getAsJsonArray("ingredients").asList();
            for (var input : inputs) {
                var ingredient = input.getAsJsonObject();
                if (ingredient.has("item")) needed.add(ingredient.get("item").getAsString());
            }
        }
    }
}
