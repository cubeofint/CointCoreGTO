package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;
import static Crazer.cubeofinterest.cointcoregto.industry.ZenithFlight.ease;

/** A flight normalized to 30 seconds. Every pose can be reconstructed when the chunk comes into view. */
final class ZenithAnimation {
    // Echo the receiving crane in the hub. Reserve colour for signal lamps and active fields.
    private static final int IVORY = 0xe5e9e3, EDGE = 0xb1b5b3, STEEL = 0x858b8c, DARK = 0x555a5c;
    private static final int GRAPHITE = 0x35383a, INK = 0x15191b, BRASS = 0xd8b066, FROST = 0xb9edff;
    private static final int[] SPECTRUM = {0x87cdc9, 0xafecdf, 0xf6fbea, 0xefd29a, 0xf6fbea, 0xbfe9ff, 0x8dbad1, 0x96cad2};
    private static final float GUIDE = 4.42f, PARK = 12.75f, DOOR = 15.48f, SKY = ZenithFlight.ORBIT + 7;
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

    // Server time updates may skip or repeat a game tick. Begin each interval
    // exactly where the previous one ended, then ease back towards the deadline.
    static final class FlightClock {
        private float start, end;

        void tick(int age, int duration, boolean newFlight) {
            start = newFlight || age - end > 5 ? age : end;
            float adjustment = Math.max(-.5f, Math.min(.5f, (age - start) * .25f));
            end = Math.min(duration, start + 1 + adjustment);
        }

        float at(float partial) {
            return start + (end - start) * partial;
        }
    }

    private ZenithAnimation(ZenithTier tier) {
        rank = tier.ordinal();
        tint = tier.color();
        ice = rank == 0 ? 0x9fffff : 0x7f7f7f + ((tint & 0xfefefe) >>> 1);
        bloom = rank == 0 ? 0x267dff : rank == 8 ? 0x755cff : tint;
        rate = tier.ticks() / 600f;
    }

    // The stock profile and block swaps retain their original anchors. Check edited
    // profiles only on a design change, without scanning blocks or loading chunks.
    static boolean hasMounts(StructureForm design) {
        if (design == null) return true;
        int c = ZenithLayout.EDGE, size = 2*c+1;
        if (design.width()!=size || design.depth()!=size || design.height()!=64) return false;
        var origin = design.liftOrigin();
        if (origin.getX()!=c || origin.getZ()!=c || origin.getY()!=0) return false;
        var rows = design.aisles();
        for (int z : SIDES) {
            if (rows[c+10*z][2].charAt(c)==' ') return false;
            for (int x : SIDES) {
                if (rows[c+16*z][2].charAt(c+16*x)==' '
                        || rows[c+15*z][63].charAt(c+9*x)==' '
                        || rows[c+9*z][63].charAt(c+15*x)==' ') return false;
            }
        }
        return true;
    }

    static void render(Scene s, float elapsed, ZenithTier tier, int loads, VertexConsumer lights, VertexConsumer panels,
                       boolean stationHardware) {
        ANIMATIONS[tier.ordinal()].render(s.exterior(), elapsed, loads, lights, panels, stationHardware);
    }

    static void activation(Scene s, ZenithTier tier, float elapsed) {
        var fx = ANIMATIONS[tier.ordinal()];
        var light = fx.new Light(s.pose().last().pose(), ZenithLightLayer.vertices());
        light.activate(s,elapsed);
    }

