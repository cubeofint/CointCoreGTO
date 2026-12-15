package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.math.Axis;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;

/** Moving hardware occupies only the clearances in OrbitalLayouts. */
final class OrbitalAnimation {
    private static final int MINT = 0x42ffcd, GOLD = 0xffba43, JADE = 0x176762;
    private static final int CYAN = 0x30deff, PINK = 0xff459e, VIOLET = 0x8850fc;
    private static final int ICE = 0xe7fbff, BRASS = 0xb57836, CERAMIC = 0xd8e5ee;

    private OrbitalAnimation() {}

    static void centrifuge(Scene s) {
        var pose = s.pose();
        int light = s.active() ? MINT : JADE;
        s.box(0, 13.5f, 0, 2.8f, 17, 2.8f, DARK);
        for (int i = 0; i < 12; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i * TAU / 12));
            s.box(1.86f, 13.5f, 0, .48f, 16.9f, .85f, STEEL);
            s.box(2.12f, 13.5f, 0, .1f, 16.9f, .25f, light);
            pose.popPose();
        }
        s.ring(2.3f, .6f, 13.5f, 0, JADE, BRASS);
        for (int side : SIDES) {
            float bearing = 13.5f + side * 7.85f;
            s.ring(2.71f, .75f, bearing, 0, DARK, EDGE);
            s.ring(2.91f, .23f, bearing - side * .56f, 0, BRASS, light);

            // Opposing rotors run at different speeds. The sample buckets swing outwards
            // from their pivots under load, with space for both banks to coast independently.
            float rotor = side * s.t() * TAU / (side > 0 ? 5 : 6);
            float hingeY = 13.5f + side * 5.61f;
            int tint = side > 0 ? MINT : GOLD;
            s.ring(2.51f, .48f, hingeY, rotor, STEEL, BRASS);
            for (int i = 0; i < 6; i++) {
                pose.pushPose();
                pose.translate(0, hingeY, 0);
                pose.mulPose(Axis.YP.rotation(rotor + i * TAU / 6 + side * TAU / 24));
                s.box(4.48f, 0, 0, 4.33f, .72f, .92f, DARK);
                s.box(4.58f, .39f, 0, 3.32f, .15f, .57f, BRASS);
                s.box(4.53f, 0, 0, 2.71f, .21f, .95f, s.active() ? tint : STEEL);
                s.box(6.75f, 0, 0, 1.12f, 1.2f, 2.46f, EDGE);
                pose.translate(6.75f, 0, 0);
                pose.mulPose(Axis.ZP.rotation(side * (s.active() ? .52f : .07f)));
                bucket(s, side, tint, i);
                pose.popPose();
            }
        }
    }

    private static void bucket(Scene s, int side, int tint, int index) {
        float y = -side * 1.95f;
        s.box(0, y, 0, 1.45f, 3.9f, 1.45f, INK);
        s.box(0, y, 0, 1.63f, 2.5f, 1.63f, s.active() ? tint : JADE);
        for (int end : SIDES) {
            s.box(0, y + end * 1.66f, 0, 2.04f, .88f, 2.04f, CERAMIC);
            s.box(0, y + end * 1.31f, 0, 2.09f, .22f, 2.09f, BRASS);
            s.box(0, y + end * 2.19f, 0, 1.5f, .29f, 1.51f, DARK);
            for (int edge : SIDES)
                s.box(.83f * end, y, .83f * edge, .23f, 2.43f, .23f, DARK);
        }
        if (!s.active()) return;
        float level = (s.t() * .75f + index / 6f) % 1;
        s.box(0, y - side * (level - .5f) * 2.15f, 0, 1.69f, .22f, 1.69f, ICE);
        if (s.detail()) {
            s.box(0, y, 0, 1.96f, 2.39f, 1.96f, tint, 47);
            // Polished rails are fixed to the canister. Fragments trail the tangent.
            for (int i = 1; i <= 5; i++) {
                float len = .59f * i;
                s.box(-len * len / 16, y, side * (1 + len), .25f, .28f, .52f, tint, 166 - 26 * i);
            }
        }
    }

    static void collider(Scene s) {
        var pose = s.pose();
        pose.pushPose();
        pose.translate(0, 10.5f, 0);
        float cycle = s.t() * .5f % 1;
        float flight = Math.max(0, Math.min(1, (cycle - .2f) / .4f));
        float impact = Math.max(0, (cycle - .6f) / .4f);
        for (int side : SIDES) {
            int tint = side < 0 ? CYAN : PINK;
            float angle = side * TAU * cycle;
            // Lens petals and injection nozzles rotate around the X axis.
            for (int i = 0; i < 12; i++) {
                pose.pushPose();
                pose.mulPose(Axis.XP.rotation(angle + i * TAU / 12));
                s.box(side * 15.58f, 2.29f, 0, 1.84f, 1.15f, 1.12f, DARK);
                s.box(side * 14.56f, 2.29f, 0, .42f, .88f, 1.04f, CERAMIC);
                s.box(side * 14.32f, 2.29f, 0, .19f, .48f, .88f, s.active() ? tint : STEEL);
                s.box(side * 9, 2.92f, 0, .65f, .59f, 1.45f, i % 3 == 0 ? EDGE : DARK);
                if (s.active()) {
                    float near = 1 - Math.min(1, Math.abs(6.5f - flight * 15.5f) * .35f);
                    s.box(side * 9, 2.52f, 0, .39f, .22f + near * .91f, 1.17f, tint);
                }
                pose.popPose();
            }
            if (!s.active()) continue;
            float head = 15.5f * (1 - flight);
            float length = 15.5f - head;
            if (length > 0 && impact < .59f) {
                int alpha = (int) (208 * (1 - impact / .59f));
                float x = side * (head + length / 2);
                s.box(x, 0, 0, length, .22f, .22f, ICE, alpha);
                s.box(x, 0, 0, length, .64f, .64f, tint, alpha / 2);
                s.box(x, 0, 0, length, 1.08f, 1.08f, tint, alpha / 5);
            }
            if (impact == 0) {
                float size = .64f + .62f * Math.min(1, cycle * 5);
                s.box(side * head, 0, 0, size, size, size, ICE);
                s.box(side * head, 0, 0, size + .59f, size + .59f, size + .59f, tint, 94);
            }
            if (s.detail() && impact == 0) {
                for (int j = 0; j < 20; j++) {
                    float distance = (j * .05f + cycle * 5) % 1;
                    float radius = .43f + distance * .97f;
                    float phase = angle * 3 + distance * TAU * 2;
                    s.box(side * (head + distance * length), sin(phase) * radius,
                            cos(phase) * radius, .43f, .16f, .16f, tint, 185);
                }
            }
        }
        if (s.active() && impact > 0) collision(s, impact);
        pose.popPose();
    }

    private static void collision(Scene s, float u) {
        var pose = s.pose();
        float fade = 1 - u;
        float radius = .53f + 3.68f * (1 - fade * fade);
        float core = 2.32f * fade;
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation(.79f + u * TAU));
        pose.mulPose(Axis.XP.rotation(.64f + u * TAU));
        s.box(0, 0, 0, core, core, core, ICE);
        s.box(0, 0, 0, 1.36f * core, 1.36f * core, 1.36f * core, VIOLET, 89);
        pose.popPose();
        // A shock wave expands in the plane of the detector. Streaks leave at
        // different angles and velocities without generating random state per frame.
        for (int i = 0; i < 24; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(TAU * i / 24));
            s.box(radius, 0, 0, .24f, radius * .26f, .35f, ICE, (int) (184 * fade));
            if (s.detail()) {
                float r = radius * (.53f + (i * 7 % 11) * .045f);
                s.box(r, 0, sin(i * 2.4f) * u * 3, .71f, .17f, .17f,
                        i % 2 == 0 ? CYAN : PINK, (int) (249 * fade));
            }
            pose.popPose();
        }
    }
}
