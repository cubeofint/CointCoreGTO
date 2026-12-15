package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** Machinery local to the loom and crucible. No world particles or per-tick entities. */
final class WeavingAnimation {
    private static final int CYAN = 0x40ffed, PINK = 0xff66db, INDIGO = 0x473584, ICE = 0xedfcff;
    private static final int BRASS = 0xe99339, COPPER = 0xa94526, FIRE = 0xff5017, GOLD = 0xffc33e;

    private WeavingAnimation() {}

    static void loom(Scene s) {
        float cycle = s.t() / 6 % 1;
        float stitched = Math.min(1, cycle / .8f);
        float lift = Math.max(0, (cycle - .85f) / .15f);
        float seam = 4.5f + 12 * (stitched - lift * lift);
        float shuttle = 5.84f * sin(TAU * stitched * 5);
        for (int side : SIDES) {
            int thread = side == -1 ? CYAN : PINK;
            spool(s, side, thread);
            s.box(7.5f * side, 10.5f, 1.8f, .52f, 15, .81f, STEEL);
            s.box(7.5f * side, 10.5f, 2.22f, .21f, 15, .08f, INDIGO);
            s.box(7.5f * side, seam, 1.8f, .91f, 1.12f, 1.25f, DARK);
            s.box(7.5f * side, seam, 2.49f, .54f, .61f, .13f, s.active() ? thread : STEEL);
            if (s.active()) {
                // Feed several strands from the near tangent of each reel through the moving eye.
                for (int n = -3; n <= 3; n++) {
                    float source = 10.5f + n * 1.56f;
                    float target = seam + n * .12f;
                    float x = side * 12;
                    float dx = -side * 4.5f;
                    float dy = target - source;
                    var pose = s.pose();
                    pose.pushPose();
                    pose.translate(x, source, 2.42);
                    pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
                    float length = (float) Math.sqrt(dx * dx + dy * dy);
                    s.box(length / 2, 0, 0, length, .055f, .054f, thread);
                    float f = (s.t() * 1.5f + n * .38f + 2) % 1;
                    s.box(f * length, 0, 0, .28f, .126f, .105f, ICE);
                    if (s.detail()) s.box(length / 2, 0, 0, length, .21f, .16f, thread, 43);
                    pose.popPose();
                }
                float end = side * 7.5f;
                s.box((shuttle + end) / 2, seam, 2.5f, Math.abs(shuttle - end), .13f, .13f, thread);
            }
        }
        // The comb parks below the warp once the sheet retracts into the take-up slot.
        s.box(0, seam, .77f, 15, .54f, .94f, STEEL);
        s.box(shuttle, seam, 2.27f, 1.54f, .65f, .85f, DARK);
        s.box(shuttle, seam, 2.75f, 1.13f, .33f, .15f, s.active() ? ICE : INDIGO);
        for (int i = -10; i <= 10; i++) {
            float z = 1.48f + ((i & 1) == 0 ? 1 : -1) * .28f * cos(TAU * 5 * stitched);
            s.box(i * .6f, (18 + seam) / 2, z, .043f, 18 - seam, .043f, s.active() ? EDGE : STEEL);
        }
        if (!s.active()) return;
        if (lift < 1 && stitched > 0) {
            var pose = s.pose();
            pose.pushPose();
            pose.translate(0, 4.5, 1.65);
            pose.scale(1, 1 - lift * lift, 1);
            circuit(s, 12 * stitched);
            pose.popPose();
        }
        if (s.detail() && stitched < 1) {
            s.box(shuttle, seam, 2.85f, 1.86f, .81f, .41f, CYAN, 61);
            for (int i = 0; i < 17; i++) {
                float u = (s.t() * 2.5f + .38f * i) % 1;
                s.box(shuttle + 1.35f * u * cos(i * 5), seam + u * sin(i * 5), 2.98f,
                        .06f, .16f, .06f, (i & 1) == 0 ? PINK : ICE, (int) (242 * (1 - u)));
            }
        }
    }

