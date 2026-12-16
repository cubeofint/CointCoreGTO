package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** A flight normalized to 30 seconds. Every pose can be reconstructed when the chunk comes into view. */
final class ZenithAnimation {
    // Echo the receiving crane in the hub. Reserve colour for signal lamps and active fields.
    private static final int IVORY = 0xe5e9e3, EDGE = 0xb1b5b3, STEEL = 0x858b8c, DARK = 0x555a5c;
    private static final int GRAPHITE = 0x35383a, INK = 0x15191b, BRASS = 0xd8b066, FROST = 0xb9edff;
    private static final int[] SPECTRUM = {0x87cdc9, 0xafecdf, 0xf6fbea, 0xefd29a, 0xf6fbea, 0xbfe9ff, 0x8dbad1, 0x96cad2};
    private static final float GUIDE = 4.42f, PARK = 12.75f, SKY = 135.25f;
    private static final int SEGMENTS = 48;
    private static final float[] X = new float[SEGMENTS + 1], Z = new float[SEGMENTS + 1];
    private static final ZenithAnimation[] ANIMATIONS;
    static {
        ZenithTier[] tiers = ZenithTier.values();
        ANIMATIONS = new ZenithAnimation[tiers.length];
        for (ZenithTier tier : tiers) ANIMATIONS[tier.ordinal()] = new ZenithAnimation(tier);
        for (int i = 0; i <= SEGMENTS; i++) {
            X[i] = cos(TAU * i / SEGMENTS);
            Z[i] = sin(TAU * i / SEGMENTS);
        }
    }

    private final int rank, tint, ice, bloom;
    private final float rate;

    private ZenithAnimation(ZenithTier tier) {
        rank = tier.ordinal();
        tint = tier.color();
        ice = rank == 0 ? 0x9fffff : 0x7f7f7f + ((tint & 0xfefefe) >>> 1);
        bloom = rank == 0 ? 0x267dff : rank == 8 ? 0x755cff : tint;
        rate = tier.ticks() / 600f;
    }

    static void render(Scene s, float elapsed, ZenithTier tier, int loads) {
        render(s, elapsed, tier, loads, ZenithLightLayer.vertices());
    }

    static void render(Scene s, float elapsed, ZenithTier tier, int loads, VertexConsumer lights) {
        ANIMATIONS[tier.ordinal()].render(s, elapsed, loads, lights);
    }

    static void activation(Scene s, ZenithTier tier, float elapsed) {
        var fx = ANIMATIONS[tier.ordinal()];
        var light = fx.new Light(s.pose().last().pose(), ZenithLightLayer.vertices());
        light.activate(s,elapsed);
    }

