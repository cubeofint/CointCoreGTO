package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.SIDES;
import static Crazer.cubeofinterest.cointcoregto.industry.ZenithFlight.ease;

/** Landing gear and the two service galleries facing the ends of the apron. */
final class ZenithPad {
    private static final int IVORY = 0xe5e9e3, EDGE = 0xb1b5b3, STEEL = 0x858b8c, DARK = 0x555a5c;
    private static final int GRAPHITE = 0x35383a, INK = 0x15191b, BRASS = 0xd8b066;
    private static final float SILL = 3.715f, NOSE = 4.91f, DOCK = 8.38f, LEAF = (DOCK - NOSE) * .5f;
    private static final float LEAD_X = 1.64f, GLAND = 9.44f;

    private ZenithPad() {}

    static void render(Scene s, float t, float lift, int lamp, VertexConsumer panels) {
        // The unloaded pistons follow the first metre of travel, then bleed down.
        // Raise them before the return and let the sill itself limit the stroke.
        float reach = .96f * (1 - ease(10.65f, 12.25f, t)) + 1.52f * ease(26, 27.55f, t);
        float stroke = Math.min(lift, reach);
        // Pull the plugs out in their slots before sliding the bridges away.
        float unplug = ease(7.4f, 8, t) - ease(29.6f, 30, t);
        float travel = 3.02f * (ease(8, 9.25f, t) - ease(28.7f, 29.6f, t));
        for (int face : SIDES) {
            bridge(s, panels, face, travel, lamp);
            for (int side : SIDES) {
                damper(s, panels, face, side, stroke, lamp);
                connector(s, panels, face, side, lift, travel + .42f * unplug, lamp);
            }
        }
    }

    // The lower belly leaves only 0.09 blocks of clearance. Catch the overhanging
    // rim instead, with a pair of guide pins beside each two-stage cylinder.
    private static void damper(Scene s, VertexConsumer panels, int face, int side, float stroke, int lamp) {
        float x = side * 2.85f, top = SILL + stroke;
        s.box(x, 3.115f, face * 4.99f, 1.48f, .23f, 2.12f, GRAPHITE);
        s.box(x, top - .135f, face * 4.88f, 1.3f, .27f, 1.86f, STEEL);
        if (!s.detail()) {
            s.box(x, (top + 2.95f) * .5f, face * 5.18f, .95f, top - 3.45f, 1.23f, EDGE);
            return;
        }

        float seal = 3.31f + stroke * .5f;
        s.box(x, (3.2f + seal) * .5f, face * 5.24f, 1.04f, seal - 3.2f, 1.29f, DARK);
        s.box(x, seal, face * 5.24f, 1.12f, .1f, 1.38f, BRASS);
        float length = top - .25f - seal;
        s.box(x, seal + length * .5f, face * 5.24f, .74f, length, .87f, EDGE);
        ZenithPanel.CHROME.face(s, panels, face, x, seal + length * .5f, face * 5.69f, .72f, length);
        for (int pin : SIDES) {
            s.box(x + pin * .42f, (top + 2.95f) * .5f, face * 4.27f, .22f, top - 3.45f, .28f, IVORY);
        }

        // Keep the head below the travelling cable bracket even at full extension.
        s.box(x, top - .02f, face * 5.39f, 1.16f, .48f, 1.06f, DARK);
        s.box(x, top + .09f, face * 5.41f, 1.21f, .095f, 1.03f, lamp);
        ZenithPanel.BEARING.face(s, panels, face, x, top - .02f, face * 5.94f, .46f, .46f);
        ZenithPanel.BEARING.side(s, panels, side, x + side * .665f, top - .02f, face * 5.4f, .45f, .45f);
        ZenithPanel.STRIPES.face(s, panels, face, x, 3.12f, face * 6.065f, 1.41f, .19f);
    }

