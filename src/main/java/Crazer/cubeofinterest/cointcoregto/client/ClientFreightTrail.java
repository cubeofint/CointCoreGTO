package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A tapered exhaust ribbon in eye-relative coordinates. No particles or retained client state. */
final class ClientFreightTrail {
    private ClientFreightTrail() {}

    interface Path {
        Vector3f point(float time, Vector3f dest);
    }

    private static final class Sample {
        final Vector3f centre = new Vector3f(), axis = new Vector3f();
        float fade;
    }

    static void draw(VertexConsumer out, Matrix4f frame, Path path, float t, float length,
                     float size, int tint, float opacity) {
        if (length <= 0 || opacity <= 0) return;
        var a = new Sample();
        var b = new Sample();
        path.point(t, a.centre);
        a.fade = 1;
        for (int i = 1; i <= 24; i++) {
            float u = i / 24f;
            b.fade = 1 - u;
            path.point(t - u * length, b.centre);
            a.centre.cross(b.centre, b.axis);
            // The camera can look straight along a descent, including from the pad itself.
            if (b.axis.lengthSquared() < 1e-16f) continue;
            b.axis.normalize(size);
            if (i == 1 || a.axis.lengthSquared() == 0) a.axis.set(b.axis);
            segment(out, frame, a, b, tint, opacity);
            var swap = a;
            a = b;
            b = swap;
        }
    }

    static void brake(VertexConsumer out, Matrix4f frame, Vector3f nozzle, float length, int tint, float opacity) {
        var a = new Sample();
        a.centre.set(nozzle);
        a.axis.set(nozzle.z, 0, -nozzle.x);
        if (a.axis.lengthSquared() < .0001f) return;
        a.axis.normalize(.36f);
        a.fade = 1;
        var b = new Sample();
        b.centre.set(nozzle).sub(0, length, 0);
        segment(out, frame, a, b, tint, opacity);
    }

    private static void segment(VertexConsumer out, Matrix4f frame, Sample a, Sample b, int tint, float opacity) {
        strip(out, frame, a, b, 2.45f, tint, .40f * opacity);
        strip(out, frame, a, b, 1.05f, tint, .96f * opacity);
        strip(out, frame, a, b, .36f, 0xf3ffff, opacity);
    }

    private static void strip(VertexConsumer out, Matrix4f frame, Sample a, Sample b, float width, int rgb, float alpha) {
        int start = (int)(255 * alpha * a.fade) << 24 | rgb;
        int end = (int)(255 * alpha * b.fade) << 24 | rgb;
        vertex(out, frame, a, width, rgb);
        vertex(out, frame, a, 0, start);
        vertex(out, frame, b, 0, end);
        vertex(out, frame, b, width, rgb);
        vertex(out, frame, a, 0, start);
        vertex(out, frame, a, -width, rgb);
        vertex(out, frame, b, -width, rgb);
        vertex(out, frame, b, 0, end);
    }

    private static void vertex(VertexConsumer out, Matrix4f frame, Sample p, float width, int color) {
        float s = width * p.fade;
        var v = p.centre;
        var n = p.axis;
        out.vertex(frame, v.x + n.x*s, v.y + n.y*s, v.z + n.z*s).color(color).endVertex();
    }
}
