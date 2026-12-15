package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** Local to the bore of the field generator. All motion is derived from the client's game clock. */
final class SingularityAnimation {
    private static final int PLUM = 0x3e265e, VIOLET = 0xac64ff, ROSE = 0xff70ba, ICE = 0x70edff;
    private static final int PEARL = 0xfff7ff, GOLD = 0xffc585;

    private SingularityAnimation() {}

    static void render(Scene s) {
        var pose = s.pose();
        if (s.active()) {
            for (int x : SIDES) for (int z : SIDES) {
                resonator(s, 12 * x, 20, 6 * z, 1, x * z);
                resonator(s, 8 * x, 9, 9 * z, .6f, -x * z);
            }
        }
        pose.pushPose();
        pose.translate(0, 15.5, 0);
        armature(s);
        if (s.active()) {
            // Recover the local sight line from the rigid model-view transform. Only the optical
            // silhouette faces the viewer. The accretion flow, coils and jets stay in world space.
            Matrix4f m = pose.last().pose();
            float x = -(m.m00() * m.m30() + m.m01() * m.m31() + m.m02() * m.m32());
            float y = -(m.m10() * m.m30() + m.m11() * m.m31() + m.m12() * m.m32());
            float z = -(m.m20() * m.m30() + m.m21() * m.m31() + m.m22() * m.m32());
            float yaw = (float) Math.atan2(x, z);
            float pitch = (float) Math.atan2(-y, Math.sqrt(x * x + z * z));
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(yaw));
            jets(s);
            pose.mulPose(Axis.XP.rotation(pitch));
            float pulse = 1 + .014f * sin(s.t() * 3);
            pose.scale(pulse, pulse, pulse);
            profile(s, HORIZON);
            if (s.detail()) streamers(s, true);
            pose.popPose();

            pose.mulPose(Axis.ZP.rotation(.27f + .07f * sin(s.t() * .65f)));
            pose.mulPose(Axis.XP.rotation(TAU / 4 + .24f + .05f * cos(s.t() * .8f)));
            profile(s, DISK);
            streamers(s, false);
        } else {
            // The empty magnetic cage remains visible with the field off.
            s.ring(3.35f, .24f, 0, 0, PLUM, EDGE);
            pose.mulPose(Axis.XP.rotation(1.15f));
            s.ring(3.65f, .13f, 0, 0, DARK, VIOLET);
        }
        pose.popPose();
    }

    // Floating, faceted crystals cap the four outer spires and the four lower pylons.
    private static void resonator(Scene s, int x, int y, int z, float size, int sign) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(size, size, size);
        float phase = sign * s.t() * 1.4f;
        float lift = 1.9f + .18f * sin(phase * 2);
        s.box(0, .34f, 0, .08f, .68f, .08f, ICE);
        s.box(0, .34f, 0, .31f, .68f, .31f, VIOLET, 84);
        pose.translate(0, lift, 0);
        pose.mulPose(Axis.YP.rotation(phase));
        for (int i = 0; i < 6; i++) {
            int c = i % 2 == 0 ? ICE : ROSE;
            for (int side : SIDES) {
                vertex(s, 0, side * 1.49f, 0, PEARL, 255);
                vertex(s, .64f, 0, 0, c, 245);
                vertex(s, .32f, 0, .554f, VIOLET, 232);
                vertex(s, 0, side * 1.49f, 0, PEARL, 255);
            }
            if (s.detail()) {
                s.box(.96f, 0, 0, .17f, .18f, .65f, PLUM);
                s.box(1.05f, 0, 0, .05f, .12f, .38f, c);
            }
            pose.mulPose(Axis.YP.rotation(TAU / 6));
        }
        pose.popPose();
    }

    private static void armature(Scene s) {
        var pose = s.pose();
        int light = s.active() ? ICE : 0x53789d;
        int glow = s.active() ? ROSE : 0x874c87;
        // Segmented stator with paired lock shoes and a second, precessing rotor.
        for (int layer = 0; layer < 2; layer++) {
            pose.pushPose();
            boolean outer = layer == 0;
            float radius = outer ? 9.56f : 8.60f;
            int units = outer ? 24 : 18;
            float length = TAU * radius / units;
            if (!outer) {
                pose.mulPose(Axis.YP.rotation(.28f * cos(.7f * s.t())));
                pose.mulPose(Axis.XP.rotation(.36f * sin(.7f * s.t())));
            }
            pose.mulPose(Axis.ZP.rotation(s.t() * (outer ? -.22f : .45f)));
            for (int i = 0; i < units; i++) {
                boolean clamp = i % (outer ? 4 : 3) == 0;
                int color = outer ? light : glow;
                s.box(radius, 0, 0, outer ? .52f : .32f, length * .92f, .51f, clamp ? STEEL : PLUM);
                if (clamp) {
                    s.box(radius, 0, 0, .78f, .98f, .69f, DARK);
                    s.box(radius, 0, 0, .83f, .24f, .8f, s.active() ? GOLD : STEEL);
                }
                if (s.detail() || !clamp) {
                    s.box(radius - .08f, .29f * length, 0, .14f, length * .32f, .53f, color);
                    if (s.detail()) {
                        s.box(radius + .1f, -.3f * length, 0, .09f, length * .23f, .56f, EDGE);
                        s.box(radius - .15f, -.38f * length, 0, .15f, .12f, .56f, color);
                    }
                }
                pose.mulPose(Axis.ZP.rotation(TAU / units));
            }
            pose.popPose();
        }
    }

    // Radial stops in the local XY plane. The disk and the lensed far side have separate falloffs.
    private record Stop(float radius, int rgb, int alpha) {}
    private static final Stop[] HORIZON = {
            new Stop(0, 0x02010a, 255), new Stop(2.60f, 0x070119, 255),
            new Stop(2.96f, 0x381051, 255), new Stop(3.04f, 0xa446ef, 255),
            new Stop(3.08f, PEARL, 255), new Stop(3.16f, PEARL, 255),
            new Stop(3.27f, 0xff9adc, 255), new Stop(3.60f, 0xd138ff, 210),
            new Stop(4.21f, 0x7331e2, 118), new Stop(5.65f, 0x471596, 0)
    };
    private static final Stop[] DISK = {
            new Stop(3.01f, GOLD, 0), new Stop(3.24f, PEARL, 255),
            new Stop(3.88f, 0xffcca2, 252), new Stop(4.85f, 0xff61af, 228),
            new Stop(5.67f, 0xca49fa, 193), new Stop(7.10f, 0x613dff, 117),
            new Stop(8.10f, 0x6533d9, 0)
    };

    private static void profile(Scene s, Stop[] stops) {
        int count = s.detail() ? 80 : 36;
        float px = 1, py = 0;
        for (int i = 1; i <= count; i++) {
            float a = i * TAU / count;
            float x = cos(a), y = sin(a);
            for (int j = 1; j < stops.length; j++) {
                Stop lo = stops[j - 1], hi = stops[j];
                vertex(s, px * lo.radius, py * lo.radius, 0, lo.rgb, lo.alpha);
                vertex(s, px * hi.radius, py * hi.radius, 0, hi.rgb, hi.alpha);
                vertex(s, x * hi.radius, y * hi.radius, 0, hi.rgb, hi.alpha);
                vertex(s, x * lo.radius, y * lo.radius, 0, lo.rgb, lo.alpha);
            }
            px = x;
            py = y;
        }
    }

    /** Spiral wisps shear around the horizon faster at smaller radii. */
    private static void streamers(Scene s, boolean horizon) {
        int count = horizon ? 12 : s.detail() ? 42 : 14;
        int steps = s.detail() ? 9 : 5;
        float clock = s.t();
        for (int i = 0; i < count; i++) {
            float u = (i * .618034f) % 1;
            float radius = horizon ? 3.17f + .85f * u : 3.32f + 4.3f * u;
            float width = .034f + .05f * (1 - u);
            float angle = 2.4f * i + clock * (horizon ? 1.6f - u : 2.9f - 2.1f * u);
            float length = .52f + (i % 5) * .17f;
            float height = horizon ? .06f : .14f * sin(i * 42f + clock * 1.7f);
            int color = i % 4 == 0 ? ICE : i % 3 == 0 ? GOLD : PEARL;
            float x = cos(angle), y = sin(angle), r = radius;
            int alpha = 245;
            for (int k = 1; k <= steps; k++) {
                float f = (float) k / steps;
                float nx = cos(angle - f * length), ny = sin(angle - f * length);
                float nr = radius * (1 + (horizon ? .05f : .075f) * f);
                int fade = (int) (245 * (1 - f));
                vertex(s, x * r, y * r, height, color, alpha);
                vertex(s, nx * nr, ny * nr, height, color, fade);
                vertex(s, nx * (nr + width), ny * (nr + width), height, color, fade);
                vertex(s, x * (r + width), y * (r + width), height, color, alpha);
                x = nx;
                y = ny;
                r = nr;
                alpha = fade;
            }
        }
    }

    private static void jets(Scene s) {
        for (int side : SIDES) {
            float start = side * 3.09f;
            float end = side < 0 ? -10.5f : 9.98f;
            float pulse = .9f + .15f * sin(5 * s.t() + side);
            for (int sign : SIDES) {
                // A white filament inside a wide, feathered magnetic sheath.
                vertex(s, 0, start, 0, PEARL, 255);
                vertex(s, sign * .1f, start, 0, ICE, 255);
                vertex(s, sign * .042f, end, 0, ICE, 255);
                vertex(s, 0, end, 0, PEARL, 255);
                vertex(s, sign * .1f, start, 0, ICE, 215);
                vertex(s, sign * pulse, start, 0, VIOLET, 0);
                vertex(s, sign * .45f, end, 0, VIOLET, 0);
                vertex(s, sign * .042f, end, 0, VIOLET, 163);
            }
            int count = s.detail() ? 26 : 8;
            for (int i = 0; i < count; i++) {
                float f = (s.t() * .57f + i * .38197f) % 1;
                float a = i * 2.4f + side * s.t() * 3;
                float r = .22f + f * (i % 6) * .46f;
                s.box(r * cos(a), side * (9.6f - 6.43f * f), r * sin(a),
                        .07f, .11f + f * .29f, .07f, i % 3 == 0 ? ICE : VIOLET, (int) (240 * sin(f * TAU / 2)));
            }
        }
    }

    private static void vertex(Scene s, float x, float y, float z, int color, int alpha) {
        s.buffer().vertex(s.pose().last().pose(), x, y, z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }
}