    // Each fixed stairway houses two nested sections of tread plate. Their
    // joint moves half as far as the leading shoe, as do the outer rail collars.
    private static void bridge(Scene s, VertexConsumer panels, int face, float travel, int lamp) {
        float nose = NOSE + travel, span = DOCK - nose;
        float seam = nose + span * .5f;
        s.box(0, 3.88f, face * 9.29f, 2.48f, 1.76f, 1.82f, DARK);
        s.box(0, 4.325f, face * (nose + .43f), 3.68f, .2f, .76f, GRAPHITE);
        if (!s.detail()) {
            s.box(0, 4.53f, face * seam, 2.38f, .4f, span, STEEL);
            s.box(0, 3.44f, face * 11.07f, 2.25f, .88f, 1.74f, GRAPHITE);
            return;
        }

        // The entire leaf slides under its neighbour so the tread spacing never changes.
        float inner = nose + LEAF * .5f, outer = seam + LEAF * .5f;
        s.box(0, 4.56f, face * inner, 2.04f, .22f, LEAF, STEEL);
        s.box(0, 4.58f, face * outer, 2.25f, .29f, LEAF, EDGE);
        s.box(0, 4.51f, face * (nose + .09f), 2.38f, .42f, .18f, INK);
        // The narrow lip fits between the two sliding restraint shoes.
        s.box(0, 4.73f, face * (nose - .32f), .98f, .14f, .84f, IVORY);
        ZenithPanel.RIBS.roof(s, panels, 0, 4.68f, face * inner, 1.92f, LEAF, 1);
        ZenithPanel.RIBS.roof(s, panels, 0, 4.74f, face * outer, 2.11f, LEAF, 1.1f);
        ZenithPanel.STRIPES.roof(s, panels, 0, 4.745f, face * (nose + .09f), 2.32f, .18f, 1.2f);
        ZenithPanel.STRIPES.face(s, panels, -face, 0, 4.51f, face * (nose - .012f), 2.32f, .36f);
        for (int side : SIDES) {
            float x = side * 1.06f;
            s.box(x, 4.36f, face * inner, .22f, .25f, LEAF, EDGE);
            s.box(x, 4.36f, face * outer, .33f, .39f, LEAF, GRAPHITE);
            s.box(x, 4.36f, face * seam, .39f, .45f, .16f, BRASS);
            s.box(x, 4.66f, face * 9.29f, .16f, .26f, 1.84f, lamp);
            ZenithPanel.CHROME.side(s, panels, side, side * 1.18f, 4.36f, face * inner, LEAF, .23f);
        }
        ZenithPanel.GRILLE.roof(s, panels, 0, 4.775f, face * 9.29f, 1.91f, 1.76f, 1);
        for (int step = 0; step < 4; step++) {
            float height = (4 - step) * .352f, z = 10.42f + .44f * step;
            s.box(0, 3 + height * .5f, face * z, 2.26f, height, .44f, step % 2 == 0 ? GRAPHITE : DARK);
            ZenithPanel.STRIPES.face(s, panels, face, 0, 2.94f + height, face * (z + .235f), 2.21f, .095f);
        }
    }

    private static void connector(Scene s, VertexConsumer panels, int face, int side,
                                  float lift, float withdrawal, int lamp) {
        float x = side * LEAD_X, tip = 4.78f + withdrawal;
        s.box(x, 3.72f, face * 9.96f, .91f, 1.44f, .78f, GRAPHITE);
        if (s.detail()) {
            // Only the socket travels with the platform.
            s.box(x, 4 + lift, face * 4.645f, .6f, .44f, .27f, INK);
            ZenithPanel.BEARING.face(s, panels, face, x, 4 + lift, face * 4.795f, .42f, .42f);
            s.box(x, 4, face * (tip + .35f), .48f, .47f, .39f, IVORY);
            s.box(x, 4, face * (tip + .09f), .29f, .29f, .18f, BRASS);
            s.box(x, 4, face * (tip + .56f), .34f, .34f, .18f, DARK);
            s.box(x, 4, face * 9.52f, .38f, .38f, .16f, BRASS);
            s.box(x, 4.36f, face * 9.96f, .94f, .09f, .82f, lamp);
            ZenithPanel.VENT.face(s, panels, face, x, 3.72f, face * 10.365f, .79f, 1.05f);
        } else s.box(x, 4, face * (tip + .23f), .48f, .47f, .91f, IVORY);
        cable(s, side, face, tip + .63f);
    }

    // Pay the lead back into its gland as the plug retracts. Sweep the four
    // long faces of a single cable, sharing section positions without pose pushes.
    private static void cable(Scene s, int side, int face, float start) {
        var out = s.solid();
        var matrix = s.pose().last().pose();
        int steps = s.detail() ? 6 : 2;
        float run = (s.detail() ? GLAND : 9.59f) - start;
        float x = side * LEAD_X, y = 4, z = face * start;
        for (int i = 1; i <= steps; i++) {
            float u = (float) i / steps, bend = 4 * u * (1 - u) * run;
            float nx = side * (LEAD_X + .13f * bend), ny = 4 - .18f * bend, nz = face * (start + run * u);
            for (int wall = 0; wall < 4; wall++) {
                int color = wall == 0 ? INK : wall == 1 ? BRASS : GRAPHITE;
                for (int j = 0; j < 4; j++) {
                    int p = Scene.FACES[wall * 4 + j];
                    float vx = ((p & 4) == 0 ? x : nx) + face * ((p & 1) == 0 ? -.1f : .1f);
                    float vy = ((p & 4) == 0 ? y : ny) + ((p & 2) == 0 ? -.1f : .1f);
                    out.vertex(matrix, vx, vy, (p & 4) == 0 ? z : nz)
                            .color(color >> 16 & 255, color >> 8 & 255, color & 255, 255)
                            .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                            .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
                }
            }
            x = nx;
            y = ny;
            z = nz;
        }
    }
}
