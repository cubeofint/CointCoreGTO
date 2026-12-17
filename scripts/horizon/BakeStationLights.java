import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

import static java.lang.Math.*;

/** Run from the repository root with java scripts/horizon/BakeStationLights.java. */
class BakeStationLights {
    static final Path ROOT = Path.of("src/main/resources/assets/cointcoregto");
    static final int SIZE = 64;
    static final int[] DX = {0, 1, 0, -1, 1, 1, -1, -1};
    static final int[] DY = {-1, 0, 1, 0, -1, 1, 1, -1};

    public static void main(String[] args) throws Exception {
        bake("cyan", 0x008da9, 0x12dfff, 0xaaffff, false);
        bake("amber", 0xb54b00, 0xff962e, 0xffeda0, false);
        bake("white", 0x93abb3, 0xe6faff, 0xffffff, false);
        bake("sea_lantern", 0x608686, 0xc2e2d9, 0xe4f6ed, true);
        bake("ochre_froglight", 0x977446, 0xffdf96, 0xfff7d8, true);
    }

    static void bake(String style, int rim, int glow, int core, boolean lamp) throws Exception {
        int columns = lamp ? 4 : 8;
        var atlas = new BufferedImage(columns * SIZE, columns * SIZE, BufferedImage.TYPE_INT_RGB);
        int tile = 0;
        for (int mask = 0; mask < (lamp ? 16 : 256); mask++) {
            // A corner wire only crosses empty corners. Adjacent edges already carry the connection.
            int sides = mask & 15;
            if (((mask >>> 4) & (sides | (sides >>> 1) | (sides << 3))) != 0) continue;
            for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
                double u = x + .5 - SIZE / 2, v = y + .5 - SIZE / 2;
                int color = lamp ? diffuser(u, v, mask, rim, glow, core) : rail(u, v, mask, rim, glow, core);
                atlas.setRGB(tile % columns * SIZE + x, tile / columns * SIZE + y, color);
            }
            tile++;
        }
        if (tile != (lamp ? 16 : 47)) throw new IllegalStateException("Tile count " + tile);
        String id = "orbit_ctm_" + style;
        ImageIO.write(atlas, "png", ROOT.resolve("textures/block/" + id + ".png").toFile());
        Files.writeString(ROOT.resolve("models/block/" + id + ".json"),
                "{\n  \"parent\": \"minecraft:block/cube_all\",\n  \"textures\": {\n    \"all\": \"cointcoregto:block/" + id + "\"\n  }\n}\n");
    }

    static int diffuser(double x, double y, int mask, int rim, int glow, int core) {
        double edge = 32;
        for (int i = 0; i < 4; i++)
            if ((mask & (1 << i)) == 0) edge = min(edge, 32 - x * DX[i] - y * DY[i]);
        if (edge < 1) return rim;
        if (edge < 3) return mix(rim, glow, .4);
        if (edge < 4) return mix(rim, glow, .18);
        if (edge < 6) return glow;
        // Symmetric prismatic lens. Neither the grain nor the intensity resets along a joined edge.
        double lens = .90 + .04 * cos(x * PI / 2) + .04 * cos(y * PI / 2);
        return mix(glow, core, lens * min(1, (edge - 6) / 8));
    }

    static int rail(double x, double y, int mask, int rim, int glow, int core) {
        double d = hypot(x, y);
        for (int i = 0; i < 8; i++) {
            if ((mask & (1 << i)) != 0 && x * DX[i] + y * DY[i] > 0)
                d = min(d, abs(x * DY[i] - y * DX[i]) / (i < 4 ? 1 : sqrt(2)));
        }
        if (d <= 4) return core;
        if (d <= 5) return mix(core, glow, d - 4);
        if (d <= 8) return glow;
        if (d < 12) return mix(glow, rim, (d - 8) * .25);
        if (d < 14) return 0x101b2a;
        if (d < 16) return 0x577084;
        if (d < 18) return 0x203144;
        if (d >= 24 && d < 26) return 0x131f30;
        double bolt = hypot(abs(x) - 25, abs(y) - 20);
        if (bolt < 1.6) return 0x90a7b6;
        if (bolt < 3.2) return 0x151f2c;
        double steel = .45 + .22 * cos(d * PI / 6) + .06 * cos(x * y * .3);
        return mix(0x253549, 0x45586e, steel);
    }

    static int mix(int a, int b, double t) {
        int color = 0;
        for (int shift : new int[]{16, 8, 0}) {
            int v = (a >> shift) & 255;
            color |= (int)round(v + (((b >> shift) & 255) - v) * t) << shift;
        }
        return color;
    }
}
