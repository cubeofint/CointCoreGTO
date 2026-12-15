package Crazer.cubeofinterest.cointcoregto.industry;

import com.mojang.math.Axis;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** Local Y=0 bisects the gap between the opposing generators. */
final class CompactorAnimation {
    private static final int CYAN = 0x54f3ff, BRASS = 0xd7a364, WHITE = 0xe9ffff;

    private CompactorAnimation() {}

    static void render(Scene s) {
        Cycle c = Cycle.at(s.t());
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 9, 0);
        for (int side : SIDES) {
            head(s, c, side);
            emitter(s, c, side);
        }
        if (s.active() && c.stock > 0) billet(s, c);
        pose.popPose();
    }

    /** Motion is cosmetic. Only GT's working state drives it, with no recipe or inventory polling. */
    record Cycle(float turn, float pressure, float stock, float flash, float pitch) {
        static Cycle at(float seconds) {
            float p = seconds % 6 / 6;
            float compression = smooth(.18f, .52f, p);
            float pressure = compression - smooth(.68f, .97f, p);
            float stock = smooth(.01f, .18f, p) - smooth(.77f, .92f, p);
            float flash = smooth(.46f, .53f, p) - smooth(.55f, .69f, p);
            return new Cycle(p * TAU, pressure, stock, flash, .62f - .51f * compression);
        }

        float extension() { return 1.55f * pressure; }

        private static float smooth(float start, float stop, float p) {
            float a = Math.max(0, Math.min(1, (p - start) / (stop - start)));
            return a * a * (3 - 2 * a);
        }
    }

    private static void head(Scene s, Cycle c, int side) {
        var pose = s.pose();
        float y = 4.55f - c.extension();
        float post = 5.85f - y;
        s.box(0, side * 5.75f, 0, 6, .5f, 6, DARK);
        s.box(0, side * (y + post / 2), 0, 3.5f, post, 3.5f, STEEL);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(side * c.turn));
        s.ring(4.44f, .36f, side * 5.55f, 0, STEEL, BRASS);
        s.ring(3.55f, .46f, side * y, 0, DARK, EDGE);
        s.box(0, side * y, 0, 5.46f, .78f, 5.46f, INK);
        s.box(0, side * (y - .48f), 0, 4.13f, .2f, 4.13f, s.active() ? CYAN : STEEL);
        for (int i = 0; i < 8; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * TAU / 8));
            s.box(3, side * (y + post / 2), 0, .56f, post, .72f, STEEL);
            s.box(3.87f, side * y, 0, 1.6f, .97f, 1.16f, DARK);
            s.box(4.48f, side * y, 0, .44f, .68f, 1.2f, EDGE);
            if (s.detail()) {
                s.box(4.71f, side * y, 0, .05f, .25f, .89f, s.active() ? CYAN : INK);
                s.box(3.11f, side * (y + .63f), 0, .8f, .27f, .94f, BRASS);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    private static void emitter(Scene s, Cycle c, int side) {
        float x = 5.61f - .99f * c.pressure;
        s.box(side * 6, 0, 0, 1, 2.92f, 3.7f, DARK);
        s.box(side * 5.5f, 0, 0, 1.75f, 1.35f, 1.33f, STEEL);
        s.box(side * x, 0, 0, .76f, 1.98f, 2.67f, INK);
        s.box(side * (x - .42f), 0, 0, .18f, 1.12f, 2.18f, s.active() ? CYAN : DARK);
        if (!s.active() || !s.detail()) return;
        for (int i = -1; i <= 1; i++) {
            float u = (c.turn * 4 / TAU + i * .29f + 1) % 1;
            float radius = x - .56f - u * (x - 3.47f);
            s.box(side * radius, 0, i * .84f, .15f, .62f, .29f, CYAN, (int) (190 * c.stock * sin(u * TAU / 2)));
        }
    }

    private static void billet(Scene s, Cycle c) {
        var pose = s.pose();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(.41f + .29f * sin(c.turn)));
        float pitch = c.pitch() * c.stock;
        for (int i = 0; i < 8; i++) {
            float y = pitch * (i - 3.5f);
            int tint = i == 0 || i == 7 ? EDGE : i % 2 == 0 ? STEEL : DARK;
            s.box(0, y, 0, 4.74f * c.stock, Math.min(.25f, pitch * .96f), 3.6f * c.stock, tint);
            if (s.detail() && i < 7)
                s.box(0, y + pitch / 2, 0, 4.76f * c.stock, .052f * c.stock, 3.62f * c.stock, CYAN,
                        (int) (70 + 165 * c.pressure));
        }
        if (c.flash > 0) {
            s.box(0, 0, 0, 4.92f, 1.03f, 3.74f, WHITE, (int) (210 * c.flash));
            if (s.detail()) {
                float radius = 3.2f + .78f * (1 - c.flash);
                for (int i = 0; i < 24; i++) {
                    pose.mulPose(Axis.YP.rotation(TAU / 24));
                    s.box(radius, 0, 0, .12f, .09f, radius * .24f, CYAN, (int) (225 * c.flash));
                }
            }
        }
        pose.popPose();
    }
}
