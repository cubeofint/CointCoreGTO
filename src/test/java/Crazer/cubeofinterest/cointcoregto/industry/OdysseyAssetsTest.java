package Crazer.cubeofinterest.cointcoregto.industry;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OdysseyAssetsTest {
    private static final String ASSETS = "/assets/cointcoregto/";
    private static final String DATA = "/data/cointcoregto/";
    private static final String TEX = "cointcoregto:block/odyssey/";
    private static final Set<String> AXIAL = Set.of("pipe", "conduit_cyan", "conduit_amber");
    private static final Set<String> CONNECTED = Set.of("glass", "light_cyan", "light_amber", "casing", "reinforced", "service");

    @Test
    void everyNewMaterialHasARecipeDropTranslationAndItemModel() throws IOException {
        var ids = new HashSet<String>();
        for (String machine : new String[]{"project_press", "project_compactor", "project_zenith"}) {
            for (char code = 'A'; code <= 'Z'; code++) {
                var id = OdysseyPalette.replacement(machine, code);
                if (id != null) ids.add(id);
            }
        }
        assertEquals(11, ids.size());
        var tagged = new HashSet<String>();
        for (var entry : json(DATA + "tags/blocks/odyssey.json").getAsJsonArray("values")) tagged.add(entry.getAsString());
        assertEquals(ids, tagged);
        var pickaxe = json("/data/minecraft/tags/blocks/mineable/pickaxe.json");
        assertTrue(pickaxe.getAsJsonArray("values").contains(new JsonPrimitive("#cointcoregto:odyssey")));
        var ru = json(ASSETS + "lang/ru_ru.json");
        var en = json(ASSETS + "lang/en_us.json");
        for (var id : ids) {
            String path = id.substring("cointcoregto:".length());
            String key = "block.cointcoregto." + path;
            assertTrue(ru.has(key) && !ru.get(key).getAsString().isBlank(), key);
            assertTrue(en.has(key) && !en.get(key).getAsString().isBlank(), key);
            var result = json(DATA + "recipes/" + path + ".json").getAsJsonObject("result");
            assertEquals(id, result.get("item").getAsString(), path);
            var pool = json(DATA + "loot_tables/blocks/" + path + ".json").getAsJsonArray("pools").get(0);
            var drop = pool.getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject();
            assertEquals(id, drop.get("name").getAsString(), path);
            String name = path.substring("odyssey_".length());
            String model = "cointcoregto:block/" + path;
            assertEquals(model, json(ASSETS + "models/item/" + path + ".json").get("parent").getAsString());
            var states = json(ASSETS + "blockstates/" + path + ".json").getAsJsonObject("variants");
            assertEquals(AXIAL.contains(name) ? Set.of("axis=x", "axis=y", "axis=z") : Set.of(""), states.keySet(), path);
            for (var state : states.entrySet()) {
                boolean horizontal = state.getKey().equals("axis=x") || state.getKey().equals("axis=z");
                var suffix = horizontal ? "_horizontal" : "";
                assertEquals(model + suffix, state.getValue().getAsJsonObject().get("model").getAsString(), path);
                var block = json(ASSETS + "models/block/" + path + suffix + ".json");
                if (name.equals("glass") || name.equals("frame"))
                    assertEquals("minecraft:cutout_mipped", block.get("render_type").getAsString(), path);
                var textures = block.getAsJsonObject("textures");
                assertEquals(TEX + name, textures.get(AXIAL.contains(name) ? "side" : "all").getAsString(), path);
                if (AXIAL.contains(name)) assertEquals(TEX + "pipe_end", textures.get("end").getAsString(), path);
            }
            image(name, 64);
        }
    }

    @Test
    void verticalPipesAndConduitsRepeatAcrossBothEnds() throws IOException {
        image("pipe_end", 64);
        for (String name : AXIAL) {
            var texture = image(name, 64);
            for (int x = 0; x < 64; x++) assertEquals(texture.getRGB(x, 0), texture.getRGB(x, 63), name);
        }
    }

    @Test
    void connectedPanelsRetainTheSingleTileAndJoinOnBothAxes() throws IOException {
        for (String name : CONNECTED) {
            var model = json(ASSETS + "models/block/odyssey/ctm_" + name + ".json");
            assertEquals(TEX + "ctm_" + name, model.getAsJsonObject("textures").get("all").getAsString());
            var single = image(name, 64);
            var atlas = image("ctm_" + name, 256);
            assertArrayEquals(single.getRGB(0, 0, 64, 64, null, 0, 64), atlas.getRGB(0, 0, 64, 64, null, 0, 64), name);
            for (int i = 0; i < 64; i++) {
                // Tile masks use top/right/bottom/left bits 1/2/4/8 in face-local UV.
                assertEquals(pixel(atlas, 2, 63, i), pixel(atlas, 8, 0, i), name);
                assertEquals(pixel(atlas, 4, i, 63), pixel(atlas, 1, i, 0), name);
                assertEquals(pixel(atlas, 15, 0, i), pixel(atlas, 15, 63, i), name);
                assertEquals(pixel(atlas, 15, i, 0), pixel(atlas, 15, i, 63), name);
            }
            if (name.equals("glass")) assertEquals(0, pixel(atlas, 15, 32, 0) >>> 24);
        }
    }

    private static int pixel(BufferedImage atlas, int tile, int x, int y) {
        return atlas.getRGB(tile % 4 * 64 + x, tile / 4 * 64 + y);
    }

    private static BufferedImage image(String name, int size) throws IOException {
        var url = OdysseyAssetsTest.class.getResource(ASSETS + "textures/block/odyssey/" + name + ".png");
        assertNotNull(url, name);
        var image = ImageIO.read(url);
        assertNotNull(image, name);
        assertEquals(size, image.getWidth(), name);
        assertEquals(size, image.getHeight(), name);
        return image;
    }

    private static JsonObject json(String path) throws IOException {
        try (var stream = OdysseyAssetsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
