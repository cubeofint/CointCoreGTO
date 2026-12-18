package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import static Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene.*;
import static Crazer.cubeofinterest.cointcoregto.industry.ZenithFlight.ease;

/** Opposite traction drums. The outer line carries a counterweight, the inner one lifts the deck. */
final class ZenithWinch {
    private static final float AXLE = 68.85f, TRACK = 5.84f, RADIUS = 1.24f, HUB = TRACK - RADIUS;
    private static final float PICKUP = HUB - RADIUS;
    private static final int IVORY = 0xe5e9e3, GRAPHITE = 0x35383a, BRASS = 0xd8b066, CABLE = 0x818e98;
    private static final int STEPS = 16;
    private static final float[] X = new float[STEPS+1], Y = new float[STEPS+1];

    static {
        for (int i = 0; i <= STEPS; i++) {
            X[i] = RADIUS * cos(TAU * i / STEPS);
            Y[i] = RADIUS * sin(TAU * i / STEPS);
        }
    }

    private ZenithWinch() {}

    static float rotation(float lift) { return -lift / RADIUS; }
    static float weight(float lift) { return 65 - lift; }
    static float slack(float t) { return .39f * (1 - ease(6.7f, 9.3f, t) + ease(28.7f, 30, t)); }

    static void render(Scene s, Scene upper, float t, float lift, int lamp, VertexConsumer panels) {
        float y = weight(lift), foot = 4.27f + lift;
        float sag = slack(t);
        var pose = s.pose();
        for (int side : SIDES) {
            pose.pushPose();
            if (side < 0) pose.mulPose(Axis.YP.rotation(TAU * .5f));

            // Keep the eye on the moving cradle clear of the landing cylinders.
            s.box(PICKUP, foot, 5.16f, .52f, .50f, 1.74f, GRAPHITE);
            s.box(PICKUP, foot + .35f, TRACK, .45f, .56f, .46f, STEEL);
            float start = foot + .5f;
            if (sag > 0 && s.detail()) {
                for (int i = 0; i < 4; i++) {
                    float x0 = PICKUP - sag * i * (4-i) * .25f;
                    float x1 = PICKUP - sag * (i+1) * (3-i) * .25f;
                    pose.pushPose();
                    pose.translate((x0+x1)*.5f, start + 1.5f, TRACK);
                    pose.mulPose(Axis.ZP.rotation((float) Math.atan2(x0-x1, 3)));
                    s.box(0, 0, 0, .145f, 3.04f, .145f, CABLE);
                    pose.popPose();
                    start += 3;
                }
            }
            line(s, PICKUP, start);
            line(s, TRACK, y+2.55f);
            s.box(TRACK, y, TRACK, .8f, 5.4f, .8f, GRAPHITE);
            for (int j : SIDES) {
                s.box(TRACK, y+j*2, TRACK, .99f, .92f, .99f, IVORY);
                s.box(TRACK, y+j*1.4f, TRACK, .92f, .25f, .92f, lamp);
            }
            if (s.detail()) {
                s.box(PICKUP, foot + .67f, TRACK, .30f, .19f, .30f, BRASS);
                ZenithPanel.BEARING.face(s, panels, 1, PICKUP, foot, 6.05f, .46f, .46f);
                ZenithPanel.POST.face(s, panels, 1, TRACK, y, TRACK+.42f, .75f, 2.44f);
            }
            drum(upper, lift, lamp, panels);
            pose.popPose();
        }
    }

    private static void line(Scene s, float x, float start) {
        s.box(x, (start+AXLE)*.5f, TRACK, .145f, AXLE-start, .145f, CABLE);
    }

    private static void drum(Scene s, float lift, int lamp, VertexConsumer panels) {
        var pose = s.pose();
        // Diagonal bracket runs from the existing stay to the outboard bearing.
        pose.pushPose();
        pose.translate(HUB, AXLE, TRACK+.89f);
        pose.mulPose(Axis.YP.rotation(-.26f));
        pose.mulPose(Axis.ZP.rotation(-1.01f));
        s.box(2.78f, 0, 0, 5.88f, .63f, .62f, GRAPHITE);
        if (s.detail()) {
            s.box(2.56f, .17f, 0, 4.35f, .55f, .72f, IVORY);
            s.box(2.56f, .2f, 0, 3.93f, .14f, .77f, lamp);
        }
        pose.popPose();
        pose.pushPose();
        pose.translate(HUB, AXLE, TRACK);
        s.box(0, 0, .78f, .91f, .91f, .77f, STEEL);
        if (s.detail()) {
            s.box(0, 0, 1.19f, 1.23f, .73f, .27f, GRAPHITE);
            ZenithPanel.FAIRLEAD.face(s, panels, 1, 0, 0, 1.345f, 1.18f, .69f);
        }
        pose.mulPose(Axis.ZP.rotation(rotation(lift)));
        int step = s.detail() ? 1 : 2;
        for (int i=0; i<STEPS; i+=step)
            ZenithPanel.WINDING.wrap(s, panels, X[i], Y[i], X[i+step], Y[i+step], .49f);
        for (int j : SIDES) ZenithPanel.DRUM.face(s, panels, j, 0, 0, .50f*j, 2.95f, 2.95f);
        pose.popPose();
    }
}