    private void render(Scene s, float elapsed, int loads, VertexConsumer lights, VertexConsumer panels, boolean stationHardware) {
        float t = elapsed >= 0 && elapsed < 30 ? elapsed : -1;
        ZenithFlight motion = ZenithFlight.at(t);
        // Move the entire loaded suspension together, leaving rails and camera stationary.
        float compression = suspension(t, rate);
        float lift = motion.cradle() + compression, hook = motion.hook() + compression, grip = motion.grip();
        int lamp = t < 0 || t >= 23.5f ? tint : t < 7.55f ? BRASS : ice;
        var light = new Light(s.pose().last().pose(), lights);
        Scene distant = s.distant();
        // The pad and the crown are 58 blocks apart. Their close-up ranges do
        // not overlap even when the viewer flies halfway up the shaft.
        Scene lower = s.nearHeight(6, 28) ? s : distant;
        Scene upper = s.nearHeight(64, 28) ? s : distant;
        light.standby(s, t);
        guides(upper, motion, lamp, t, light);
        ZenithWinch.render(lower, upper, t, lift, lamp, panels);
        crown(upper, motion, light);
        if (stationHardware) {
            ZenithPad.render(lower, t, lift, lamp, panels);
            ZenithTower.render(s, upper, t, lift, tint, panels);
        }

        // A platform on four fixed guides and a separate, cable-borne grabbing head.
        // The receiving end of the tether disappears into the high atmosphere.
        float visibility = 1 - ease(191, 226, hook);
        boolean loaded = t >= ZenithFlight.DOCKED && t < ZenithFlight.UNLOAD;
        float power = motion.power();
        float stroke = motion.feed() * (1 - ease(5.1f, 7.25f, t));
        float stock = ease(20, 22, t) - ease(27, 29, t);
        for (int side : SIDES) {
            s.pose().pushPose();
            if (side == -1) s.pose().mulPose(Axis.YP.rotation(TAU / 2));
            loader(lower, stroke, stock, lamp, panels);
            if (t >= 0 && t < 1.7f) scan(s, t * (3 / 1.7f), lights);
            if (t < ZenithFlight.UNLOAD && visibility > 0) {
                cargo(s, PARK - (PARK - 2) * motion.feed(), loaded ? hook : 0, lamp, loaded ? visibility : 1, side, panels);
            }
            if (t > 23) cargo(s, PARK + 5 * (1 - ease(23, 26.8f, t)), 0, tint, 1, side, panels);
            s.pose().popPose();
        }
        cradle(s, lift, t, lamp, panels);
        if (visibility > 0) {
            s.pose().pushPose();
            s.pose().translate(0, hook, 0);
            var head = visibility == 1 ? s : s.faded(visibility);
            carriage(head, grip, lamp, panels);
            float top = 12.16f;
            if (rank >= 3 && loaded) top = cargoTrain(head, t, loads, panels);
            coupling(head, top, grip, lamp);
            if (rank >= 2) stabilizers(head, top, power, panels);
            s.pose().popPose();
            tether(s, light, top + hook + 5, motion, t, visibility);
        }
        collar(s.nearHeight(16, 32) ? s : distant, light, 16, 12, 7.4f, t, lift);
        collar(s.nearHeight(37, 32) ? s : distant, light, 37, 10, 8.4f, t, lift);
        collar(s.nearHeight(55, 32) ? s : distant, light, 55, 9, 9.4f, t, lift);
        if (t > 9.45f && t < 14) steam(lower, light, t - 9.45f);
        if (t >= 7 && t < 26) {
            if (rank != 0) light.upgrades(s, t, lift);
            light.accelerator(t - 7.4f, 16, 12, lift);
            light.accelerator(t - 8.4f, 37, 10, lift);
            light.accelerator(t - 9.4f, 55, 9, lift);
            if (t > 10 && t < 22) light.wake(t, hook, power);
            if (t >= 21.8f) light.horizon((t - 21.8f) / 4.2f);
        }
        // The four feet catch the empty cradle before the next pair of cassettes rolls in.
        if (t > 27) {
            float brake = 1 - ease(0, 12, lift);
            float intensity = brake * (1 - ease(28.7f, 30, t));
            light.cone(3.12f, 7, intensity * .7f, 3.08f, 7 + 7 * brake, 0, ice);
            light.cone(3.17f, 7, intensity, 3.12f, 6, 0, tint);
        }
    }

    private static float smooth(float start, float end, float t) {
        return ease(start, end, t);
    }

    static float suspension(float t, float rate) {
        float start = t - 9.35f;
        if (start <= 0 || start >= 2.45f) return 0;
        float seconds = start * rate;
        return -.084f * sin(seconds * 22) * (float) Math.exp(-2.6f * seconds) * (1 - ease(.92f, 2.45f, start));
    }