    private void render(Scene s, float elapsed, int loads, VertexConsumer lights) {
        float t = elapsed >= 0 && elapsed < 30 ? elapsed : -1;
        float charge = smooth(10, 14, t) * (1 - smooth(22, 25, t));
        float travel = height(t);
        float pickup = smooth(3, 6.7f, t);
        float clamps = smooth(7, 9.5f, t) * (1 - smooth(23, 26, t));
        int lamp = t < 0 ? tint : t < 9.5f ? BRASS : rank == 0 ? ice : tint;
        var light = new Light(s.pose().last().pose(), lights);
        light.standby(s, t);
        cables(s, t, travel, lamp);
        for (int side : SIDES) {
            s.pose().pushPose();
            if (side == -1) s.pose().mulPose(Axis.YP.rotation(TAU / 2));
            loader(s, pickup * (1 - smooth(7.5f, 10, t)), smooth(21, 23, t) - smooth(27, 29, t), lamp);
            if (t >= 0 && t < 3) scan(s, t, lights);
            // After delivery the next cassette slides out through the hangar shutter.
            if (t < 23) cargo(s, PARK - (PARK - 2) * pickup, travel, lamp);
            else if (t > 24) cargo(s, PARK + 5 * (1 - smooth(24, 27, t)), 0, tint);
            s.pose().popPose();
        }
        if (t < 23 || t >= 27) {
            s.pose().pushPose();
            s.pose().translate(0, travel, 0);
            carriage(s, clamps, charge * smooth(0, 7, travel), lamp);
            if (rank >= 3 && t > 6.7f && t < 23) cargoTrain(s, t, travel, loads);
            s.pose().popPose();
        }
        collar(s, light, 16, 12, 10, t, travel);
        collar(s, light, 37, 10, 11, t, travel);
        collar(s, light, 55, 9, 12, t, travel);
        if (t > 13.5f && t < 18) steam(s, t - 13.5f);
        if (t >= 23 && t < 27) arrival(s, (t - 23) / 4);
        if (t >= 27 && t < 30) {
            // Second, softer pulse as the empty platform brakes and locks back into the bed.
            float brake = 1 - smooth(0, 30, travel);
            float intensity = brake * (1 - smooth(29.65f, 30, t));
            if (intensity > 0) {
                light.cone(3.12f, 7, intensity * .7f, 3.08f, 7 + 7 * brake, 0, ice);
                light.cone(3.17f, 7, intensity, 3.12f, 6, 0, tint);
            }
        }
        if (t >= 10 && t < 27) {
            if (rank != 0) light.upgrades(s, t, travel);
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
        return (SKY - 7) * (1 - smooth(27, 30, t));
    }

    private void cables(Scene s, float t, float travel, int lamp) {
        for (int a : SIDES) for (int b : SIDES) {
            float x = GUIDE * a, z = GUIDE * b;
            s.box(x, 109.5f, z, .29f, 213, .29f, DARK);
            s.box(x, 109.5f, z + .14f * b, .105f, 213, .07f, EDGE);
            s.box(x, 229, z, .28f, 26, .28f, STEEL, 110);
            s.box(x, 255, z, .27f, 26, .27f, STEEL, 43);
            if (t >= 0) {
                float phase = ((t < 23 ? t : 46 - t) * rate * 8) % 16;
                for (int i = 0; i < 7; i++) {
                    float y = 5 + phase + 16 * i;
                    s.box(x, y, z, .38f, 1.4f, .38f, lamp);
                    if (s.detail()) s.box(x, y, z, .6f, 2.4f, .6f, tint, 63);
                }
            }
        }
        // The two counterweights run on the outboard diagonal, clear of the cargo deck.
        for (int side : SIDES) {
            float x = side * 5.84f;
            float y = 59 - 51 * smooth(0, 100, travel);
            s.box(x, 33, x, .2f, 60, .2f, STEEL);
            s.box(x, y, x, .8f, 5.4f, .8f, GRAPHITE);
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
        s.box(10.43f, 3.64f, 0, 10.1f, 1.2f, 6.64f, GRAPHITE);
        s.box(10.43f, 4.45f, 0, 10.1f, .42f, 6.48f, INK);
        for (int sign : SIDES) {
            s.box(10.43f, 4.16f, sign * 3.5f, 10.1f, 1.15f, .61f, STEEL);
            s.box(10.43f, 4.38f, sign * 3.82f, 9.85f, .19f, .09f, lamp);
            s.box((ram + 15.48f) / 2, y, sign * 1.9f, 15.48f - ram, .63f, .63f, STEEL);
            s.box((ram + 15.48f) / 2 + (15.48f - ram) * .25f, y, sign * 1.9f,
                    (15.48f - ram) / 2, .92f, .92f, DARK);
        }
        if (s.detail()) for (int i = 0; i < 12; i++)
            s.box(5.8f + i * .84f, 4.61f, 0, .51f, .33f, 6.23f, i % 3 == 0 ? BRASS : STEEL);
        s.box(ram, y, 0, .54f, 2.72f - raised * .74f, 5.83f, IVORY);
        s.box(ram, y, 0, .58f, 1.22f, 5.89f, DARK);
        s.box(ram, y, 0, .62f, .31f, 5.96f, lamp);
    }

    // The two inspection heads rise from the side rails and retract before the rams extend.
    private void scan(Scene s, float t, VertexConsumer lights) {
        float u = smooth(0, 3, t);
        float power = smooth(0, .45f, t) * (1 - smooth(2.5f, 3, t));
        float x = PARK + 1.88f - 3.76f * u;
        var light = new Light(s.pose().last().pose(), lights);
        for (int side : SIDES) {
            float z = 3.65f * side;
            s.box(x, 4.4f + .44f * power, z, .81f, .32f, .28f, INK);
            s.box(x, 4.58f + .44f * power, z, .41f, .1f, .19f, ice);
            light.vertex(x, 5, z, ice, power);
            light.vertex(x, 9.32f, z, ice, power * .84f);
            light.vertex(x + .85f, 9.32f, z, tint, 0);
            light.vertex(x + .85f, 5, z, tint, 0);
            light.stripeAt(x, z, .058f, 5, 9.32f, power, IVORY);
        }
        light.vertex(x, 9.32f, -3.65f, ice, power);
        light.vertex(x, 9.32f, 3.65f, ice, power);
        light.vertex(x + .85f, 9.32f, 3.65f, tint, 0);
        light.vertex(x + .85f, 9.32f, -3.65f, tint, 0);
    }

    private void cargo(Scene s, float x, float lift, int lamp) {
        float y = lift + 7;
        cargoBox(s, x, y, 0, 3.7f, 4.16f, 6.38f, GRAPHITE);
        for (int side : SIDES) {
            cargoBox(s, x, y + side * 2.03f, 0, 3.92f, .3f, 6.98f, STEEL);
            cargoBox(s, x, y, side * 1.7f, 3.88f, 3.96f, .29f, DARK);
            cargoBox(s, x, y, side * 3.24f, 3.77f, 3.83f, .21f, DARK);
            // Repeat the broken white frame of the hub's freight containers.
            cargoBox(s, x, y, side * 3.38f, 2.12f, 2.13f, .14f, INK);
            cargoBox(s, x, y, side * 3.47f, .73f, .27f, .11f, lamp);
            for (int end : SIDES) {
                cargoBox(s, x + end * 1.71f, y, side * 3.29f, .37f, 3.99f, .41f, EDGE);
                cargoBox(s, x, y + end * .71f, side * 3.47f, .91f, .23f, .1f, IVORY);
                if (!s.detail()) continue;
                cargoBox(s, x + end * .71f, y, side * 3.47f, .23f, 1.11f, .1f, IVORY);
                cargoBox(s, x + end * 1.28f, y, side * 3.35f, .14f, 3.68f, .15f, GRAPHITE);
                cargoBox(s, x + end * 1.71f, y - 1.49f, side * 3.5f, .24f, .31f, .09f, lamp);
                cargoBox(s, x + end * 1.71f, y + 1.57f, side * 3.5f, .38f, .42f, .12f, INK);
                cargoBox(s, x, y + end * 1.51f, side * 3.37f, 2.07f, .19f, .12f, BRASS);
            }
        }
    }

    // Clip the fresh cassette against the portal face instead of scaling or spawning it in view.
    private static void cargoBox(Scene s, float x, float y, float z, float w, float h, float d, int tint) {
        float left = x - w / 2, right = Math.min(15.48f, x + w / 2);
        if (right > left) s.box((left + right) / 2, y, z, right - left, h, d, tint);
    }

    private void carriage(Scene s, float clamps, float charge, int lamp) {
        s.box(0, 3.58f, 0, 7.72f, .98f, 7.68f, GRAPHITE);
        s.box(0, 4.12f, 0, 9.17f, .81f, 9.04f, INK);
        s.box(0, 4.61f, 0, 8.67f, .38f, 8.32f, EDGE);
        s.box(0, 10.77f, 0, 9.22f, .73f, 9.11f, GRAPHITE);
        s.box(0, 11.25f, 0, 7.71f, .3f, 7.71f, IVORY);
        s.box(0, 11.66f, 0, 5.94f, .52f, 5.94f, DARK);
        s.box(0, 12.02f, 0, 3.24f, .27f, 3.24f, lamp);
        for (int a : SIDES) {
            // Compress the hydraulic clamp against each pallet before lift-off.
            float y = 10.08f - .62f * clamps;
            s.box(a * 2, y + .45f, 0, 1.13f, .9f, 4.94f, STEEL);
            s.box(a * 2, y, 0, 3.52f, .55f, 6.74f, INK);
            s.box(a * 2, y, 0, 2.67f, .24f, 6.85f, clamps >= 1 ? tint : BRASS);
            s.box(0, 4.12f, a * 4.54f, 7.58f, .31f, .14f, lamp);
            s.box(0, 10.74f, a * 4.57f, 6.69f, .35f, .12f, IVORY);
            for (int b : SIDES) {
                // The locking shoes telescope over the steel corner fittings, then close inwards.
                float depth = .57f + 1.68f * clamps;
                float jaw = (4.11f - .37f * clamps) * b;
                s.box(a * 3.65f, y, b * 3.61f, .53f, .47f, 1.48f, STEEL);
                s.box(a * 3.65f, y - depth * .5f, jaw, .42f, depth, .4f, GRAPHITE);
                s.box(a * 3.65f, y - depth, jaw, .6f, .46f, .43f, EDGE);
                s.box(a * 3.65f, y - depth, jaw + .23f * b, .34f, .16f, .09f, lamp);
                float x = a * GUIDE, z = b * GUIDE;
                s.box(x, 7.35f, z, .81f, 8.48f, .81f, DARK);
                s.box(x, 7.35f, z, .94f, 4.7f, .94f, IVORY);
                s.box(x, 7.35f, z + b * .48f, .45f, 4.31f, .15f, GRAPHITE);
                s.box(x, 7.35f, z + b * .57f, .18f, 3.94f, .08f, lamp);
                restraint(s, a, b, clamps, lamp);
                for (int end : SIDES) {
                    float hub = 7.35f + end * 3.23f;
                    s.box(x, hub, z, 1.45f, 1.69f, 1.45f, STEEL);
                    s.box(x, hub, z, 1.52f, .78f, 1.52f, INK);
                    s.box(x, hub, z, 1.56f, .33f, 1.56f, lamp);
                }
                if (charge > 0) {
                    float tail = (.94f + .12f * sin(s.t() * 15 + a + 2 * b)) * charge;
                    s.box(x, 4.1f - 3 * tail, z, .59f, 6 * tail, .59f, ice, 179);
                    s.box(x, 4.1f - 2 * tail, z, 1.21f, 4 * tail, 1.21f, tint, 61);
                }
            }
        }
        if (charge > 0) {
            float depth = charge * 4.35f;
            band(s, 3.35f, 3.15f, (int) (204 * charge), 3.35f - depth, 1.16f, 0, ice, 4);
            band(s, 3.34f, 3.29f, (int) (104 * charge), 3.34f - depth * 1.4f, 2.41f, 0, tint, 0);
        }
    }

    // The lower clevis rides along the sill while the cylinder pivots on the corner post.
    // Both stay outside the pallet track, leaving the central inspection marks visible.
    private static void restraint(Scene s, int side, int face, float clamps, int lamp) {
        float run = .83f + 2.15f * clamps, drop = 3.74f;
        float length = (float) Math.hypot(run, drop);
        float x = side * 3.99f, y = 8.29f, z = face * 4.46f;
        var pose = s.pose();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.ZP.rotation(-side * (float) Math.atan2(run, drop)));
        s.box(0, -length * .5f, 0, .28f, length, .32f, EDGE);
        s.box(0, -1.16f, 0, .53f, 2.32f, .54f, GRAPHITE);
        if (s.detail()) {
            s.box(0, -1.12f, .28f * face, .17f, 1.49f, .05f, IVORY);
            s.box(0, -2.13f, 0, .6f, .22f, .6f, BRASS);
        }
        pose.popPose();
        s.box(x - side * run, y - drop, z, .86f, .61f, .63f, DARK);
        if (s.detail()) s.box(x - side * run, y - drop, z + .33f * face, .56f, .16f, .06f, lamp);
    }

    // Each telescoping upper deck carries up to four lines from this flight's manifest.
    // The main pair of cassettes share the first line. UIV+ also has a retracting top plate.
    private void cargoTrain(Scene s, float t, float travel, int loads) {
        float base = 12.16f;
        int decks = Math.max(rank >= 5 ? 1 : 0, (loads + 2) / 4);
        for (int deck = 0; deck < decks; deck++) {
            float rise = smooth(6.7f + deck, 9.5f + deck, t) * (1 - smooth(95, 125, travel));
            if (rise < .001f) break;
            int cells = Math.min(4, loads - 1 - 4 * deck);
            float top = base + (cells == 0 ? 1.6f : 5.2f) * rise;
            for (int a : SIDES) for (int b : SIDES) {
                s.box(a * GUIDE, (base + top) / 2, b * GUIDE, .72f, top - base, .72f, STEEL);
                s.box(a * GUIDE, top - .38f * rise, b * GUIDE, 1.17f, .52f * rise, 1.17f, tint);
            }
            s.box(0, top - .44f * rise, 0, 9.38f, .88f * rise, 8.86f, GRAPHITE);
            s.box(0, top - .34f * rise, 0, 8.14f, .33f * rise, 9.11f, ice);
            if (cells == 0) s.box(0, base + .35f * rise, 0, 7.6f, .7f * rise, 7.6f, tint);
            for (int j = 0; j < cells; j++) {
                float x = 1.94f * (j - (cells - 1) * .5f), y = base + 2.16f * rise;
                int stripe = rank == 8 ? SPECTRUM[(deck * 4 + j) % 8] : tint;
                s.box(x, y, 0, 1.82f, 4.32f * rise, 7.48f, INK);
                s.box(x, y, 0, 1.53f, 3.78f * rise, 7.74f, IVORY);
                s.box(x, y, 0, 1.2f, 3.24f * rise, 7.92f, DARK);
                s.box(x, y, 0, .62f, 2.74f * rise, 8.1f, stripe);
            }
            base = top;
        }
    }

    private void collar(Scene s, Light fx, float y, float radius, float ignition, float t, float lift) {
        float power = smooth(ignition, ignition + 1.65f, t) * (1 - smooth(23, 26, t));
        float approach = 1 - smooth(0, 9, Math.abs(lift + 7 - y));
        int light = (int) (95 + 130 * power + 18 * sin(s.t() * 2 - ignition));
        int lamp = t >= 0 && t < ignition ? BRASS : tint;
        var pose = s.pose();
        pose.pushPose();
        float spin = y == 37 ? -1 : 1;
        fx.race(s, y + .5f, radius + 3.58f, spin, ignition, power, approach);
        pose.mulPose(Axis.YP.rotation(spin * (.14f * s.t() + TAU * smooth(ignition, ignition + 12, t))));
        band(s, y - .39f, radius, light, y + .39f, radius, light, lamp, 6);
        // Eight steel shoes bridge the breaks in the inner light band. Compression
        // uncovers the pale tips as the cabin passes the accelerator in either direction.
        if (s.detail()) for (int i = 0; i < SEGMENTS; i += 6) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(-(i + .5f) * TAU / SEGMENTS));
            float span = radius * .18f;
            s.box(radius + .16f, y, 0, .28f, 1.21f, span, GRAPHITE);
            s.box(radius + .2f, y, 0, .35f, .72f + .41f * approach, .7f * span, EDGE);
            s.box(radius + .2f, y, 0, .4f, .25f, span * .47f, i % 12 == 0 ? FROST : lamp);
            pose.popPose();
        }
        if (power > 0 || approach > 0) {
            band(s, y - .85f, radius + .26f, 0, y, radius - .11f, light / 2, bloom, 0);
            band(s, y + .85f, radius + .26f, 0, y, radius - .11f, light / 2, bloom, 0);
            pose.mulPose(Axis.YP.rotation(-spin * (2 * t * rate)));
            float iris = radius - .36f - approach * (radius - 8.26f);
            float brightness = Math.max(power, approach);
            band(s, y - .15f, iris, (int) (240 * brightness), y + .15f, iris, (int) (203 * brightness), ice, 4);
            if (approach > 0) {
                band(s, y, radius, 0, y, iris, (int) (192 * approach), tint, 4);
                band(s, y - .08f, 7.76f, (int) (245 * approach), y + .08f, 7.76f,
                        (int) (245 * approach), IVORY, 0);
            }
        }
        pose.popPose();
    }

    private void steam(Scene s, float seconds) {
        int count = s.detail() ? 64 : 28;
        for (int i = 0; i < count; i++) {
            float age = (seconds - (i * 13 % 61) * .044f) / 1.8f;
            if (age <= 0 || age >= 1) continue;
            float a = i * 2.4f, size = .22f + 1.45f * age;
            float x = ((i & 1) == 0 ? 1 : -1) * (3.4f + 1.6f * age) + .66f * sin(a);
            float z = ((i & 2) == 0 ? 1 : -1) * (4.87f + age) + .56f * cos(a);
            s.box(x, 3.81f + age * (3.9f + 1.81f * cos(3 * a)), z, size, size, size, ice,
                    (int) (121 * (1 - age)));
        }
    }

    private void arrival(Scene s, float u) {
        float fade = 1 - u;
        int alpha = (int) (fade * 248);
        // Spreading shock front with a cool trailing skirt. Tall enough to see from the pad.
        float r = 6 + 45 * (1 - fade * fade);
        band(s, SKY, r, alpha, SKY, r - 1.3f, alpha, ice, 0);
        band(s, SKY, r - 1.3f, alpha / 2, SKY - 1, r * .38f, 0, bloom, 0);
        band(s, SKY - 4, r * .71f, alpha / 2, SKY - 1, r * .73f, 0, tint, 4);
        for (int i = 0; i < SEGMENTS; i++) {
            float distance = (6 + u * (i * 19 % 37)) * (1 + u);
            float v = SKY + sin(i * 5.2f) * u * 13 - u * u * 32;
            s.box(X[i] * distance, v, Z[i] * distance, .61f, 1 + u * 3, .61f,
                    i % 4 == 0 ? BRASS : ice, alpha);
        }
    }

    // Radial gradients use the same local coordinates as the cabin. Keeping the glow on
    // a separate pass avoids dimming the sky, including when watching from below the pad.
    private final class Light {
        private final Matrix4f matrix;
        private final VertexConsumer out;

        Light(Matrix4f matrix, VertexConsumer out) {
            this.matrix = matrix;
            this.out = out;
        }

        // One quiet diagnostic sweep climbs the steel guides and the windows of
        // installed stages. Hand off to the stronger launch arcs as they energise.
        void standby(Scene s, float t) {
            float gain = 1 - smooth(8, 11, t) + smooth(26, 30, t);
            if (gain <= 0) return;
            float sweep = (s.t() % 8) * 10;
            float head = gain * smooth(10, 17, sweep) * (1 - smooth(60, 74, sweep));
            if (head > 0) for (int a : SIDES) for (int b : SIDES) {
                float x = (GUIDE + .16f) * a, z = (GUIDE + .18f) * b;
                stripeAt(x, z, .28f, sweep, sweep - 6, head * .68f, FROST);
                if (s.detail()) stripeAt(x, z, .47f, sweep, sweep + .9f, head * .39f, ice);
            }
            for (int stage = 0; stage < rank; stage++) {
                float y = ZenithLayout.FIRST_CORE + .5f + stage * ZenithLayout.STAGE_HEIGHT;
                float crest = 1 - smooth(0, 9, Math.abs(sweep - y));
                if (!s.detail() && crest <= 0) continue;
                float power = gain * (.17f + .56f * crest);
                int accent = rank == 8 ? SPECTRUM[stage] : ANIMATIONS[stage + 1].tint;
                for (int a : SIDES) for (int b : SIDES) {
                    float x = ZenithLayout.TOWER * a, z = ZenithLayout.TOWER * b;
                    for (int face : SIDES) {
                        float plane = face * .53f;
                        vertex(x - .46f, y - .86f, z + plane, accent, 0);
                        vertex(x + .46f, y - .86f, z + plane, accent, 0);
                        vertex(x + .46f, y + .33f, z + plane, FROST, power);
                        vertex(x - .46f, y + .33f, z + plane, FROST, power);
                        vertex(x + plane, y - .86f, z - .46f, accent, 0);
                        vertex(x + plane, y - .86f, z + .46f, accent, 0);
                        vertex(x + plane, y + .33f, z + .46f, FROST, power);
                        vertex(x + plane, y + .33f, z - .46f, FROST, power);
                    }
                }
            }
        }

        // Opposed running lights trace the outer lip. Leave breaks at the four
        // diagonal piers and keep the motion in wall-clock time even at MAX.
        void race(Scene s, float y, float r, float spin, float ignition, float power, float approach) {
            float angle = spin * (s.t() % 10) * TAU / 10 + ignition;
            float c = cos(angle), h = sin(angle);
            int step = s.detail() ? 1 : 2;
            for (int i = 0; i < SEGMENTS; i += step) {
                if (i % 12 >= 4 && i % 12 < 8) continue;
                int j = (2 * i + step) % SEGMENTS;
                float pulse = Math.max(0, c * X[j] + h * Z[j]);
                pulse *= pulse;
                pulse *= pulse;
                float glow = .18f + .45f * pulse + .19f * power + .16f * approach;
                float skirt = .47f + .62f * pulse + approach;
                float x = r * X[i], z = r * Z[i], nx = r * X[i+step], nz = r * Z[i+step];
                vertex(x, y, z, FROST, glow);
                vertex(nx, y, nz, FROST, glow);
                vertex(nx, y - skirt, nz, tint, 0);
                vertex(x, y - skirt, z, tint, 0);
                if (s.detail()) {
                    vertex(x, y, z, FROST, glow);
                    vertex(nx, y, nz, FROST, glow);
                    vertex(nx, y + .18f, nz, ice, glow * .32f);
                    vertex(x, y + .18f, z, ice, glow * .32f);
                }
            }
        }

        // These effects have no idle cost. Motion inside the fields uses real seconds so that
        // a MAX flight does not turn the indicator lights and spirals into a tenfold strobe.
        void upgrades(Scene s, float t, float lift) {
            float power = smooth(10, 13, t) * (1 - smooth(21, 25, t));
            if (power <= 0) return;
            float seconds = (t - 10) * rate;
            towers(power, seconds, s.detail(), false);
            if (t < 14) {
                float scan = smooth(10, 14, t);
                float y = 3 + 10 * scan;
                cone(y, 6.32f, power * (1 - scan), y - 1.24f, 6.32f, 0, tint);
            }
            if (rank >= 2 && t < 23) {
                float y = 7 + lift;
                cone(y, 6.72f, power, y - .37f, 6.62f, 0, ice);
                cone(y, 6.72f, power * .7f, y + 1.7f, 6.82f, 0, tint);
            }
            if (rank >= 4 && t > 13 && t < 18) {
                float u = smooth(13, 18, t), radius = 4 + 19 * u;
                cone(3.21f, radius, 1 - u, 3.23f, radius - 3, 0, tint);
                cone(3.21f, radius, 1 - u, 3.3f, radius + .5f, 0, IVORY);
            }
            if (rank >= 6) {
                for (int sign : SIDES) helix(seconds * 2.4f, sign, power);
            }
            if (rank >= 7) crown(seconds, power);
        }

        // A single commissioning pulse. Each tower is scanned at the new level, then
        // four light fronts converge at the corresponding collar and feed the shaft.
        void activate(Scene s, float t) {
            float y = ZenithLayout.FIRST_CORE + ZenithLayout.STAGE_HEIGHT * (rank-1);
            float scan = smooth(0,1.4f,t);
            float intensity = smooth(0,.23f,t) * (1-smooth(1.35f,1.87f,t));
            if (intensity > 0) {
                float height = y + (scan-.5f) * ZenithLayout.STAGE_HEIGHT;
                int step = s.detail()?1:3;
                for (int a : SIDES) for (int b : SIDES) {
                    float x = ZenithLayout.TOWER*a, z = ZenithLayout.TOWER*b;
                    for (int i=0;i<SEGMENTS;i+=step) {
                        float x0=x+3.68f*X[i], z0=z+3.68f*Z[i];
                        float x1=x+3.68f*X[i+step], z1=z+3.68f*Z[i+step];
                        float marker = ((int)(i+scan*SEGMENTS)%12<3) ? 1 : .53f;
                        vertex(x0,height,z0,ice,marker*intensity);
                        vertex(x1,height,z1,ice,marker*intensity);
                        vertex(x1,height-1.6f,z1,tint,0);
                        vertex(x0,height-1.6f,z0,tint,0);
                        vertex(x0,height,z0,tint,intensity);
                        vertex(x1,height,z1,tint,intensity);
                        vertex(x1,height+.28f,z1,ice,0);
                        vertex(x0,height+.28f,z0,ice,0);
                    }
                }
            }
            float link = smooth(1.15f,1.57f,t) * (1-smooth(2.58f,3.15f,t));
            if (link>0) towers(link,t-1.4f,s.detail(),true);
            float surge = smooth(2.35f,2.7f,t) * (1-smooth(3.41f,4.5f,t));
            if (surge<=0) return;
            float center = rank<=3 ? 16 : rank<=6 ? 37 : 55;
            float ring = rank<=3 ? 15.18f : rank<=6 ? 13.18f : 12.18f;
            float radius = ring + 13*smooth(2.42f,4.36f,t);
            float lift = center + (72-center)*smooth(2.6f,4.2f,t);
            for (int sign : SIDES) {
                cone(center,ring,surge,center+sign*1.25f,ring+.7f,0,ice);
                cone(center,radius,.81f*surge,center+sign*.25f,radius-1.9f,0,tint);
                cone(lift,7.2f,surge,lift+sign*2,7.2f,0,bloom);
            }
            if (rank==8) crown(t,surge);
        }

        // A quarter turn for each tower, sending an arc out through an open face of the core
        // and around the diagonal support to the matching accelerator. Two crossed strips per
        // step keep each stream visible from the ground and from above.
        void towers(float power, float seconds, boolean detail, boolean commissioning) {
            int steps = detail ? 12 : 6;
            for (int stage = commissioning ? rank-1 : 0; stage < rank; stage++) {
                float y = ZenithLayout.FIRST_CORE + ZenithLayout.STAGE_HEIGHT * stage;
                float target = stage < 3 ? 16 : stage < 6 ? 37 : 55;
                float radius = stage < 3 ? 15 : stage < 6 ? 13 : 12;
                float side = (stage % 3 - 1) * 1.6f;
                float phase = commissioning ? smooth(0,1.23f,seconds) : (seconds * .78f + stage * .31f) % 1;
                float active = commissioning ? power : smooth(stage * .055f, 1, power);
                if (active <= 0) break;
                int color = rank == 8 ? SPECTRUM[stage] : ANIMATIONS[stage + 1].tint;
                float cosPhase = cos(phase * TAU), sinPhase = sin(phase * TAU);
                float intensity = active * (.75f + .25f * cosPhase);
                for (int i = 0; i < SEGMENTS; i += SEGMENTS / 4) {
                    float x = ZenithLayout.TOWER * (X[i] - Z[i]);
                    float z = ZenithLayout.TOWER * (Z[i] + X[i]);
                    float startX = x, startY = y, startZ = z;
                    for (int j = 0; j < steps; j++) {
                        float u = (float) (j + 1) / steps;
                        float dx = ZenithLayout.TOWER + (radius - ZenithLayout.TOWER) * u * u;
                        float dz = side + (ZenithLayout.TOWER - side) * (1 - u) * (1 - u);
                        float nx = dx * X[i] - dz * Z[i], nz = dx * Z[i] + dz * X[i];
                        float v = (float) j / (steps - 1);
                        float ny = y + (target - y) * v + 11 * v * (1 - v);
                        float pulse = Math.max(0, 1 - 4 * Math.abs(u - phase));
                        float a = active * (.38f + .6f * pulse);
                        if (commissioning) a *= 1-smooth(phase,phase+.24f,u);
                        float w = .13f + pulse * .18f;
                        float h = w * X[i], d = w * Z[i];
                        vertex(x - h, startY, z - d, color, a);
                        vertex(x + h, startY, z + d, color, a);
                        vertex(nx + h, ny, nz + d, color, a);
                        vertex(nx - h, ny, nz - d, color, a);
                        vertex(x, startY - w, z, color, a);
                        vertex(x, startY + w, z, color, a);
                        vertex(nx, ny + w, nz, color, a);
                        vertex(nx, ny - w, nz, color, a);
                        x = nx;
                        z = nz;
                        startY = ny;
                    }
                    // Orbiting marker on the tower casing, with a bright edge and a fading tail.
                    for (int j = 0; j < SEGMENTS; j += 4) {
                        float a = 1.6f * (Z[j] * cosPhase - X[j] * sinPhase);
                        float b = 1.6f * (Z[j+4] * cosPhase - X[j+4] * sinPhase);
                        float x0 = startX + X[j] * 3.7f, z0 = startZ + Z[j] * 3.7f;
                        float x1 = startX + X[j+4] * 3.7f, z1 = startZ + Z[j+4] * 3.7f;
                        vertex(x0, y + a, z0, color, intensity);
                        vertex(x1, y + b, z1, color, intensity);
                        vertex(x1, y + b - .78f, z1, color, 0);
                        vertex(x0, y + a - .78f, z0, color, 0);
                    }
                }
            }
        }

        void helix(float angle, int sign, float power) {
            float c = cos(angle) * sign * 6.84f, h = sin(angle) * sign * 6.84f;
            float x = c, z = h;
            for (int i = 1; i <= SEGMENTS; i++) {
                int index = 2 * i % SEGMENTS;
                float nx = c * X[index] - h * Z[index], nz = h * X[index] + c * Z[index];
                float y = 4 + 1.25f * i;
                int color = rank == 8 ? SPECTRUM[(i - 1) / 6] : sign > 0 ? ice : tint;
                vertex(x, y - 1.25f, z, color, 0);
                vertex(nx, y, nz, color, 0);
                vertex(nx, y + 1.8f, nz, color, power * .68f);
                vertex(x, y + .55f, z, color, power * .68f);
                x = nx;
                z = nz;
            }
        }

        // Eight overlapping curved vanes form an open iris above the pylon tips.
        void crown(float seconds, float power) {
            float radius = 9 + power * (rank == 8 ? 18 : 11);
            float c = cos(seconds * 1.35f), h = sin(seconds * 1.35f);
            cone(73, 8, power, 73, radius, 0, bloom);
            cone(73, 8, power, 73.5f, 7.5f, 0, ice);
            cone(73, radius, power * .9f, 72.5f, radius - 1, 0, tint);
            for (int i = 0; i < SEGMENTS; i++) {
                int blade = i / 6, color = rank == 8 ? SPECTRUM[blade] : BRASS;
                float r0 = 8 + (radius - 8) * (i % 6) / 6f;
                float r1 = 8 + (radius - 8) * (i % 6 + 1) / 6f;
                float x = c * X[i] - h * Z[i], z = h * X[i] + c * Z[i];
                float nx = c * X[i+1] - h * Z[i+1], nz = h * X[i+1] + c * Z[i+1];
                float y = 72 - .8f * (i % 6);
                vertex(x * r0, y, z * r0, color, power);
                vertex(nx * r1, y - .8f, nz * r1, color, power);
                vertex(nx * r1, y + 2, nz * r1, color, 0);
                vertex(x * r0, y + 2.8f, z * r0, color, 0);
            }
        }

        void accelerator(float time, float y, float r, float lift) {
            if (time <= 0) return;
            float power = smooth(0, 1.4f, time) * (1 - smooth(11, 14, time));
            float near = 1 - smooth(0, 12, Math.abs(lift + 7 - y));
            float brightness = Math.max(power, near);
            if (brightness <= 0) return;
            float outer = r + 3.14f;
            float width = .22f + near * .33f;
            for (int side : SIDES) {
                cone(y, outer, brightness * .84f, y + side * width, outer, 0, ice);
                cone(y, outer, brightness * .29f, y + side * (1.3f + near), outer + .54f, 0, tint);
                if (near > 0) cone(y, outer, near * .46f, y + side * .2f, outer + 4 * (1 - near), 0, BRASS);
            }
        }

        void trail(float t, float lift) {
            float power = smooth(0, 7, lift);
            float bottom = lift + 3.52f;
            float length = Math.min(lift, 6 + 25 * smooth(17, 22, t));
            cone(bottom, 2.92f, power * .78f, bottom - length, .02f, 0, tint);
            cone(bottom, 2.34f, power, bottom - .7f * length, .02f, 0, IVORY);
            cone(bottom, 3.41f, power * .46f, bottom - length, 4.4f, 0, bloom);
            for (int i = 0; i < SEGMENTS; i += 2) {
                float drop = (t * rate * 1.64f + i * .38197f) % 1;
                float r = 3.7f + drop * (i % 5) * .64f;
                float y = bottom - drop * length;
                stripe(i, r, .14f, y, y - 4.5f * power, power * (1 - drop), i % 6 == 0 ? BRASS : ice);
            }
        }

        void pulse(float u) {
            float fade = 1 - u;
            float front = 6 + 45 * (1 - fade * fade);
            float hot = fade * fade;
            for (int side : SIDES) {
                cone(SKY, 5 * hot, hot, SKY + side * 11 * hot, 0, 0, IVORY);
                cone(SKY, 10 * hot, hot * .83f, SKY + side * 17 * hot, 0, 0, tint);
                cone(SKY, 1.34f * hot, hot, SKY + side * 51, 0, 0, ice);
                cone(SKY, 2 * hot, hot, SKY + side * hot, 30, 0, ice);
                cone(SKY, front, fade * .9f, SKY + side * 1.1f, front - .97f, 0, ice);
                cone(SKY, front, fade * .45f, SKY + side * 2, front - 8, 0, bloom);
            }
            for (int i = 0; i < SEGMENTS; i++) {
                float d = (6 + u * (i * 19 % 37)) * (1 + u);
                float y = SKY + sin(i * 5.2f) * u * 13 - u * u * 32;
                stripe(i, d, .41f, y, y + 2 + u * 8, fade, i % 4 == 0 ? BRASS : ice);
            }
        }

        void stripe(int i, float r, float halfWidth, float bottom, float top, float alpha, int tint) {
            stripeAt(X[i] * r, Z[i] * r, halfWidth, bottom, top, alpha, tint);
        }

        void stripeAt(float x, float z, float halfWidth, float bottom, float top, float alpha, int tint) {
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
