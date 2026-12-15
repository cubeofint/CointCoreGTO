package Crazer.cubeofinterest.cointcoregto.industry;

import com.mojang.math.Axis;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** Moving equipment in the press and the three optical mounting bays. Distances are in blocks. */
final class WorkshopMechanisms {
    private static final int GRAPHITE = 0x242934, IRON = 0x535f70, SILVER = 0xc3cdd2;
    private static final int COPPER = 0xb85c32, BRASS = 0xffaa4c, GOLD = 0xffc72d;
    private static final int CERAMIC = 0xe1f6ff, BLUE = 0x227bd3, CYAN = 0x4effff;

    private WorkshopMechanisms() {}

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static void press(Scene s) {
        float phase = s.t() * .5f % 1;
        // Accelerate into the billet, dwell under pressure and draw the tool back more slowly.
        float down = Math.min(1, Math.max(0, (phase - .2f) / .22f));
        float stroke = down * down * (1 - smooth((phase - .50f) / .32f));
        float die = 6.05f - 3.13f * stroke;
        int heat = s.active() ? 0xff751a : 0x754136;
        for (int side : SIDES) {
            wheel(s, side, phase, heat);
            for (int end : SIDES) {
                float x = side * 2.98f, z = end * 2.37f;
                s.box(x, 5.5f, z, .45f, 7, .45f, SILVER);
                s.box(x, 8.44f, z, .89f, 1.12f, .88f, GRAPHITE);
                s.box(x, 7.98f, z, .9f, .13f, .9f, COPPER);
                s.box(x, 2.45f, z, .88f, .9f, .88f, IRON);
                s.box(x, die + .93f, z, .94f, 1.39f, .92f, GRAPHITE);
                s.box(x, die + .95f, z, .96f, .54f, .94f, COPPER);
                s.box(x, die + 1.08f, z, .97f, .09f, .95f, heat);
            }
        }

        // Two telescoping sections slide into a stationary trunk in the crown.
        s.box(0, 8.49f, 0, 4.65f, 1.02f, 3.84f, GRAPHITE);
        s.box(0, 8.19f, 0, 4.74f, .21f, 3.93f, COPPER);
        float neck = die + 1.5f;
        s.box(0, (neck + 8) * .5f, 0, 2.55f, 8 - neck, 2.48f, SILVER);
        s.box(0, (neck + 24) * .25f, 0, 3.24f, (8 - neck) * .5f, 3, IRON);
        s.box(0, (neck + 8) * .5f, 0, 3.39f, .24f, 3.16f, COPPER);

        s.box(0, die + 1.27f, 0, 5.6f, .58f, 4.94f, IRON);
        s.box(0, die + .80f, 0, 5.66f, .65f, 5.22f, GRAPHITE);
        s.box(0, die + .40f, 0, 5.22f, .15f, 4.74f, heat);
        s.box(0, die + .16f, 0, 4.88f, .32f, 4.10f, STEEL);
        s.box(0, 2.21f, 0, 6.75f, .42f, 6.5f, GRAPHITE);
        s.box(0, 2.45f, 0, 5.71f, .09f, 5.8f, heat);
        s.box(0, 2.56f, 0, 5.39f, .14f, 5.56f, IRON);
        var pose = s.pose();
        for (int end : SIDES) {
            for (int i = -4; i <= 4; i++) {
                pose.pushPose();
                pose.translate(i * .57f, die + .8f, end * 2.62f);
                pose.mulPose(Axis.ZP.rotation(-.53f));
                s.box(0, 0, 0, .28f, .56f, .042f, GOLD);
                pose.popPose();
            }
            if (s.detail()) {
                for (int i = -3; i <= 3; i++) {
                    s.box(.7f * i, die + 1.35f, end * 2.49f, .15f, .15f, .08f, SILVER);
                    s.box(.77f * i, 2.21f, end * 3.27f, .58f, .19f, .06f, IRON);
                }
            }
        }
        if (!s.active()) return;
        // Contact starts when the hammer reaches the hot stock. It stays flattened on release.
        float squash = phase < .42f ? Math.max(0, (3.4f - die) / .48f) : 1;
        float feed = 4.5f * (smooth((phase - .77f) / .23f) + smooth(phase / .22f) - 1);
        float start = Math.max(-2.78f, feed - 1.6f);
        float end = Math.min(2.78f, feed + 1.6f);
        if (end > start) {
            float width = 2.91f + 1.48f * squash;
            float height = .77f - .48f * squash;
            float z = (end + start) * .5f;
            s.box(0, 2.63f + height * .5f, z, width, height, end - start, 0xff6812);
            s.box(0, 2.63f + height * .58f, z, width + .04f, height * .5f, end - start + .03f, 0xffed76);
            s.box(0, 2.62f + height, z, width - .22f, .025f, end - start, 0xffbc2f);
        }
        if (phase > .41f && phase < .71f) {
            float f = (phase - .41f) / .30f;
            s.box(0, 2.8f, 0, 4.5f + f * 2, .5f, 3.54f + f * 2, GOLD, (int) (135 * (1 - f)));
            if (s.detail()) for (int i = 0; i < 42; i++) {
                float a = i * 2.4f;
                float r = f * (1 + i % 4 * .2f);
                float y = 2.77f + sin(f * TAU / 2) * (.28f + i % 7 * .29f);
                s.box(cos(a) * (1.72f + r), y, sin(a) * (1.69f + r), .075f, .09f + .2f * f,
                        .075f, i % 3 == 0 ? 0xff7118 : 0xfff0a3, (int) (255 * (1 - f * f)));
            }
        }
    }

