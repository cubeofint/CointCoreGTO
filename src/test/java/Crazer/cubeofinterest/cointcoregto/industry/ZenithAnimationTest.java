package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZenithAnimationTest {
    @Test void standbyUsesInstalledWindowsAndDropsSmallDetailsAtDistance() {
        int base = frame(ZenithTier.LUV, -1, true);
        int max = frame(ZenithTier.MAX, -1, true);
        assertTrue(max > base);
        assertTrue(max < 12_000, "Idle MAX vertices " + max);
        assertTrue(frame(ZenithTier.MAX, -1, false) < base);
    }

    @Test void rotatingShoesAndRestraintsStayBoundedForEveryLoadAndFlightPhase() {
        for (var tier : ZenithTier.values()) {
            for (float t : new float[]{0, 1.5f, 4, 5.8f, 7.55f, 8, 10, 13, 16, 17.5f, 18, 18.2f,
                    19.8f, 20.7f, 22.1f, 22.76f, 22.9f, 23, 23.5f, 25, 27, 28.7f, 29.99f}) {
                frame(tier, t, true);
                frame(tier, t, false);
            }
        }
    }

    // Capture all three passes without loading a level, a GPU or a RenderType.
    private static int frame(ZenithTier tier, float elapsed, boolean detail) {
        var matrices = new PoseStack();
        var mesh = new Bounds();
        float time = 3.2f + Math.max(0, elapsed) * tier.ticks() / 600;
        var scene = new ProjectWorksRenderer.Scene(matrices, mesh, mesh, elapsed >= 0, time, detail);
        ZenithAnimation.render(scene, elapsed, tier, tier.slots(), mesh);
        assertTrue(matrices.clear());
        assertTrue(mesh.count > 0 && mesh.count % 4 == 0);
        return mesh.count;
    }

    private static final class Bounds implements VertexConsumer {
        int count;
        public VertexConsumer vertex(double x, double y, double z) {
            if (!(Math.abs(x) <= 51.01 && Math.abs(z) <= 51.01 && y >= 0 && y <= 268))
                fail("Zenith vertex outside the site " + x + ", " + y + ", " + z);
            return this;
        }
        public VertexConsumer color(int r, int g, int b, int a) {
            if (a < 0 || a > 255) fail("Invalid light opacity " + a);
            return this;
        }
        public VertexConsumer uv(float u, float v) { return this; }
        public VertexConsumer overlayCoords(int u, int v) { return this; }
        public VertexConsumer uv2(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
        public void endVertex() { count++; }
        public void defaultColor(int r, int g, int b, int a) {}
        public void unsetDefaultColor() {}
    }
}
