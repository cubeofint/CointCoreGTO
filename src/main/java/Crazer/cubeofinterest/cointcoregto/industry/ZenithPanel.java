package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorksRenderer.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

/** All metalwork shares one depth-tested 1024x2048 texture. Tile units are 256 px. */
enum ZenithPanel {
    LEFT(0, 0, 1, 1), RIGHT(1, 0, 1, 1), RIBS(2, 0, 2, 1),
    POST(0, 1, 1, 2), PLATE(1, 1, 3, 1), GRILLE(1, 2, 3, 1),
    BEARING(0, 3, 1, 1), CHROME(1, 3, 1, 1), VENT(2, 3, 1, 1), STRIPES(3, 3, 1, 1),
    SIGN(0, 4, .5f, 3), RAIL(.5f, 4, .5f, 3), COINT(1, 4, 2, 1), PANEL(3, 4, 1, 2),
    LOUVERS(1, 5, 2, 1), CAR(1, 6, 1, 1), BEACON(2, 6, 1, 1), DRUM(3, 6, 1, 1),
    WINDING(0, 7, 2, 1), FAIRLEAD(2, 7, 2, 1);

    private final float u0, v0, u1, v1;

    ZenithPanel(float x, float y, float width, float height) {
        u0 = x * .25f + .5f / 1024;
        v0 = y * .125f + .5f / 2048;
        u1 = (x + width) * .25f - .5f / 1024;
        v1 = (y + height) * .125f - .5f / 2048;
    }

    /** Face either service aisle. The back is readable, not a reflected copy of the front. */
    void face(Scene s, VertexConsumer out, int side, float x, float y, float z, float w, float h) {
        clipped(s, out, side, x, y, z, w, h, Float.MAX_VALUE);
    }

    void clipped(Scene s, VertexConsumer out, int side, float x, float y, float z, float w, float h, float limit) {
        float left = x - w * .5f;
        float right = Math.min(x + w * .5f, limit);
        if (left >= right) return;
        float fraction = (right - left) / w;
        float u = side > 0 ? u0 + (u1 - u0) * fraction : u1 - (u1 - u0) * fraction;
        var m = s.pose().last().pose();
        float bottom = y - h * .5f, top = y + h * .5f;
        float a = side > 0 ? left : right, b = side > 0 ? right : left;
        float ua = side > 0 ? u0 : u, ub = side > 0 ? u : u1;
        vertex(out, m, a, top, z, ua, v0);
        vertex(out, m, a, bottom, z, ua, v1);
        vertex(out, m, b, bottom, z, ub, v1);
        vertex(out, m, b, top, z, ub, v0);
    }

    void side(Scene s, VertexConsumer out, int side, float x, float y, float z, float length, float h) {
        var m = s.pose().last().pose();
        float bottom = y - h * .5f, top = y + h * .5f;
        float a = z + side * length * .5f, b = z - side * length * .5f;
        vertex(out, m, x, top, a, u0, v0);
        vertex(out, m, x, bottom, a, u0, v1);
        vertex(out, m, x, bottom, b, u1, v1);
        vertex(out, m, x, top, b, u1, v0);
    }

    void roof(Scene s, VertexConsumer out, float x, float y, float z, float w, float length, float limit) {
        float left = x - w * .5f, right = Math.min(x + w * .5f, limit);
        if (left >= right) return;
        float v = v0 + (v1 - v0) * (right - left) / w;
        var m = s.pose().last().pose();
        float a = z - length * .5f, b = z + length * .5f;
        vertex(out, m, left, y, a, u0, v0);
        vertex(out, m, left, y, b, u1, v0);
        vertex(out, m, right, y, b, u1, v);
        vertex(out, m, right, y, a, u0, v);
    }

    // One winding segment around the Z axis. Both ends meet the rotating flanges.
    void wrap(Scene s, VertexConsumer out, float x, float y, float nextX, float nextY, float halfDepth) {
        var m = s.pose().last().pose();
        vertex(out, m, x, y, -halfDepth, u0, v0);
        vertex(out, m, nextX, nextY, -halfDepth, u0, v1);
        vertex(out, m, nextX, nextY, halfDepth, u1, v1);
        vertex(out, m, x, y, halfDepth, u1, v0);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, float x, float y, float z, float u, float v) {
        out.vertex(m, x, y, z).color(255,255,255,255).uv(u,v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
    }
}
