package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** A deterministic 30-second trip. Every pose can be reconstructed when the chunk comes into view. */
final class ZenithAnimation {
    private static final int IVORY = 0xe9f3ff, ICE = 0x9fffff, CYAN = 0x13dfff, BLUE = 0x267dff;
    private static final int GOLD = 0xffc044, ORANGE = 0xfa731b, OXIDE = 0x973b15, NAVY = 0x193b60;
    private static final float GUIDE = 4.42f, PARK = 12.75f, SKY = 135.25f;
    private static final int SEGMENTS = 48;
    private static final float[] X = new float[SEGMENTS + 1], Z = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            X[i] = cos(TAU * i / SEGMENTS);
            Z[i] = sin(TAU * i / SEGMENTS);
        }
    }

    private ZenithAnimation() {}

    static void render(Scene s, float elapsed) {
        float t = elapsed >= 0 && elapsed < 30 ? elapsed : -1;
        float charge = smooth(10, 14, t) * (1 - smooth(22, 25, t));
        float travel = height(t);
        float pickup = smooth(3, 6.7f, t);
        float clamps = smooth(7, 9.5f, t) * (1 - smooth(23, 26, t));
        int lamp = t < 0 ? CYAN : t < 10 ? (sin(t * TAU) > 0 ? GOLD : ORANGE) : ICE;
        cables(s, t, travel, lamp);
        for (int side : SIDES) {
            s.pose().pushPose();
            if (side == -1) s.pose().mulPose(Axis.YP.rotation(TAU / 2));
            loader(s, pickup * (1 - smooth(7.5f, 10, t)), smooth(21, 23, t) - smooth(27, 29, t), lamp);
            // After delivery the next cassette slides out through the hangar shutter.
            if (t < 23) cargo(s, PARK - (PARK - 2) * pickup, travel, lamp);
            else if (t > 24) cargo(s, PARK + 5 * (1 - smooth(24, 27, t)), 0, CYAN);
            s.pose().popPose();
        }
        if (t < 23 || t >= 27) {
            s.pose().pushPose();
            s.pose().translate(0, travel, 0);
            carriage(s, clamps, charge * smooth(0, 7, travel), lamp);
            s.pose().popPose();
        }
        collar(s, 16, 12, 10, t, travel);
        collar(s, 37, 10, 11, t, travel);
        collar(s, 55, 9, 12, t, travel);
        if (t > 13.5f && t < 18) steam(s, t - 13.5f);
        if (t >= 23 && t < 27) arrival(s, (t - 23) / 4);
        if (t >= 10 && t < 27) {
            var light = new Light(s.pose().last().pose(), ZenithLightLayer.vertices());
            light.accelerator(t - 10, 16, 12, travel);
            light.accelerator(t - 11, 37, 10, travel);
            light.accelerator(t - 12, 55, 9, travel);
            if (t >= 14 && t < 23) light.trail(t, travel);
            if (t >= 23) light.pulse((t - 23) / 4);
        }
    }

    private static float smooth(float start, float end, float t) {
        float u = Math.max(0, Math.min(1, (t - start) / (end - start)));
        return u * u * (3 - 2 * u);
    }

    // Match position and velocity at booster ignition. At 23s the cabin centre reaches SKY.
    private static float height(float t) {
        if (t < 14) return 0;
        if (t < 18) return .75f * (t - 14) * (t - 14);
        if (t < 23) {
            float u = t - 18;
            return 12 + u * (6 + u * (2 + .29f * u));
        }
        if (t < 27) return SKY - 7;
        return 14.25f * (30 - t) * (30 - t);
    }

    private static void cables(Scene s, float t, float travel, int lamp) {
        for (int a : SIDES) for (int b : SIDES) {
            float x = GUIDE * a, z = GUIDE * b;
            s.box(x, 109.5f, z, .29f, 213, .29f, DARK);
            s.box(x, 109.5f, z + .14f * b, .105f, 213, .07f, EDGE);
            s.box(x, 229, z, .28f, 26, .28f, STEEL, 110);
            s.box(x, 255, z, .27f, 26, .27f, STEEL, 43);
            if (t >= 0) {
                float phase = (t * (t < 23 ? 8 : -8) + 256) % 16;
                for (int i = 0; i < 7; i++) {
                    float y = 5 + phase + 16 * i;
                    s.box(x, y, z, .38f, 1.4f, .38f, lamp);
                    if (s.detail()) s.box(x, y, z, .6f, 2.4f, .6f, CYAN, 63);
                }
            }
        }
        // The two counterweights run on the outboard diagonal, clear of the cargo deck.
        for (int side : SIDES) {
            float x = side * 5.84f;
            float y = 59 - 51 * smooth(0, 100, travel);
            s.box(x, 33, x, .2f, 60, .2f, STEEL);
            s.box(x, y, x, .8f, 5.4f, .8f, NAVY);
            for (int j : SIDES) {
                s.box(x, y + j * 2, x, .99f, .92f, .99f, IVORY);
                s.box(x, y + j * 1.4f, x, .92f, .25f, .92f, lamp);
            }
        }
    }

    /** One telescopic ram on each side drives a cassette over the fixed rollers. */
    private static void loader(Scene s, float stroke, float raised, int lamp) {
        float y = 6.97f + raised * 3.32f;
        float ram = PARK + 2.27f - stroke * (PARK - 2);
        s.box(10.43f, 3.64f, 0, 10.1f, 1.2f, 6.64f, NAVY);
        s.box(10.43f, 4.45f, 0, 10.1f, .42f, 6.48f, INK);
        for (int sign : SIDES) {
            s.box(10.43f, 4.16f, sign * 3.5f, 10.1f, 1.15f, .61f, STEEL);
            s.box(10.43f, 4.38f, sign * 3.82f, 9.85f, .19f, .09f, lamp);
            s.box((ram + 15.48f) / 2, y, sign * 1.9f, 15.48f - ram, .63f, .63f, STEEL);
            s.box((ram + 15.48f) / 2 + (15.48f - ram) * .25f, y, sign * 1.9f,
                    (15.48f - ram) / 2, .92f, .92f, DARK);
        }
        if (s.detail()) for (int i = 0; i < 12; i++)
            s.box(5.8f + i * .84f, 4.61f, 0, .51f, .33f, 6.23f, i % 3 == 0 ? GOLD : STEEL);
        s.box(ram, y, 0, .54f, 2.72f - raised * .74f, 5.83f, IVORY);
        s.box(ram, y, 0, .58f, 1.22f, 5.89f, DARK);
        s.box(ram, y, 0, .62f, .31f, 5.96f, lamp);
    }

    private static void cargo(Scene s, float x, float lift, int lamp) {
        cargoBox(s, x, lift + 7, 0, 3.7f, 4.24f, 6.27f, ORANGE);
        for (int side : SIDES) {
            float z = side * 3.16f;
            cargoBox(s, x, lift + 7, z, 3.92f, 4.36f, .34f, INK);
            cargoBox(s, x, lift + 7, z + side * .17f, 3.41f, 3.93f, .21f, GOLD);
            cargoBox(s, x, lift + 7, z + side * .29f, 2.72f, 2.41f, .17f, OXIDE);
            cargoBox(s, x, lift + 7, z + side * .36f, 2.44f, 2.14f, .2f, NAVY);
            cargoBox(s, x, lift + 7, z + side * .49f, .49f, 1.33f, .1f, IVORY);
            cargoBox(s, x, lift + 7, z + side * .5f, 1.37f, .42f, .1f, lamp);
            cargoBox(s, x, lift + 7, side * 1.67f, 3.88f, 4.32f, .42f, DARK);
            if (s.detail()) for (int end : SIDES) {
                cargoBox(s, x + end * 1.67f, lift + 7, side * 3.43f, .23f, 3.79f, .22f, IVORY);
                cargoBox(s, x, lift + 7 + end * 1.61f, side * 3.44f, 1.8f, .22f, .18f, INK);
            }
        }
    }

    // Clip the fresh cassette against the portal face instead of scaling or spawning it in view.
    private static void cargoBox(Scene s, float x, float y, float z, float w, float h, float d, int tint) {
        float left = x - w / 2, right = Math.min(15.48f, x + w / 2);
        if (right > left) s.box((left + right) / 2, y, z, right - left, h, d, tint);
    }

    private static void carriage(Scene s, float clamps, float charge, int lamp) {
        s.box(0, 3.58f, 0, 7.72f, .98f, 7.68f, NAVY);
        s.box(0, 4.12f, 0, 9.17f, .81f, 9.04f, INK);
        s.box(0, 4.61f, 0, 8.67f, .38f, 8.32f, EDGE);
        s.box(0, 10.77f, 0, 9.22f, .73f, 9.11f, NAVY);
        s.box(0, 11.25f, 0, 7.71f, .3f, 7.71f, IVORY);
        s.box(0, 11.66f, 0, 5.94f, .52f, 5.94f, DARK);
        s.box(0, 12.02f, 0, 3.24f, .27f, 3.24f, lamp);
        for (int a : SIDES) {
            // Compress the hydraulic clamp against each pallet before lift-off.
            float y = 10.08f - .62f * clamps;
            s.box(a * 2, y + .45f, 0, 1.13f, .9f, 4.94f, STEEL);
            s.box(a * 2, y, 0, 3.52f, .55f, 6.74f, INK);
            s.box(a * 2, y, 0, 2.67f, .24f, 6.85f, clamps >= 1 ? CYAN : GOLD);
            s.box(0, 4.12f, a * 4.54f, 7.58f, .31f, .14f, lamp);
            s.box(0, 10.74f, a * 4.57f, 6.69f, .35f, .12f, IVORY);
            for (int b : SIDES) {
                float x = a * GUIDE, z = b * GUIDE;
                s.box(x, 7.35f, z, .81f, 8.48f, .81f, DARK);
                s.box(x, 7.35f, z, .94f, 4.7f, .94f, IVORY);
                s.box(x, 7.35f, z + b * .48f, .45f, 4.31f, .15f, NAVY);
                s.box(x, 7.35f, z + b * .57f, .18f, 3.94f, .08f, lamp);
                for (int end : SIDES) {
                    float hub = 7.35f + end * 3.23f;
                    s.box(x, hub, z, 1.45f, 1.69f, 1.45f, STEEL);
                    s.box(x, hub, z, 1.52f, .78f, 1.52f, INK);
                    s.box(x, hub, z, 1.56f, .33f, 1.56f, lamp);
                }
                if (charge > 0) {
                    float tail = (.94f + .12f * sin(s.t() * 15 + a + 2 * b)) * charge;
                    s.box(x, 4.1f - 3 * tail, z, .59f, 6 * tail, .59f, ICE, 179);
                    s.box(x, 4.1f - 2 * tail, z, 1.21f, 4 * tail, 1.21f, CYAN, 61);
                }
            }
        }
        if (charge > 0) {
            float depth = charge * 4.35f;
            band(s, 3.35f, 3.15f, (int) (204 * charge), 3.35f - depth, 1.16f, 0, ICE, 4);
            band(s, 3.34f, 3.29f, (int) (104 * charge), 3.34f - depth * 1.4f, 2.41f, 0, CYAN, 0);
        }
    }

    private static void collar(Scene s, float y, float radius, float ignition, float t, float lift) {
        float power = smooth(ignition, ignition + 1.65f, t) * (1 - smooth(23, 26, t));
        float approach = 1 - smooth(0, 9, Math.abs(lift + 7 - y));
        int light = (int) (95 + 130 * power + 18 * sin(s.t() * 2 - ignition));
        int tint = t >= 0 && t < ignition ? GOLD : CYAN;
        var pose = s.pose();
        pose.pushPose();
        float spin = y == 37 ? -1 : 1;
        pose.mulPose(Axis.YP.rotation(spin * (.14f * s.t() + TAU * smooth(ignition, ignition + 12, t))));
        band(s, y - .39f, radius, light, y + .39f, radius, light, tint, 6);
        if (power > 0 || approach > 0) {
            band(s, y - .85f, radius + .26f, 0, y, radius - .11f, light / 2, BLUE, 0);
            band(s, y + .85f, radius + .26f, 0, y, radius - .11f, light / 2, BLUE, 0);
            pose.mulPose(Axis.YP.rotation(-spin * (2 * t)));
            float iris = radius - .36f - approach * (radius - 8.26f);
            float brightness = Math.max(power, approach);
            band(s, y - .15f, iris, (int) (240 * brightness), y + .15f, iris, (int) (203 * brightness), ICE, 4);
            if (approach > 0) {
                band(s, y, radius, 0, y, iris, (int) (192 * approach), CYAN, 4);
                band(s, y - .08f, 7.76f, (int) (245 * approach), y + .08f, 7.76f,
                        (int) (245 * approach), IVORY, 0);
            }
        }
        pose.popPose();
    }

    private static void steam(Scene s, float seconds) {
        int count = s.detail() ? 64 : 28;
        for (int i = 0; i < count; i++) {
            float age = (seconds - (i * 13 % 61) * .044f) / 1.8f;
            if (age <= 0 || age >= 1) continue;
            float a = i * 2.4f, size = .22f + 1.45f * age;
            float x = ((i & 1) == 0 ? 1 : -1) * (3.4f + 1.6f * age) + .66f * sin(a);
            float z = ((i & 2) == 0 ? 1 : -1) * (4.87f + age) + .56f * cos(a);
            s.box(x, 3.81f + age * (3.9f + 1.81f * cos(3 * a)), z, size, size, size, ICE,
                    (int) (121 * (1 - age)));
        }
    }

    private static void arrival(Scene s, float u) {
        float fade = 1 - u;
        int alpha = (int) (fade * 248);
        // Spreading shock front with a cool trailing skirt. Tall enough to see from the pad.
        float r = 6 + 45 * (1 - fade * fade);
        band(s, SKY, r, alpha, SKY, r - 1.3f, alpha, ICE, 0);
        band(s, SKY, r - 1.3f, alpha / 2, SKY - 1, r * .38f, 0, BLUE, 0);
        band(s, SKY - 4, r * .71f, alpha / 2, SKY - 1, r * .73f, 0, CYAN, 4);
        for (int i = 0; i < SEGMENTS; i++) {
            float distance = (6 + u * (i * 19 % 37)) * (1 + u);
            float v = SKY + sin(i * 5.2f) * u * 13 - u * u * 32;
            s.box(X[i] * distance, v, Z[i] * distance, .61f, 1 + u * 3, .61f,
                    i % 4 == 0 ? GOLD : ICE, alpha);
        }
    }

    // Radial gradients use the same local coordinates as the cabin. Keeping the glow on
    // a separate pass avoids dimming the sky, including when watching from below the pad.
    private record Light(Matrix4f matrix, VertexConsumer out) {
        void accelerator(float time, float y, float r, float lift) {
            if (time <= 0) return;
            float power = smooth(0, 1.4f, time) * (1 - smooth(11, 14, time));
            float near = 1 - smooth(0, 12, Math.abs(lift + 7 - y));
            float brightness = Math.max(power, near);
            if (brightness <= 0) return;
            float outer = r + 3.14f;
            float width = .22f + near * .33f;
            for (int side : SIDES) {
                cone(y, outer, brightness * .84f, y + side * width, outer, 0, ICE);
                cone(y, outer, brightness * .29f, y + side * (1.3f + near), outer + .54f, 0, CYAN);
                if (near > 0) cone(y, outer, near * .46f, y + side * .2f, outer + 4 * (1 - near), 0, GOLD);
            }
        }

        void trail(float t, float lift) {
            float power = smooth(0, 7, lift);
            float bottom = lift + 3.52f;
            float length = Math.min(lift, 6 + 25 * smooth(17, 22, t));
            cone(bottom, 2.92f, power * .78f, bottom - length, .02f, 0, CYAN);
            cone(bottom, 2.34f, power, bottom - .7f * length, .02f, 0, IVORY);
            cone(bottom, 3.41f, power * .46f, bottom - length, 4.4f, 0, BLUE);
            for (int i = 0; i < SEGMENTS; i += 2) {
                float drop = (t * 1.64f + i * .38197f) % 1;
                float r = 3.7f + drop * (i % 5) * .64f;
                float y = bottom - drop * length;
                stripe(i, r, .14f, y, y - 4.5f * power, power * (1 - drop), i % 6 == 0 ? GOLD : ICE);
            }
        }

        void pulse(float u) {
            float fade = 1 - u;
            float front = 6 + 45 * (1 - fade * fade);
            float hot = fade * fade;
            for (int side : SIDES) {
                cone(SKY, 5 * hot, hot, SKY + side * 11 * hot, 0, 0, IVORY);
                cone(SKY, 10 * hot, hot * .83f, SKY + side * 17 * hot, 0, 0, CYAN);
                cone(SKY, 1.34f * hot, hot, SKY + side * 51, 0, 0, ICE);
                cone(SKY, 2 * hot, hot, SKY + side * hot, 30, 0, ICE);
                cone(SKY, front, fade * .9f, SKY + side * 1.1f, front - .97f, 0, ICE);
                cone(SKY, front, fade * .45f, SKY + side * 2, front - 8, 0, BLUE);
            }
            for (int i = 0; i < SEGMENTS; i++) {
                float d = (6 + u * (i * 19 % 37)) * (1 + u);
                float y = SKY + sin(i * 5.2f) * u * 13 - u * u * 32;
                stripe(i, d, .41f, y, y + 2 + u * 8, fade, i % 4 == 0 ? GOLD : ICE);
            }
        }

        void stripe(int i, float r, float halfWidth, float bottom, float top, float alpha, int tint) {
            float x = X[i] * r, z = Z[i] * r;
            // Crossed planes remain visible from a tangent to the ring.
            for (int axis = 0; axis < 2; axis++) {
                float w = axis == 0 ? halfWidth : 0, d = axis == 0 ? 0 : halfWidth;
                vertex(x - w, bottom, z - d, tint, alpha);
                vertex(x + w, bottom, z + d, tint, alpha);
                vertex(x + w, top, z + d, tint, 0);
                vertex(x - w, top, z - d, tint, 0);
            }
        }

        void cone(float y, float r, float a, float y2, float r2, float a2, int color) {
            for (int i = 0; i < SEGMENTS; i++) {
                vertex(r * X[i], y, r * Z[i], color, a);
                vertex(r * X[i+1], y, r * Z[i+1], color, a);
                vertex(r2 * X[i+1], y2, r2 * Z[i+1], color, a2);
                vertex(r2 * X[i], y2, r2 * Z[i], color, a2);
            }
        }

        void vertex(float x, float y, float z, int color, float a) {
            out.vertex(matrix, x, y, z).color(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (a * 255)).endVertex();
        }
    }

    // One emissive quad per sector. Varying radius, height and opacity gives the
    // horizontal wavefronts and the vertical halos without a pose change per face.
    private static void band(Scene s, float y0, float r0, int a0, float y1, float r1, int a1, int tint, int gap) {
        for (int i = 0; i < SEGMENTS; i++) {
            if (gap != 0 && i % gap == 0) continue;
            point(s, i, y0, r0, tint, a0);
            point(s, i, y1, r1, tint, a1);
            point(s, i + 1, y1, r1, tint, a1);
            point(s, i + 1, y0, r0, tint, a0);
        }
    }

    private static void point(Scene s, int i, float y, float r, int color, int alpha) {
        s.buffer().vertex(s.pose().last().pose(), X[i] * r, y, Z[i] * r)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }
}
