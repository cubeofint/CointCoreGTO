package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** A small orthographic reactor. Draw the back of each coil before the core and its front afterwards. */
final class ClientHubReactorModel {
    private static final int SEGMENTS = 32;
    private static final float[] X = new float[SEGMENTS + 1], Z = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            X[i] = (float) Math.cos(2 * Math.PI * i / SEGMENTS);
            Z[i] = (float) Math.sin(2 * Math.PI * i / SEGMENTS);
        }
    }

    private final VertexConsumer out;
    private final Matrix4f pose;
    private final int normal, expert;
    private final float time;
    private final boolean running;
    private final float ignition;
    private float cos = 1, sin;

    static void draw(GuiGraphics g, int x, int y, int size, int normal, int expert, float time, float ignition) {
        g.flush();
        var stack = g.pose();
        stack.pushPose();
        stack.translate(x, y, 0);
        float scale = size / 128f;
        stack.scale(scale, scale, 1);
        new ClientHubReactorModel(g, normal, expert, time, ignition).render();
        stack.popPose();
        g.flush();
    }

    private ClientHubReactorModel(GuiGraphics g, int normal, int expert, float time, float ignition) {
        out = g.bufferSource().getBuffer(RenderType.gui());
        pose = g.pose().last().pose();
        this.normal = normal;
        this.expert = expert;
        this.time = time;
        this.ignition = ignition;
        running = normal == 10000 && expert == 10000 && (ignition < 0 || ignition >= 13);
    }

    private void vertex(float x, float y, int color) {
        out.vertex(pose, x, y, 0).color(color).endVertex();
    }

    private void panel(int i, float top, float bottom, float r, float endRadius, int color) {
        float u = X[i]*cos-Z[i]*sin, v = (Z[i]*cos+X[i]*sin)*.31f;
        float s = X[i+1]*cos-Z[i+1]*sin, t = (Z[i+1]*cos+X[i+1]*sin)*.31f;
        float a = u*r, b = top+v*r, c = s*r, d = top+t*r;
        float e = s*endRadius, f = bottom+t*endRadius, h = u*endRadius, k = bottom+v*endRadius;
        vertex(a,b,color);
        if ((c-a)*(k-b) < (d-b)*(h-a)) {
            vertex(c,d,color); vertex(e,f,color); vertex(h,k,color);
        } else {
            vertex(h,k,color); vertex(e,f,color); vertex(c,d,color);
        }
    }

    private static int shade(int rgb, float light) {
        return 0xff000000 | (int) ((rgb >> 16 & 255) * light) << 16
                | (int) ((rgb >> 8 & 255) * light) << 8 | (int) ((rgb & 255) * light);
    }

    private void drum(float y, float height, float radius, int metal, int light) {
        for (int i = 0; i < SEGMENTS / 2; i++) {
            float brightness = .38f + .56f * Math.max(0, .8f * Z[i] - .65f * X[i]);
            panel(i, y, y + height, radius, radius, shade(metal, i % 4 == 0 ? .27f : brightness));
            if (light != 0 && i % 4 != 0) panel(i, y + height * .32f, y + height * .53f, radius, radius, light);
        }
        for (int i = 0; i < SEGMENTS; i++) {
            panel(i, y, y, radius, 0, shade(metal, .63f - .18f * X[i]));
            panel(i, y, y, radius, radius * .94f, shade(0xa6c4df, .75f - .22f * X[i]));
        }
    }

    private void coils(boolean front) {
        for (int tier = 0; tier < 3; tier++) {
            float spin = Math.max(0, ignition - 3 - tier*.43f);
            float phase = (tier == 1 ? -1 : 1) * (spin*spin*.72f - .69f*Math.max(0,spin-9)*Math.max(0,spin-9));
            int shift = Math.round(phase);
            double angle = (phase-shift) * Math.PI / 16;
            cos = (float)Math.cos(angle);
            sin = (float)Math.sin(angle);
            float y = 16 - 17*tier + (tier-1)*Math.min(3,spin) * 1.2f;
            for (int i = front ? 0 : 16; i < (front ? 16 : 32); i++) {
                int segment = (i-shift)&31;
                boolean left = X[segment] + X[segment + 1] < 0;
                int active = left ? normal : expert;
                int step = tier * 8 + Math.min(i % 16, 15 - i % 16);
                boolean on = active * 24 >= (step + 1) * 10000;
                int paint = on ? (left ? 0x45dafa : 0xffb548) : 0x476387;
                int edge = on ? (left ? 0xff8df5ff : 0xffffe39b) : 0xff476182;
                boolean rib = segment % 4 == 0;
                int radius = rib ? 39 : 38;
                panel(i, y, y, radius, 29, shade(paint, rib ? .45f : .91f));
                panel(i, y, y+5, radius, radius, shade(paint, rib ? .33f : .68f));
                if (!rib) panel(i, y+1, y+2.5f, radius, radius, edge);
            }
        }
        cos = 1;
        sin = 0;
    }

    private void render() {
        int glow = running ? 0xff91ffee : 0xff4b90b2;
        drum(42, 6, 43, 0x455b7a, glow);
        drum(35, 7, 37, 0x91accc, 0);
        drum(29, 6, 28, 0x314765, glow);
        coils(false);
        drum(-30, 59, 14, 0x20385a, 0);
        float pulse = (float) Math.sin(time * 2.5f);
        for (int i = 0; i < 16; i++) {
            float light = .55f + .24f * Z[i] + .1f * pulse;
            int color = running ? 0x92fff8 : 0x346995;
            panel(i, -28, 28, 13, 13, shade(color, i % 4 == 0 ? .32f : light));
            if (i % 4 == 2) panel(i,-27,27,13,13, running ? 0xffedffff : 0xff6ba5ca);
        }
        float travel = ignition < 0 ? time * (running ? 16 : 5) : time*5 + ignition*ignition*1.2f;
        for (int n = 0; n < 4; n++) {
            float y = 22 - ((travel + 13*n) % 52);
            for (int i = 0; i < 16; i++) panel(i, y, y+1, 15, 15, glow);
        }
        coils(true);
        for (int side : new int[]{-1, 1}) {
            int accent = (side < 0 ? normal : expert) == 0 ? 0xff4d627e : side < 0 ? 0xff52e8ff : 0xffffbc50;
            float x = side * 35;
            for (int i = 0; i < 3; i++) {
                float w = 5-i*2;
                int color = i == 0 ? 0xff12233b : i == 1 ? 0xff69829e : accent;
                vertex(x-w,-24+i*3,color); vertex(x-w,37-i*3,color);
                vertex(x+w,37-i*3,color); vertex(x+w,-24+i*3,color);
            }
        }
        drum(-36, 8, 41, 0x536e91, glow);
        drum(-40, 4, 33, 0xa2bad1, 0);
        drum(-42, 2, 26, 0x1e3550, 0);
        drum(-45, 4, 19, 0x456182, glow);
        for (int i = 0; i < SEGMENTS; i++) {
            panel(i, -45,-45,15,0, running ? 0xff86ffec : 0xff11273e);
            panel(i, -45,-45,17,15,glow);
            if ((i + (int)(time*5)) % 8 < 3) panel(i, -40,-40,30,27,glow);
        }
    }
}