    private static void spool(Scene s, int side, int thread) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(side * 12, 10.5, 0);
        pose.mulPose(Axis.YP.rotation(side * TAU * s.t() * .25f));
        s.box(0, 0, 0, 2.44f, 15, 2.44f, DARK);
        for (int end : SIDES) {
            s.ring(2.81f, .42f, end * 6.28f, 0, INDIGO, ICE);
            s.ring(2.7f, .19f, end * 6.84f, 0, STEEL, CYAN);
            for (int i = 0; i < 3; i++) {
                s.box(0, end * 6.38f, 0, 5.63f, .45f, .71f, STEEL);
                pose.mulPose(Axis.YP.rotation(TAU / 6));
            }
        }
        // Curved yarn packs made of adjacent facets, with narrow winding seams.
        int sides = s.detail() ? 20 : 12;
        int bands = s.detail() ? 20 : 10;
        float width = 4.79f * (float) Math.tan(Math.PI / sides);
        for (int i = 0; i < sides; i++) {
            s.box(2.18f, 0, 0, .35f, 11.96f, width, INDIGO);
            for (int j = 0; j < bands; j++) {
                int shade = (j + i) % 7 == 0 ? ICE : thread;
                float h = 11.92f / bands;
                s.box(2.39f, -5.96f + h * (j + .5f), 0, .055f, .79f * h, width,
                        s.active() ? shade : STEEL);
            }
            pose.mulPose(Axis.YP.rotation(TAU / sides));
        }
        pose.popPose();
    }

    // Clip every copper trace to the moving weft, so the pattern grows a row at a time.
    private static void circuit(Scene s, float height) {
        s.box(0, height / 2, 0, 12.62f, height, .24f, 0x132344);
        for (int side : SIDES) {
            int color = side < 0 ? CYAN : PINK;
            s.box(side * 6.13f, height / 2, 0, .15f, height, .29f, color);
            for (int i = 0; i < 9; i++) {
                float y = .76f + i * 1.31f;
                if (y >= height) break;
                float turn = 3.33f + (i % 3) * .61f;
                float run = Math.min(.61f, height - y);
                s.box(side * (5.45f + turn) / 2, y, 0, 5.45f - turn, .12f, .3f, color);
                s.box(side * turn, y + run / 2, 0, .12f, run, .3f, color);
                s.box(side * 5.48f, y, 0, .38f, .38f, .34f, GOLD);
                if (run == .61f) {
                    s.box(side * (turn + 1.54f) / 2, y + run, 0, turn - 1.54f, .12f, .3f, color);
                    s.box(side * 1.54f, y + run, 0, .36f, .35f, .38f, ICE);
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            float h = Math.min(height - 4.33f - i * .31f, 3.34f - .62f * i);
            if (h > 0) s.box(0, 4.33f + i * .31f + h / 2, 0, 3.34f - .62f * i, h,
                    .41f + .09f * i, i == 0 ? GOLD : i == 1 ? INK : INDIGO);
        }
        if (height > 6.8f) {
            var pose = s.pose();
            pose.pushPose();
            pose.translate(0, 6, 0);
            pose.mulPose(Axis.ZP.rotation(TAU / 8));
            s.box(0, 0, 0, 1.08f, 1.08f, .64f, ICE);
            pose.popPose();
        }
    }

    static void forge(Scene s) {
        float t = s.t();
        s.ring(5.15f, .56f, 10.6f, -.23f * t, COPPER, BRASS);
        s.ring(5.94f, .22f, 11.24f, .4f * t, BRASS, s.active() ? GOLD : INK);
        s.ring(3.28f, .36f, 9.41f, .57f * t, DARK, BRASS);
        for (int i = 0; i < 8; i++) {
            var pose = s.pose();
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * TAU / 8 - .23f * t));
            s.box(5.1f, 11.1f, 0, 1.19f, 1.46f, .77f, DARK);
            s.box(5.1f, 11.86f, 0, 1.04f, .23f, .79f, s.active() ? GOLD : BRASS);
            if (s.active()) {
                pose.translate(5.1, 11.98, 0);
                pose.mulPose(Axis.ZP.rotation(.74f));
                s.box(0, 2, 0, .18f, 4, .18f, 0xffffbc);
                s.box(0, 2, 0, .54f, 4, .54f, FIRE, 103);
            }
            pose.popPose();
        }
        if (!s.active()) return;
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 17.1f + .19f * sin(t * 2), 0);
        pose.mulPose(Axis.YP.rotation(t * .28f));
        float radius = 4.68f + .11f * sin(t * 3);
        photosphere(s, radius);
        // Each arch starts and ends below the photosphere, rising along the magnetic loop.
        int count = s.detail() ? 18 : 10;
        for (int i = 0; i < count; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * 2.4f));
            pose.mulPose(Axis.ZP.rotation(-.52f + (i % 6) * .34f));
            pose.mulPose(Axis.XP.rotation(i * .81f));
            prominence(s, radius, i);
            pose.popPose();
        }
        pose.popPose();
        if (s.detail()) for (int i = 0; i < 102; i++) {
            float f = (i * .618f + t * .24f) % 1;
            float a = i * 2.4f + t * .55f + f * 1.6f;
            float r = 5.6f + .43f * (i % 5) - 1.2f * f;
            s.box(r * cos(a), 11.4f + 13.42f * f, r * sin(a), .082f, .25f, .082f,
                    i % 3 == 0 ? ICE : GOLD, (int) (250 * sin(f * TAU * .5f)));
        }
    }

    private static void photosphere(Scene s, float radius) {
        int bands = s.detail() ? 28 : 14;
        for (int i = 0; i < bands; i++) {
            float a = (i / (float) bands - .5f) * TAU / 2;
            float b = a + TAU / (2 * bands);
            float x0 = cos(a), x1 = cos(b), y0 = sin(a), y1 = sin(b);
            float c = 1, d = 0;
            int l = heat(s, x0, y0, 0), h = heat(s, x1, y1, 0);
            for (int k = 1; k <= 2 * bands; k++) {
                float u = cos(k * TAU / (2 * bands)), v = sin(k * TAU / (2 * bands));
                int nl = heat(s, x0 * u, y0, x0 * v), nh = heat(s, x1 * u, y1, x1 * v);
                vertex(s, c * x0 * radius, y0 * radius, d * x0 * radius, l, 255);
                vertex(s, c * x1 * radius, y1 * radius, d * x1 * radius, h, 255);
                vertex(s, u * x1 * radius, y1 * radius, v * x1 * radius, nh, 255);
                vertex(s, u * x0 * radius, y0 * radius, v * x0 * radius, nl, 255);
                l = nl;
                h = nh;
                c = u;
                d = v;
            }
        }
    }

    private static int heat(Scene s, float x, float y, float z) {
        float t = s.t();
        float wave = sin(11 * x + 3 * sin(y * 6 + t)) + sin(9 * z + 4 * sin(x * 5 - t))
                + sin(17 * y + sin(z * 12 + t * 2));
        int green = (int) (170 + 28 * wave);
        int blue = Math.max(0, (int) (66 + 61 * wave));
        return 0xff0000 | green << 8 | blue;
    }

    private static void prominence(Scene s, float radius, int index) {
        float phase = s.t() * 1.93f + index * 2.4f;
        float lift = 1.78f + .92f * sin(phase);
        float span = 1.15f + (index % 4) * .37f;
        int steps = s.detail() ? 18 : 9;
        float x = radius - 1, y = -span;
        for (int i = 1; i <= steps; i++) {
            float a = i * TAU / (2 * steps);
            float nx = radius - 1 + (lift + 1) * sin(a) + .09f * sin(phase + a * 9);
            float ny = -span * cos(a);
            for (int sign : SIDES) {
                float w = sign * .47f;
                vertex(s, x, y, 0, 0xffed91, 250);
                vertex(s, nx, ny, 0, GOLD, 244);
                vertex(s, nx + w, ny, 0, FIRE, 0);
                vertex(s, x + w, y, 0, FIRE, 0);
            }
            x = nx;
            y = ny;
        }
    }

    private static void vertex(Scene s, float x, float y, float z, int rgb, int alpha) {
        (alpha == 255 ? s.solid() : s.buffer()).vertex(s.pose().last().pose(), x, y, z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }
}