    private static void wheel(Scene s, int side, float phase, int heat) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(side * 5.5f, 7, 3.5f);
        s.box(0, 0, .31f, 1.88f, 1.88f, .62f, GRAPHITE);
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation(side * phase * TAU));
        // Six spokes drive the bronze gear. The eccentric pin turns with the spindle.
        int n = s.detail() ? 24 : 12;
        float span = 4.77f * (float) Math.tan(Math.PI / n);
        for (int i = 0; i < n; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(i * TAU / n));
            s.box(0, 2.37f, .94f, span, .52f, .92f, GRAPHITE);
            s.box(0, 2.37f, 1.42f, span, .32f, .14f, i % 6 == 0 ? BRASS : COPPER);
            s.box(0, 2.70f, .94f, .33f, .28f, .77f, IRON);
            if (i % (n / 6) == 0) {
                s.box(0, 1.42f, .93f, .48f, 1.67f, .6f, IRON);
                s.box(0, 1.52f, 1.24f, .22f, 1.21f, .065f, COPPER);
                if (s.detail()) s.box(0, 2.36f, 1.52f, .15f, .15f, .08f, SILVER);
            }
            if (s.detail()) s.box(0, 2.14f, 1.40f, .51f, .08f, .14f, heat);
            pose.popPose();
        }
        s.box(0, 0, .96f, 1.57f, 1.57f, 1.07f, IRON);
        s.box(0, 0, 1.48f, 1.31f, 1.31f, .27f, BRASS);
        s.box(0, 0, 1.67f, 1.05f, 1.05f, .20f, GRAPHITE);
        s.box(0, 0, 1.8f, .69f, .69f, .16f, heat);
        s.box(.95f, 0, 1.51f, .42f, .42f, .52f, SILVER);
        pose.popPose();
        pose.popPose();
    }

    static void laser(Scene s) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 0, 1);
        int light = s.active() ? CYAN : 0x275782;
        float phase = s.t() * .25f % 1;
        float belt = smooth((phase - .68f) / .32f);
        s.box(0, 2.15f, 0, 28.8f, .3f, 4.74f, INK);
        for (int end : SIDES) {
            s.box(0, 2.34f, end * 2.18f, 28.84f, .35f, .42f, STEEL);
            s.box(0, 2.33f, end * 2.4f, 28.6f, .11f, .04f, light);
            s.box(0, 7.79f, end * 1.32f, 28.8f, .42f, .54f, DARK);
            s.box(0, 7.72f, end * 1.6f, 28.68f, .18f, .04f, BLUE);
        }
        // The pallets advance one full station together after the heads retract.
        int spacing = s.detail() ? 1 : 2;
        for (int i = -14; i <= 13; i += spacing) {
            float x = i + .5f * spacing + (10 * belt % spacing);
            if (x + .42f * spacing < 14.45f)
                s.box(x, 2.37f, 0, .84f * spacing, .14f, 3.92f, DARK);
        }
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.translate((i - 1) * 10, 0, 0);
            float progress = smooth((phase - .09f) / .5f);
            float height = 2.91f + (i + progress) * .40f;
            if (s.active()) {
                float exit = i == 2 ? 1 - smooth(belt * 2.6f) : 1;
                if (exit > 0) pallet(s, 10 * belt, exit, i + progress);
                if (i == 0 && belt > .62f) pallet(s, 10 * (belt - 1), smooth((belt - .62f) / .38f), 0);
            }
            optics(s, i, phase, height, light);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void pallet(Scene s, float x, float scale, float progress) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(x, 2.44f, 0);
        pose.scale(scale, scale, scale);
        s.box(0, .11f, 0, 3.94f, .22f, 3.78f, INK);
        s.box(0, .25f, 0, 3.71f, .10f, 3.59f, STEEL);
        s.box(0, .385f, 0, 3.25f, .17f, 2.94f, 0xe59a50);
        for (int end : SIDES) {
            s.box(0, .13f, end * 1.9f, 2.85f, .062f, .05f, CYAN);
            for (int side : SIDES)
                s.box(side * 1.69f, .48f, end * 1.5f, .36f, .58f, .58f, EDGE);
        }
        // Deposit the copper traces, dielectric and blue optical cover in succession.
        for (int i = 0; i < 3 && i < progress; i++) {
            float h = .4f * Math.min(1, progress - i);
            float y = .47f + i * .4f + h / 2;
            s.box(0, y, 0, 3.11f - .22f * i, h, 2.71f - .21f * i,
                    i == 0 ? 0x117d87 : i == 1 ? INK : BLUE);
            s.box(0, y, 0, 3.14f - .22f * i, h * .21f, 2.75f - .21f * i, i == 0 ? BRASS : CYAN);
            if (s.detail() && i == 1) for (int k = -4; k <= 4; k++)
                s.box(k * .29f, y, 0, .12f, h * .85f, 2.64f, BRASS);
        }
        pose.popPose();
    }

    private static void optics(Scene s, int station, float phase, float height, int light) {
        var pose = s.pose();
        float lowered = smooth(phase * 10) * (1 - smooth((phase - .58f) * 10));
        float dx = .98f * sin(TAU * (phase * 3 + station / 3f)) * lowered;
        float dz = .68f * cos(TAU * (phase * 5 - station / 3f)) * lowered;
        // Return to a common parked angle before the next pallet enters the bay.
        height -= .4f * smooth((phase - .61f) / .16f);
        int laser = station == 0 ? 0x42caff : station == 1 ? 0x58fff0 : 0x9284ff;
        boolean firing = s.active() && phase > .076f && phase < .61f;
        pose.pushPose();
        pose.translate(dx, 0, 0);
        s.box(0, 7.34f, 0, 6.29f, .48f, 3.51f, DARK);
        s.box(0, 7.36f, 0, 6.56f, .25f, 3.62f, CERAMIC);
        for (int end : SIDES) {
            s.box(0, 7.36f, end * 1.83f, 3.74f, .17f, .06f, BLUE);
            for (int i = 0; i <= station; i++)
                s.box((i - station * .5f) * .54f, 7.36f, end * 1.87f, .36f, .14f, .05f, light);
        }
        pose.translate(0, 0, dz * .48f);
        for (int i = -1; i <= 1; i++) {
            float x = i * 2.49f;
            float y = (i == 0 ? 5.86f : 6.09f) - .61f * lowered;
            s.box(x, (7.10f + y) * .5f, 0, .66f, 7.1f - y, .83f, STEEL);
            pose.pushPose();
            pose.translate(x, y, 0);
            // Orient each objective and its beam on the same axis all the way to the focal point.
            float rise = y - height, reach = dz * .52f;
            float vertical = (float) Math.hypot(reach, rise);
            pose.mulPose(Axis.XP.rotation(-(float) Math.atan2(reach, rise)));
            pose.mulPose(Axis.ZP.rotation(-(float) Math.atan2(x, vertical)));
            float w = i == 0 ? 1.68f : 1.1f;
            s.box(0, .48f, 0, w, .71f, w, CERAMIC);
            s.box(0, .14f, 0, w + .08f, .21f, w + .08f, BLUE);
            s.box(0, -.12f, 0, w * .77f, .31f, w * .77f, INK);
            s.box(0, -.31f, 0, w * .58f, .14f, w * .58f, firing ? laser : light);
            if (s.detail()) {
                for (int end : SIDES) {
                    s.box(0, .49f, end * (w * .5f + .01f), w * .60f, .32f, .05f, INK);
                    s.box(0, .49f, end * (w * .5f + .04f), w * .4f, .11f, .04f, light);
                }
            }
            if (firing) {
                float length = (float) Math.hypot(x, vertical) - .38f;
                float center = -.38f - length * .5f;
                s.box(0, center, 0, .061f, length, .061f, 0xffffff);
                s.box(0, center, 0, .145f, length, .145f, laser, 133);
                if (s.detail()) s.box(0, center, 0, .29f, length, .29f, laser, 40);
            }
            pose.popPose();
        }
        if (firing) {
            pose.translate(0, height, dz * .52f);
            s.box(0, .08f, 0, .3f, .19f, .3f, 0xffffff);
            s.box(0, .10f, 0, .76f, .38f, .76f, laser, 77);
            if (s.detail()) for (int j = 0; j < 11; j++) {
                float f = (s.t() * 2.9f + j * .18f) % 1;
                s.box(cos(j * 2.4f) * f, f * (1.3f - .72f * f), sin(j * 2.4f) * f,
                        .05f, .11f, .05f, (j & 1) == 0 ? CERAMIC : CYAN, (int) (255 * (1 - f)));
            }
        }
        pose.popPose();
    }
}