    private void guides(Scene s, ZenithFlight flight, int lamp, float t, Light light) {
        float lead = 3 + 64 * ease(7.5f, 10.1f, t);
        float tail = Math.min(lead, 3 + flight.cradle());
        float gain = ease(7.5f, 8.15f, t) * (1 - ease(16.6f, 18.1f, t));
        float handover = ease(9.95f, 10.65f, t);
        float escort = Math.min(67, flight.cradle() + 11);
        for (int a : SIDES) for (int b : SIDES) {
            float x = GUIDE * a, z = GUIDE * b;
            s.box(x, 35, z, .34f, 64, .34f, DARK);
            s.box(x, 35, z + .17f * b, .11f, 64, .07f, EDGE);
            if (gain > 0) {
                if (lead > tail) {
                    s.box(x, (lead + tail) / 2, z + .224f * b, .14f, lead - tail, .045f, tint, Math.round(255*gain));
                    light.stripeAt(x, z + .26f*b, .52f, tail, lead, .56f*gain, tint);
                }
                // Let the charge reach the crown while a second band picks up the load below.
                if (handover < 1) light.stripeAt(x, z + .26f*b, .78f, lead, Math.max(3, lead - 7), gain*(1-handover), ice);
                if (handover > 0) light.stripeAt(x, z + .26f*b, .78f, escort, escort - 7, gain*handover, ice);
            }
            // Diagonal stays carry the head of each rail back to the crown.
            var pose = s.pose();
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-z, x)));
            brace(s, 6.25f, 66.75f, 12.72f, 62.7f, .52f, .74f, STEEL);
            s.box(6.25f, 66.7f, 0, .86f, .68f, .91f, GRAPHITE);
            pose.popPose();
        }
    }

    // Beam between two bearing centres in the current vertical plane.
    private static void brace(Scene s, float x, float y, float toX, float toY, float width, float depth, int tint) {
        float dx = toX - x, dy = toY - y;
        var pose = s.pose();
        pose.pushPose();
        pose.translate((x + toX) * .5f, (y + toY) * .5f, 0);
        pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        s.box(0, 0, 0, (float) Math.hypot(dx, dy), width, depth, tint);
        pose.popPose();
    }

    /** Four swing arms on the crown guide the main cable between launches.
     * The piston stays pinned at both ends while the bell crank swings through the vertical. */
    private void crown(Scene s, ZenithFlight motion, Light fx) {
        float open = motion.open();
        float angle = 2.67f - open * 2.05f;
        float dx = cos(angle), dy = sin(angle);
        float tip = 11.8f + 10.25f * dx;
        float tipY = 63 + 10.25f * dy;
        int signal = open < .99f && open > 0 ? BRASS : ice;
        var pose = s.pose();
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * TAU / 4));
            s.box(11.8f, 62.48f, 0, 2.7f, 1.87f, 3.17f, GRAPHITE);
            float x = 11.8f + 4.2f * dx, y = 63 + 4.2f * dy;
            brace(s, 9.91f, 61.36f, x, y, .69f, 1.25f, STEEL);
            if (s.detail()) brace(s, 9.91f, 61.36f, (9.91f + x) * .5f, (61.36f + y) * .5f, .98f, 1.42f, DARK);
            pose.pushPose();
            pose.translate(11.8f, 63, 0);
            pose.mulPose(Axis.ZP.rotation(angle));
            s.box(4.96f, 0, 0, 10.15f, 1.04f, 1.16f, GRAPHITE);
            s.box(2.94f, 0, 0, 5.41f, 1.72f, 1.96f, EDGE);
            s.box(.04f, 0, 0, 1.69f, 1.69f, 3.38f, STEEL);
            s.box(2.88f, 0, 0, 3.06f, .54f, 2.03f, DARK);
            s.box(2.88f, 0, 0, 2.61f, .19f, 2.1f, signal);
            if (s.detail()) {
                s.box(7.43f, .38f, 0, 3.67f, .32f, 1.24f, IVORY);
                s.box(5.55f, 0, 0, .54f, 1.91f, 2.06f, INK);
                s.box(5.95f, 0, 0, .27f, 1.32f, 1.5f, BRASS);
            }
            pose.popPose();
            s.box(tip, tipY, 0, 1.43f, 2.48f, 1.88f, DARK);
            s.box(tip, tipY, 0, 1.56f, .65f, 1.94f, signal);
            pose.popPose();
            float k = .18f + motion.power() * .52f;
            fx.stripe(i * 12, tip, 1.42f, tipY + .31f, tipY + 2.67f, k, signal);
        }
    }

    /** A four-point suspension yoke with a sliding tension sleeve. */
    private void coupling(Scene s, float top, float grip, int lamp) {
        for (int i = 0; i < 4; i++) {
            var pose = s.pose();
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation((i + .5f) * TAU / 4));
            brace(s, 5.8f, top - .61f, 1.31f, top + 3.9f, .86f, 1.14f, STEEL);
            brace(s, 5.54f, top - .36f, 3.19f, top + 2, 1.19f, 1.47f, GRAPHITE);
            s.box(5.6f, top - .35f, 0, 1.43f, 1.36f, 1.66f, IVORY);
            if (s.detail()) {
                s.box(5.6f, top - .29f, 0, 1.54f, .43f, 1.72f, lamp);
                brace(s, 4.21f, top - .42f, 1.35f, top + 1.56f, .43f, .57f, BRASS);
            }
            pose.popPose();
        }
        s.box(0, top + 1.98f, 0, 3.04f, 4.04f, 3.04f, GRAPHITE);
        s.box(0, top + 3.4f, 0, 4.12f, 1.74f, 4.12f, STEEL);
        s.box(0, top + 3.49f, 0, 4.19f, .47f, 4.19f, lamp);
        s.box(0, top + 4.99f, 0, 2.64f, 1.98f, 2.64f, EDGE);
        s.box(0, top + 5.81f - grip * .92f, 0, 3.22f, .91f, 3.22f, INK);
        s.box(0, top + 5.8f - grip * .92f, 0, 3.34f, .28f, 3.34f, lamp);
    }

    /** The armoured umbilical is paid out from above. Cable ferrules keep their
     * distance from the hook, so the rope travels at the same speed as the load. */
    private void tether(Scene s, Light fx, float foot, ZenithFlight motion, float t, float alpha) {
        float cap = 242;
        if (foot >= cap) return;
        float h = cap - foot, center = foot + h * .5f;
        float power = motion.power();
        int metal = 0x343d46;
        s.box(0, center, 0, 1.47f, h, 1.47f, metal);
        for (int a : SIDES) for (int b : SIDES) {
            float x = a * .72f, z = b * .72f;
            s.box(x, center, z, .37f, h, .37f, STEEL);
        }
        s.box(0, center, 0, .19f, h, 1.56f, tint);
        s.box(0, center, 0, 1.56f, h, .19f, tint);
        for (int i = 0; i < 3; i++)
            s.box(0, cap + 4.25f + i * 8.5f, 0, 1.46f, 8.5f, 1.46f, metal, 170 - 55 * i);
        for (float y = foot + 8; y < cap - 1; y += 14) {
            s.box(0, y, 0, 2.07f, .94f, 2.07f, INK);
            s.box(0, y, 0, 2.11f, .29f, 2.11f, power > .3f ? ice : EDGE);
        }
        if (t < 0 || alpha < .01f) return;
        float chase = (.44f * t * rate + motion.grip()) % 1;
        for (float y = foot + chase * 24; y < cap; y += 24) {
            float intensity = (.12f + power * .81f) * ease(0, 4, y - foot) * (1 - ease(190, cap, y));
            for (int i = 0; i < 4; i++) {
                fx.stripe(i * 12, .91f, .26f, y, Math.max(foot, y - 10), intensity, ice);
                fx.stripe(i * 12, .93f, .98f, y, Math.max(foot, y - 3), intensity * .44f, tint);
            }
        }
    }

    /** One telescopic ram on each side drives a cassette over the fixed rollers. */
    private static void loader(Scene s, float stroke, float raised, int lamp, VertexConsumer panels) {
        float y = 6.97f + raised * 3.32f;
        float ram = PARK + 2.27f - stroke * (PARK - 2);
        s.box(10.43f, 3.64f, 0, 10.1f, 1.2f, 6.64f, GRAPHITE);
        s.box(10.43f, 4.45f, 0, 10.1f, .42f, 6.48f, INK);
        for (int sign : SIDES) {
            s.box(10.43f, 4.16f, sign * 3.5f, 10.1f, 1.15f, .61f, STEEL);
            s.box(10.43f, 4.38f, sign * 3.82f, 9.85f, .19f, .09f, lamp);
            float run = DOOR - ram;
            s.box(ram + run * .5f, y, sign * 1.9f, run, .63f, .63f, STEEL);
            s.box(ram + run * .75f, y, sign * 1.9f, run * .5f, .92f, .92f, DARK);
            if (!s.detail()) continue;
            if (run > 1.2f) {
                ZenithPanel.CHROME.face(s, panels, sign, ram + run*.25f, y, sign*2.23f, run*.5f, .62f);
                s.box(ram + run*.5f, y, sign*1.9f, .29f, 1.04f, 1.04f, BRASS);
            }
            for (int j=0; j<3; j++)
                ZenithPanel.GRILLE.face(s, panels, sign, 7.13f + 3.28f*j, 3.41f, sign*3.35f, 3.19f, .78f);
            for (int j=0; j<6; j++) {
                float x = 6.35f + j * 1.52f;
                s.box(x, 4.35f, sign*3.865f, 1.29f, .28f, .06f, INK);
                s.box(x, 4.35f, sign*3.91f, 1.14f, .13f, .06f, stroke > (5-j)*.16f ? FROST : lamp);
            }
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

    private void cargo(Scene s, float x, float lift, int lamp, float visibility, int bay, VertexConsumer panels) {
        if (visibility < 1) s = s.faded(visibility);
        float y = lift + 7;
        cargoBox(s, x, y, 0, 3.7f, 4.16f, 6.38f, GRAPHITE);
        boolean near = s.detail() && visibility == 1;
        if (near) ZenithPanel.RIBS.roof(s, panels, x, y+2.2f, 0, 3.6f, 6.54f, DOOR);
        for (int side : SIDES) {
            cargoBox(s, x, y + side * 2.03f, 0, 3.92f, .3f, 6.98f, STEEL);
            cargoBox(s, x, y, side * 1.7f, 3.88f, 3.96f, .29f, DARK);
            cargoBox(s, x, y, side * 3.24f, 3.77f, 3.83f, .21f, DARK);
            if (near) {
                if (x + side*1.87f < DOOR)
                    ZenithPanel.RIBS.side(s, panels, side, x + side*1.87f, y, 0, 6.29f, 3.68f);
                var plate = bay < 0 ? ZenithPanel.LEFT : ZenithPanel.RIGHT;
                plate.clipped(s, panels, side, x, y, side*3.382f, 3.04f, 3.1f, DOOR);
            } else {
                cargoBox(s, x, y, side * 3.38f, 2.48f, 2.33f, .14f, INK);
                cargoBox(s, x, y, side * 3.47f, 1.34f, .27f, .11f, lamp);
            }
            for (int end : SIDES) {
                cargoBox(s, x + end * 1.71f, y, side * 3.29f, .37f, 3.99f, .41f, EDGE);
                cargoBox(s, x, y + end * 1.69f, side * 3.39f, 2.92f, .23f, .16f, INK);
                cargoBox(s, x, y + end * 1.69f, side * 3.5f, 2.19f, .11f, .1f, lamp);
                if (!near) continue;
                float post = x + end*1.71f;
                cargoBox(s, post, y, side*3.51f, .18f, 2.82f, .1f, DARK);
                cargoBox(s, post, y - 1.54f, side*3.5f, .4f, .46f, .13f, BRASS);
                cargoBox(s, post, y + 1.57f, side*3.5f, .4f, .46f, .12f, INK);
                cargoBox(s, post, y + 1.57f, side*3.58f, .21f, .21f, .07f, lamp);
            }
        }
    }

    // Clip the fresh cassette against the portal face instead of scaling or spawning it in view.
    private static void cargoBox(Scene s, float x, float y, float z, float w, float h, float d, int tint) {
        float left = x - w / 2, right = Math.min(DOOR, x + w / 2);
        if (right > left) s.box((left + right) / 2, y, z, right - left, h, d, tint);
    }

    private void cradle(Scene s, float lift, float t, int lamp, VertexConsumer panels) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, lift, 0);
        s.box(0, 3.58f, 0, 7.72f, .98f, 7.68f, GRAPHITE);
        s.box(0, 4.12f, 0, 9.17f, .81f, 9.04f, INK);
        s.box(0, 4.61f, 0, 8.67f, .38f, 8.32f, EDGE);
        float unlock = ease(17.4f, 18.18f, t) - ease(26, 28.5f, t);
        for (int a : SIDES) {
            s.box(0, 4.12f, a * 4.54f, 7.58f, .31f, .14f, lamp);
            if (s.detail()) {
                ZenithPanel.GRILLE.face(s, panels, a, 0, 3.59f, a*3.88f, 6.2f, .84f);
                for (int b : SIDES)
                    ZenithPanel.STRIPES.face(s, panels, a, b*2.76f, 4.11f, a*4.64f, 1.56f, .49f);
            }
            for (int b : SIDES) {
                float x = a * GUIDE, z = b * GUIDE;
                s.box(x, 4, z, 1.53f, 1.63f, 1.53f, STEEL);
                s.box(x, 4, z, 1.58f, .67f, 1.58f, INK);
                s.box(x, 4, z, 1.61f, .24f, 1.61f, unlock > .5f ? BRASS : lamp);
                s.box(x + a * (.71f + .47f * unlock), 4.64f - unlock * .35f, z, .43f, 1.2f, .94f, IVORY);
            }
        }
        pose.popPose();
    }

    private void carriage(Scene s, float clamps, int lamp, VertexConsumer panels) {
        boolean near = s.detail() && s.opacity() == 1;
        // The shoes must clear the lid before the last part of the stroke pulls them in.
        float extend = ease(0, .66f, clamps), lock = ease(.58f, 1, clamps);
        s.box(0, 10.77f, 0, 9.22f, .73f, 9.11f, GRAPHITE);
        s.box(0, 11.25f, 0, 7.71f, .3f, 7.71f, IVORY);
        s.box(0, 11.66f, 0, 5.94f, .52f, 5.94f, DARK);
        s.box(0, 12.02f, 0, 3.24f, .27f, 3.24f, lamp);
        for (int a : SIDES) {
            // Compress the hydraulic clamp against each pallet before lift-off.
            float y = 10.08f - .62f * extend;
            s.box(a * 2, y + .45f, 0, 1.13f, .9f, 4.94f, STEEL);
            s.box(a * 2, y, 0, 3.52f, .55f, 6.74f, INK);
            s.box(a * 2, y, 0, 2.67f, .24f, 6.85f, clamps >= 1 ? tint : BRASS);
            s.box(0, 10.74f, a * 4.57f, 6.69f, .35f, .12f, INK);
            if (near) {
                s.box(0, 10.83f, a*4.64f, 3.78f, 1.24f, .24f, DARK);
                ZenithPanel.PLATE.face(s, panels, a, 0, 10.83f, a*4.78f, 3.69f, 1.17f);
                ZenithPanel.GRILLE.side(s, panels, a, a*4.63f, 10.79f, 0, 6.89f, .69f);
                for (int sign : SIDES) for (int j=0; j<4; j++)
                    s.box(sign*(2.15f+.41f*j), 10.74f, a*4.68f, .29f, .21f, .09f,
                            clamps >= (4-j)*.25f ? lamp : clamps > 0 ? BRASS : DARK);
            } else s.box(0, 10.74f, a * 4.65f, 6.33f, .24f, .09f, IVORY);
            for (int b : SIDES) {
                // The locking shoes telescope over the steel corner fittings, then close inwards.
                float depth = .57f + 1.68f * extend;
                float jaw = (4.11f - .37f * lock) * b;
                s.box(a * 3.65f, y, b * 3.61f, .53f, .47f, 1.48f, STEEL);
                s.box(a * 3.65f, y - depth * .5f, jaw, .42f, depth, .4f, GRAPHITE);
                s.box(a * 3.65f, y - depth, jaw, .6f, .46f, .43f, EDGE);
                s.box(a * 3.65f, y - depth, jaw + .23f * b, .34f, .16f, .09f, lamp);
                float x = a * GUIDE, z = b * GUIDE;
                s.box(x, 8.14f, z, .81f, 6.65f, .81f, DARK);
                s.box(x, 7.35f, z, .94f, 4.7f, .94f, IVORY);
                if (near) {
                    ZenithPanel.POST.face(s, panels, b, x, 7.36f, z + b*.49f, .95f, 4.69f);
                    ZenithPanel.POST.side(s, panels, a, x + a*.49f, 7.36f, z, .95f, 4.69f);
                    s.box(x + a*.49f, 7.36f, z+b*.46f, .11f, 4.57f, .14f, lamp);
                    ZenithPanel.CHROME.face(s, panels, b, a*3.65f, y-depth*.5f, jaw+b*.22f, .34f, depth);
                } else s.box(x, 7.35f, z + b * .51f, .22f, 3.94f, .08f, lamp);
                restraint(s, a, b, clamps, lamp, panels, near);
                s.box(x, 10.58f, z, 1.45f, 1.69f, 1.45f, STEEL);
                s.box(x, 10.58f, z, 1.52f, .78f, 1.52f, INK);
                s.box(x, 10.58f, z, 1.56f, .33f, 1.56f, lamp);
                // Retractable toes close underneath the outer corners of the cassette.
                s.box(a * 3.52f, 4.91f, b * (4.11f - .8f * lock), .86f, .21f, 1.12f, STEEL);
            }
        }
    }

    // The lower clevis rides along the sill while the cylinder pivots on the corner post.
    // Both stay outside the pallet track, leaving the central inspection marks visible.
    private static void restraint(Scene s, int side, int face, float clamps, int lamp, VertexConsumer panels, boolean near) {
        float run = .83f + 2.15f * clamps, drop = 3.74f;
        float length = (float) Math.hypot(run, drop);
        float x = side * 3.99f, y = 8.29f, z = face * 4.46f;
        var pose = s.pose();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.ZP.rotation(-side * (float) Math.atan2(run, drop)));
        s.box(0, -length * .5f, 0, .28f, length, .32f, EDGE);
        s.box(0, -1.16f, 0, .53f, 2.32f, .54f, GRAPHITE);
        if (near) {
            s.box(0, -1.12f, .28f * face, .17f, 1.49f, .05f, IVORY);
            s.box(0, -2.13f, 0, .6f, .22f, .6f, BRASS);
            s.box(0, -2.34f, 0, .43f, .21f, .43f, INK);
            ZenithPanel.CHROME.face(s,panels,face,0,-length*.5f,.18f*face,.29f,length);
        }
        pose.popPose();
        s.box(x - side * run, y - drop, z, .86f, .61f, .63f, DARK);
        if (near) {
            s.box(x,y,z,.74f,.74f,.97f,GRAPHITE);
            ZenithPanel.BEARING.face(s, panels, face, x, y, z + .5f*face, .71f, .71f);
            ZenithPanel.BEARING.face(s, panels, face, x-side*run, y-drop, z+.33f*face, .57f, .57f);
            s.box(x-side*run, y-drop, z + .36f*face, .15f, .15f, .07f, lamp);
        }
    }

    // A folding guide shoe on each face of the suspension. Even the twin MAX fins
    // stay inside the 7.76 block throat when all decks are raised.
    private void stabilizers(Scene s, float top, float power, VertexConsumer panels) {
        float length = 1.86f + rank * .28f;
        var pose = s.pose();
        for (int i=0; i<4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * TAU / 4));
            pose.translate(3.21f, top - .38f, 0);
            s.box(0, 0, 0, 1.27f, .85f, 2.4f, INK);
            pose.mulPose(Axis.ZP.rotation(1.48f - power * .91f));
            s.box(length*.5f, 0, 0, length, .52f, 1.18f, DARK);
            s.box(length*.42f, .19f, 0, length*.72f, .32f, 1.34f, IVORY);
            s.box(length-.23f, 0, 0, .52f, .73f, 1.31f, GRAPHITE);
            s.box(length, 0, 0, .15f, .48f, 1.13f, ice);
            for (int b : SIDES) {
                float span = .49f + .44f * power;
                if (rank >= 5) s.box(length*.51f, 0, b*span, length*.92f, .36f, .33f, EDGE);
                if (rank == 8) s.box(length*.58f, .06f, b*(span+.16f), length*.77f, .18f, .12f, SPECTRUM[2*i+(b+1)/2]);
                if (s.detail() && s.opacity() == 1) {
                    ZenithPanel.BEARING.face(s, panels, b, 0, 0, 1.22f*b, .76f, .76f);
                    s.box(length*.75f, .34f, b*.46f, length*.21f, .14f, .17f, tint);
                }
            }
            pose.popPose();
        }
    }

    // Each telescoping upper deck carries up to four lines from this flight's manifest.
    // The main pair of cassettes share the first line. UIV+ also has a retracting top plate.
    private float cargoTrain(Scene s, float t, int loads, VertexConsumer panels) {
        float base = 12.16f;
        int decks = Math.max(rank >= 5 ? 1 : 0, (loads + 2) / 4);
        for (int deck = 0; deck < decks; deck++) {
            float rise = smooth(6.2f + deck * .67f, 8.23f + deck * .67f, t);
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
                if (s.detail() && s.opacity() == 1) {
                    for (int face : SIDES) {
                        ZenithPanel.POST.face(s, panels, face, x, y, face*3.99f, 1.47f, 3.59f*rise);
                        s.box(x, y-1.66f*rise, face*4.02f, 1.13f, .21f*rise, .13f, stripe);
                        s.box(x, y+1.66f*rise, face*4.02f, 1.13f, .21f*rise, .13f, stripe);
                    }
                } else s.box(x, y, 0, .62f, 2.74f * rise, 8.1f, stripe);
            }
            base = top;
        }
        return base;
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

    private void steam(Scene s, Light fx, float seconds) {
        float burst = ease(0, .28f, seconds) * (1 - ease(.51f, 1.81f, seconds));
        if (burst > 0) for (int a : SIDES) for (int b : SIDES) {
            float x = 3.4f*a, z = 4.87f*b;
            fx.stripeAt(x, z, .74f, 3.58f, 5.92f, .83f*burst, ice);
            fx.stripeAt(x, z, .26f, 3.49f, 5.31f, burst, FROST);
        }
        int count = s.detail() ? 80 : 24;
        for (int i = 0; i < count; i++) {
            float age = (seconds - (i * 13 % 61) * .044f) / 1.8f;
            if (age <= 0 || age >= 1) continue;
            float a = i * 2.4f, size = .22f + 1.45f * age;
            float x = ((i & 1) == 0 ? 1 : -1) * (3.4f + 2.6f * age) + .66f * sin(a);
            float z = ((i & 2) == 0 ? 1 : -1) * (4.87f + 3.5f * age) + .56f * cos(a);
            float y = 3.71f + age * (3.32f + 1.61f * cos(3 * a));
            float opacity = 76 * (1-age) * (1-age);
            s.box(x, y, z, size, size*.79f, size, FROST, (int)opacity);
            if (s.detail()) s.box(x, y, z, size*1.52f, size*1.25f, size*1.52f, ice, (int)(opacity*.36f));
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
            float power = smooth(7, 10, t) * (1 - smooth(19, 23, t));
            if (power <= 0) return;
            float seconds = (t - 7) * rate;
            towers(power, seconds, s.detail(), false);
            if (t < 10) {
                float scan = smooth(7, 10, t);
                float y = 3 + 10 * scan;
                cone(y, 6.32f, power * (1 - scan), y - 1.24f, 6.32f, 0, tint);
            }
            if (rank >= 2 && t < 23) {
                float y = 7 + lift;
                cone(y, 6.72f, power, y - .37f, 6.62f, 0, ice);
                cone(y, 6.72f, power * .7f, y + 1.7f, 6.82f, 0, tint);
            }
            if (rank >= 4 && t > 9 && t < 13) {
                float u = smooth(9, 13, t), radius = 4 + 19 * u;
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

        // Sliding electrical contacts send narrow streams along the rails, without
        // a thrust plume under the payload. A pressure wave marks the handoff.
        void wake(float t, float hook, float power) {
            float strength = ease(0, 7, hook) * power;
            float y = hook + 5;
            if (t < 18.5f) {
                for (int a : SIDES) for (int b : SIDES) {
                    float x = a * GUIDE, z = b * GUIDE;
                    float tail = Math.min(7, hook);
                    stripeAt(x, z, .56f, y - .8f, y - tail, strength * .91f, ice);
                    stripeAt(x, z, 1.54f, y, y - .8f * tail, strength * .4f, tint);
                    for (int j = 0; j < 5; j++) {
                        float u = (t * rate * 2.8f + j * .2f) % 1;
                        float h = y - u * tail;
                        stripeAt(x + a * u * cos(j * 7.64f), z + b * u * sin(j * 7.64f),
                                .061f, h, h - .72f, strength * (1 - u), j == 0 ? BRASS : ice);
                    }
                }
            }
            if (t >= 17.45f) {
                float u = ease(17.45f, 20.25f, t);
                float r = 6.4f + 19 * u;
                cone(63, r, 1 - u, 63.18f, r - 1.36f, 0, ice);
                cone(63, r, .33f * (1 - u), 61 + u, r - 5, 0, tint);
                float length = Math.min(18, Math.max(0, hook - 59));
                for (int i = 0; i < SEGMENTS; i += 6)
                    stripe(i, 5.3f, .18f, y, y - length, strength * .63f, ice);
            }
        }

        // Soft atmospheric rings disperse around the cable as the cargo leaves view.
        void horizon(float u) {
            float flare = ease(0, .28f, u) * (1 - ease(.32f, 1, u));
            float r = 3 + u * (2 - u) * 44;
            for (int side : SIDES) {
                cone(SKY, 2.35f, flare, SKY + side * 29, 0, 0, ice);
                cone(SKY, 11, flare * .5f, SKY + side * 19, .8f, 0, tint);
                cone(SKY, r, flare * .82f, SKY + side * 1.1f, r - 1, 0, ice);
                cone(SKY, r, flare * .41f, SKY + side * 2, r * .38f, 0, bloom);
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
