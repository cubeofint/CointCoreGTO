package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;
import static Crazer.cubeofinterest.cointcoregto.industry.ZenithFlight.ease;

/** Exterior fittings on the four permanent diagonal ribs of the launch tower. */
final class ZenithTower {
    private static final int GRAPHITE = 0x383e44, TITANIUM = 0x959fa4, IVORY = 0xe2e6df;
    private static final int ICE = 0xe7fcff, RED = 0xff241a;
    // Keep the lettering visible past the widest part of the outer blades at y = 26.
    private static final float POST = 14.56f, FACE = POST + 1.55f;

    private ZenithTower() {}

    static void render(Scene s, Scene upper, float t, float lift, int tint, VertexConsumer skins) {
        float power = ease(7, 10, t) - ease(23, 28.7f, t);
        // The deck pulls the lights forward on ascent and back on the return stroke.
        // All independent periods divide the renderer's two-hour clock.
        float chase = ((s.t() % 3) * 8 + lift * .35f) % 24;
        float phase = s.t() % 20 / 20;
        float flash = flash(s.t() % 2);
        for (int x : SIDES) for (int z : SIDES) {
            // One nameplate and one service car per elevation. Swap the two faces
            // around each corner without rotating or allocating a pose per rib.
            boolean front = x == z;
            foot(s, skins, x, z, tint, chase, power);
            nameplate(s, skins, x, z, front);
            strip(s, x, z, POST + 1.51f, 18, 36, tint, chase, power);
            float travel = .5f - .5f * cos(TAU * (phase + (x > 0 ? .5f : 0) + (front ? .25f : 0)));
            serviceLift(s, skins, x, z, !front, ease(.045f, .955f, travel), tint);
            strip(s, x, z, 13.34f, 39, 55, tint, chase, power);
            // The outermost orange lamps in ZenithLayout.crown end at y = 64.
            beacon(upper, skins, x, z, true, flash);
            beacon(upper, skins, x, z, false, flash);
        }
    }

    // Follow the three steps in the outside corner, leaving the swept blades exposed.
    private static void foot(Scene s, VertexConsumer skins, int x, int z, int tint, float chase, float power) {
        for (int i = 0; i < 3; i++) {
            float center = 16.6f - i, edge = center + 1.06f;
            float low = i == 0 ? 3 : 4 + 4 * i, high = i == 2 ? 18 : 8 + 4 * i;
            float y = (low + high) * .5f, height = high - low;
            s.box(x * center, y, z * center, 2.12f, height, 2.12f, GRAPHITE);
            ZenithPanel.PANEL.face(s, skins, z, x * (center - .1f), y, z * (edge + .03f), 1.85f, height - .16f);
            ZenithPanel.PANEL.side(s, skins, x, x * (edge + .03f), y, z * (center - .1f), 1.85f, height - .16f);
            if (s.detail()) strip(s, x, z, edge, low, high, tint, chase, power);
        }
    }

    private static void nameplate(Scene s, VertexConsumer skins, int x, int z, boolean front) {
        s.box(x * POST, 27, z * POST, 3.02f, 18, 3.02f, GRAPHITE);
        panel(s, skins, ZenithPanel.SIGN, front, x, z, POST - .08f, 26.16f, FACE, 2.56f, 15.36f);
        panel(s, skins, ZenithPanel.COINT, front, x, z, POST - .08f, 34.93f, FACE, 2.68f, 1.34f);
        for (int i = 0; i < 3; i++) {
            float y = 21 + 6 * i;
            panel(s, skins, ZenithPanel.PANEL, !front, x, z, POST - .09f, y, FACE, 2.71f, 5.84f);
            if (s.detail()) {
                ZenithPanel.PANEL.face(s, skins, -z, x * POST, y, z * (POST - 1.55f), 2.87f, 5.84f);
                ZenithPanel.PANEL.side(s, skins, -x, x * (POST - 1.55f), y, z * POST, 2.87f, 5.84f);
            }
        }
        // The return at the middle bearing ties the sign and lift into the core at (11,11).
        s.box(x * 12.61f, 37.5f, z * 12.61f, 4.26f, 3, 4.26f, TITANIUM);
        ZenithPanel.LOUVERS.face(s, skins, z, x * 12.61f, 37.5f, z * 14.78f, 4.04f, 2.03f);
        ZenithPanel.LOUVERS.side(s, skins, x, x * 14.78f, 37.5f, z * 12.61f, 4.04f, 2.03f);
        if (s.detail()) {
            s.box(x * 12.95f, 26.5f, z * 12.95f, 2.08f, 1.86f, 2.08f, GRAPHITE);
            for (int end : SIDES) s.box(x * POST, 27 + end * 9, z * POST, 3.27f, .34f, 3.27f, IVORY);
            box(s, front, x, z, POST - .08f, 34.03f, FACE, 2.67f, .09f, .13f, TITANIUM);
        }
    }

