package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** All geometry is local to the two machines. Coils and mirrors park when GT stops processing. */
final class HorizonAnimation {
    private static final int IVORY = 0xfff1cc, GOLD = 0xffbc43, BRONZE = 0xa4552a, AMBER = 0xff6a16;
    private static final int ICE = 0x46f7ff, LILAC = 0xca89ff, INDIGO = 0x5347ee, PEARL = 0xf6fcff;

    private HorizonAnimation() {}

    static void heliosphere(Scene s) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 16.5, 0);
        // Two independent crowns. The equator opens as the six sails on each hub feather.
        for (int pole : SIDES) {
            pose.pushPose();
            if (pole < 0) pose.mulPose(Axis.XP.rotation(TAU / 2));
            pose.mulPose(Axis.YP.rotation(.33f * s.t() + pole * TAU / 24));
            s.ring(1.94f, .29f, 8.55f, 0, BRONZE, IVORY);
            s.ring(1.15f, .19f, 8.98f, -s.t(), DARK, s.active() ? GOLD : STEEL);
            for (int blade = 0; blade < 6; blade++) {
                pose.pushPose();
                float phase = blade * TAU / 6;
                pose.mulPose(Axis.YP.rotation(phase));
                float tilt = .25f + .38f * sin(1.1f * s.t() + 2 * phase + pole * .5f);
                for (int i = 0; i < 5; i++) {
                    // Adjacent mirror facets lie on the same meridian with a slight helical twist.
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotation(i * .088f));
                    pose.mulPose(Axis.ZP.rotation(-.333f - i * .241f));
                    pose.translate(0, 8.72, 0);
                    pose.mulPose(Axis.XP.rotation(tilt));
                    float span = 1.21f + .72f * (i < 3 ? i : 5 - i);
                    s.box(0, 0, 0, 2.11f, .32f, span, i == 4 ? BRONZE : IVORY);
                    s.box(0, .04f, 0, 2.15f, .46f, .38f, GOLD);
                    if (s.detail()) {
                        for (int side : SIDES) {
                            s.box(0, 0, side * (span * .25f + .08f), 1.74f, .38f,
                                    span * .5f - .4f, i == 4 ? AMBER : 0x504139);
                        }
                    }
                    if (i == 4) {
                        s.box(.74f, 0, 0, .56f, .57f, span + .13f, DARK);
                        s.box(1.04f, 0, 0, .13f, .42f, span, s.active() ? IVORY : BRONZE);
                    }
                    pose.popPose();
                }
                pose.popPose();
            }
            pose.popPose();
        }

        // A gilded, open triangular cage rather than a solid centre. Light rolls around
        // its sloping facets and feeds the two counter-rotating streams of collectors.
        pose.mulPose(Axis.ZP.rotation(.24f));
        pose.mulPose(Axis.YP.rotation(-.65f * s.t()));
        for (int i = 0; i < 6; i++) {
            int light = s.active() ? (i % 2 == 0 ? GOLD : IVORY) : BRONZE;
            beam(s, 3.9f, 0, 0, 1.95f, 0, -3.3775f, .16f, light, 255);
            for (int pole : SIDES) {
                beam(s, 3.9f, 0, 0, 0, 5.3f * pole, 0, .17f, light, 255);
                if (s.active()) {
                    point(s, 3.9f, 0, 0, GOLD, 110);
                    point(s, 1.95f, 0, -3.3775f, AMBER, 44);
                    point(s, 0, 5.3f * pole, 0, IVORY, 180);
                    point(s, 0, 5.3f * pole, 0, IVORY, 180);
                }
            }
            s.box(3.9f, 0, 0, .56f, .74f, .56f, BRONZE);
            s.box(3.9f, 0, 0, .61f, .26f, .61f, light);
            pose.mulPose(Axis.YP.rotation(TAU / 6));
        }
        if (s.active()) {
            float wave = .5f + .5f * cos(3 * s.t());
            for (int pass = 0; pass < 3; pass++) {
                float w = .82f + .84f * pass + .23f * wave;
                s.box(0, 0, 0, w, 7.6f - pass, w, pass == 0 ? PEARL : GOLD,
                        pass == 0 ? 255 : pass == 1 ? 122 : 54);
            }
            for (int side : SIDES) {
                pose.pushPose();
                pose.mulPose(Axis.XP.rotation(side * .75f));
                int count = s.detail() ? 32 : 14;
                for (int i = 0; i < count; i++) {
                    float angle = i * TAU / count + side * s.t();
                    float size = i % 4 == 0 ? .42f : .16f;
                    float radius = 6.43f + side * .47f;
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotation(angle));
                    s.box(radius, 0, 0, size, size, .75f, i % 4 == 0 ? IVORY : GOLD);
                    if (s.detail()) s.box(radius, 0, 0, size * 2, size * 2, 1.2f, AMBER, 70);
                    pose.popPose();
                }
                pose.popPose();
            }
        }
        pose.popPose();
    }

    static void architect(Scene s) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 16.5, 0);
        if (s.active()) {
            // The four lenses are in the inner walls at (±12,16,±11).
            for (int x : SIDES) for (int z : SIDES) {
                int tint = x == z ? ICE : LILAC;
                // Leave half the diagonal beam's width clear of the lens face.
                float a = x * 11.36f, b = z * 11;
                beam(s, a, 0, b, 0, 0, 0, .08f, PEARL, 230);
                beam(s, a, 0, b, 0, 0, 0, .33f, tint, 88);
                for (int i = 0; i < 5; i++) {
                    float r = .96f - .19f * ((s.t() * 2.2f + i) % 5);
                    beam(s, a * r, 0, b * r, a * (r + .035f), 0, b * (r + .035f), .22f, tint, 255);
                }
            }
        }
        pose.mulPose(Axis.YP.rotation(.56f + .21f * s.t()));
        pose.mulPose(Axis.XP.rotation(-.33f));
        // Project the 16 corners of a hypercube after rotating in the XW and YZ
        // planes. An edge flips exactly one bit, so none of the 32 lines is repeated.
        float u = .59f * s.t(), v = .37f * s.t();
        float cu = cos(u), su = sin(u), cv = cos(v), sv = sin(v);
        float[] p = new float[48];
        for (int i = 0; i < 16; i++) {
            int x = sign(i, 1), y = sign(i, 2), z = sign(i, 4), w = sign(i, 8);
            float scale = 15f / (4 - (x * su + w * cu));
            p[3 * i] = scale * (x * cu - w * su);
            p[3 * i + 1] = scale * (y * cv - z * sv);
            p[3 * i + 2] = scale * (y * sv + z * cv);
        }
        for (int i = 0; i < 16; i++) {
            int a = i * 3;
            int tint = s.active() ? (i < 8 ? ICE : LILAC) : STEEL;
            s.box(p[a], p[a + 1], p[a + 2], .84f, .84f, .84f, DARK);
            for (int bit = 1; bit <= 8; bit *= 2) {
                if ((i & bit) != 0) continue;
                int b = (i | bit) * 3;
                int edge = bit == 8 ? PEARL : tint;
                beam(s, p[a], p[a + 1], p[a + 2], p[b], p[b + 1], p[b + 2], .15f, edge, 255);
                if (s.active() && s.detail()) {
                    beam(s, p[a], p[a + 1], p[a + 2], p[b], p[b + 1], p[b + 2], .42f, edge, 46);
                }
            }
            s.box(p[a], p[a + 1], p[a + 2], .97f, .28f, .97f, tint);
            s.box(p[a], p[a + 1], p[a + 2], .25f, .97f, .25f, PEARL);
            if (s.active()) {
                // Twelve softly tinted faces of the two opposite cells.
                for (int bit = 1; bit <= 4; bit *= 2) {
                    int next = bit == 4 ? 1 : bit * 2;
                    if ((i & (bit | next)) != 0) continue;
                    int b = (i | bit) * 3, c = (i | bit | next) * 3, d = (i | next) * 3;
                    int alpha = 46 + (int) (26 * sin(3 * s.t() + bit + i));
                    point(s, p[a], p[a + 1], p[a + 2], tint, alpha);
                    point(s, p[b], p[b + 1], p[b + 2], INDIGO, 8);
                    point(s, p[c], p[c + 1], p[c + 2], tint, alpha);
                    point(s, p[d], p[d + 1], p[d + 2], INDIGO, 8);
                }
            }
        }
        if (s.active()) {
            pose.mulPose(Axis.ZP.rotation(s.t()));
            pose.mulPose(Axis.XP.rotation(.77f));
            s.box(0, 0, 0, 1.85f, 1.85f, 1.85f, PEARL);
            for (int i = 0; i < 4; i++) {
                float f = (s.t() * .52f + .25f * i) % 1;
                float size = 2.1f + f * 3.3f;
                s.box(0, 0, 0, size, size, size, i % 2 == 0 ? ICE : INDIGO, (int) (132 * (1 - f)));
            }
        }
        pose.popPose();
    }

    private static int sign(int i, int mask) { return (i & mask) == 0 ? -1 : 1; }

    private static void beam(Scene s, float x, float y, float z, float ex, float ey, float ez,
                             float size, int tint, int alpha) {
        float dx = ex - x, dy = ey - y, dz = ez - z;
        float flat = dx * dx + dz * dz;
        float length = (float) Math.sqrt(flat + dy * dy);
        if (length < .01f) return;
        var pose = s.pose();
        pose.pushPose();
        pose.translate((x + ex) * .5f, (y + ey) * .5f, (z + ez) * .5f);
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(dx, dz)));
        pose.mulPose(Axis.XP.rotation((float) -Math.atan2(dy, Math.sqrt(flat))));
        s.box(0, 0, 0, size, size, length, tint, alpha);
        pose.popPose();
    }

    private static void point(Scene s, float x, float y, float z, int color, int alpha) {
        s.buffer().vertex(s.pose().last().pose(), x, y, z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }
}
