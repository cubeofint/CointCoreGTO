package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** One catalogue for registration, project multiblocks, EMI and the optional admin presets. */
public final class ProjectParts {
    private static final String FILE = "/assets/cointcoregto/project_parts.json";
    public static final String RECIPES = read();
    public static final List<Part> ALL = parse();

    private ProjectParts() {}

    public record Part(String id, String name, String description, int section, int batch, int goal) {
        public String key() { return "cointcoregto:project/" + id; }

        public String title() {
            if (section < 0) return "Общие компоненты";
            if (section < 6) return HubReactorChain.ALL.get(section).title;
            return "Экспедиция · " + HubReactorExpedition.ROUTES.get(section - 6).title;
        }

        public HubReactorMaterial material(boolean demo) {
            int amount = demo ? batch : goal;
            return new HubReactorMaterial(key(), "", amount, amount);
        }
    }

    /** Preserve existing manual targets, including their tags and different Normal / Expert quotas. */
    public static List<HubReactorMaterial> missing(int section, boolean demo, List<String> present) {
        if (section < 0 || section >= 9) throw new IllegalArgumentException("Invalid section");
        return ALL.stream().filter(p -> p.section == section && p.goal > 0 && !present.contains(p.key()))
                .map(p -> p.material(demo)).toList();
    }

    private static String read() {
        try (InputStream stream = ProjectParts.class.getResourceAsStream(FILE)) {
            if (stream == null) throw new IOException("Missing " + FILE);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read project parts", e);
        }
    }

    private static int section(String key) {
        if ("base".equals(key)) return -1;
        for (var stage : HubReactorChain.ALL) if (stage.key.equals(key)) return stage.ordinal();
        for (var route : HubReactorExpedition.ROUTES)
            if (route.name().toLowerCase(Locale.ROOT).equals(key)) return 6 + route.ordinal();
        throw new IllegalArgumentException("Unknown project section " + key);
    }

    private static List<Part> parse() {
        var result = new ArrayList<Part>();
        var ids = new HashSet<String>();
        for (var entry : JsonParser.parseString(RECIPES).getAsJsonObject().getAsJsonArray("recipes")) {
            var recipe = entry.getAsJsonObject();
            var meta = recipe.getAsJsonObject("part");
            if (meta == null) continue; // Downstream controller recipes produce machine blocks.
            var out = recipe.getAsJsonArray("item_outputs").get(0).getAsJsonObject();
            String key = out.get("item").getAsString();
            if (!key.matches("cointcoregto:project/[a-z0-9_]+") || !ids.add(key))
                throw new IllegalArgumentException("Invalid or duplicate project part " + key);
            result.add(new Part(key.substring(key.indexOf('/') + 1), meta.get("name").getAsString(),
                    meta.get("description").getAsString(), section(meta.get("section").getAsString()),
                    out.get("count").getAsInt(), meta.get("goal").getAsInt()));
        }
        return List.copyOf(result);
    }
}