    private static void serviceLift(Scene s, VertexConsumer skins, int x, int z, boolean front,
                                    float travel, int tint) {
        // The backing reaches in to 10.42 on both axes, overlapping the corner
        // blocks at (11,11) below the upper step and (10,10) above it.
        s.box(x * 11.88f, 47, z * 11.88f, 2.92f, 16, 2.92f, GRAPHITE);
        panel(s, skins, ZenithPanel.RAIL, front, x, z, 11.84f, 47, 13.38f, 2.61f, 15.85f);
        for (int i = 0; i < 3; i++) {
            panel(s, skins, ZenithPanel.PANEL, !front, x, z, 11.79f, 39 + (i + .5f) * 16 / 3,
                    13.38f, 2.61f, 5.17f);
        }
        float y = 40.94f + 12.12f * travel;
        box(s, front, x, z, 11.84f, y, 14.13f, 2.39f, 2.41f, 1.6f, TITANIUM);
        panel(s, skins, ZenithPanel.CAR, front, x, z, 11.84f, y, 14.97f, 2.32f, 2.32f);
        if (!s.detail()) return;

        float roof = y + 1.31f;
        box(s, front, x, z, 11.84f, (roof + 54.52f) * .5f, 13.88f, .13f, 54.52f - roof, .13f, INK);
        for (int end : SIDES) {
            box(s, front, x, z, 11.84f + end * 1.18f, 47, 13.43f, .14f, 15.36f, .19f, IVORY);
            box(s, front, x, z, 11.84f, 47 + end * 7.72f, 13.72f, 2.91f, .42f, 1.01f, TITANIUM);
            box(s, front, x, z, 11.84f, y + end * 1.21f, 14.13f, 2.55f, .23f, 1.77f, GRAPHITE);
            box(s, front, x, z, 11.84f, y + end * 1.22f, 15.02f, 1.78f, .105f, .1f, tint);
            float lateral = 11.84f + end * 1.23f;
            if (front) ZenithPanel.VENT.side(s, skins, end * x, x * lateral, y, z * 14.19f, 1.41f, 1.52f);
            else ZenithPanel.VENT.face(s, skins, end * z, x * 14.19f, y, z * lateral, 1.41f, 1.52f);
        }
    }

    private static float flash(float seconds) {
        // Two short strobes followed by a long dark interval.
        float distance = Math.min(Math.abs(seconds - .15f), Math.abs(seconds - .45f));
        return 1 - ease(.025f, .14f, distance);
    }

    private static void beacon(Scene s, VertexConsumer skins, int x, int z, boolean front, float flash) {
        int lens = 0x710909 + ((int) (142 * flash) << 16) + ((int) (41 * flash) << 8) + (int) (27 * flash);
        box(s, front, x, z, 9, 64.68f, 15, .81f, s.detail() ? .66f : 1.36f, .81f, lens);
        if (s.detail()) {
            box(s, front, x, z, 9, 64.18f, 15, 1.04f, .4f, 1.04f, GRAPHITE);
            box(s, front, x, z, 9, 65.05f, 15, .89f, .14f, .89f, TITANIUM);
            panel(s, skins, ZenithPanel.BEACON, front, x, z, 9, 63.53f, 15.53f, .92f, .92f);
            if (flash > 0) {
                int alpha = Math.round(158 * flash);
                glow(s, front, x, z, 9, 15.45f, 1.69f, 63.97f, 64.68f, RED, 0, alpha);
                glow(s, front, x, z, 9, 15.45f, 1.69f, 64.68f, 65.39f, RED, alpha, 0);
            }
        }
    }

    // Each run is at most 18 blocks long, so only one six-block tail can
    // overlap it at a time. Clip the gradient at each physical break in the rib.
    private static void strip(Scene s, int x, int z, float edge, float low, float high,
                              int tint, float chase, float power) {
        float head = chase + 24 * (float) Math.ceil((low - chase) / 24);
        float a = Math.max(low, head - 6), b = Math.min(high, head);
        int base = (int) (143 + 78 * power);
        for (int face : SIDES) {
            boolean front = face > 0;
            glow(s, front, x, z, edge - .105f, edge + .043f, .19f, low, high, tint, base, base);
            if (b <= a) continue;
            int bottom = Math.round((6 + a - head) * 42), top = Math.round((6 + b - head) * 42);
            glow(s, front, x, z, edge - .105f, edge + .064f, .2f, a, b, ICE, bottom, top);
            if (s.detail()) glow(s, front, x, z, edge - .22f, edge + .076f, .43f, a, b, tint, bottom / 3, top / 3);
        }
    }

    // u measures across the face from the shaft axis, v measures outwards.
    private static void panel(Scene s, VertexConsumer skins, ZenithPanel texture, boolean front,
                              int x, int z, float u, float y, float v, float width, float height) {
        if (front) texture.face(s, skins, z, x * u, y, z * v, width, height);
        else texture.side(s, skins, x, x * v, y, z * u, width, height);
    }

    private static void box(Scene s, boolean front, int x, int z, float u, float y, float v,
                            float width, float height, float depth, int color) {
        if (front) s.box(x * u, y, z * v, width, height, depth, color);
        else s.box(x * v, y, z * u, depth, height, width, color);
    }

    private static void glow(Scene s, boolean front, int x, int z, float u, float v, float width,
                             float low, float high, int color, int bottom, int top) {
        float cx = x * (front ? u : v), cz = z * (front ? v : u);
        float dx = front ? z * width * .5f : 0, dz = front ? 0 : -x * width * .5f;
        vertex(s, cx - dx, low, cz - dz, color, bottom);
        vertex(s, cx + dx, low, cz + dz, color, bottom);
        vertex(s, cx + dx, high, cz + dz, color, top);
        vertex(s, cx - dx, high, cz - dz, color, top);
    }

    private static void vertex(Scene s, float x, float y, float z, int color, int alpha) {
        s.buffer().vertex(s.pose().last().pose(), x, y, z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }
}
