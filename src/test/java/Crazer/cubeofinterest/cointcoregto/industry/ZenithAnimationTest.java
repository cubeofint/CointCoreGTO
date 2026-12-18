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

    @Test void suspensionSettlesBeforeHandoffAndHasNoIdleDisplacement() {
        for (var tier : ZenithTier.values()) {
            float rate = tier.ticks() / 600f;
            assertEquals(0, ZenithAnimation.suspension(-1, rate));
            assertEquals(0, ZenithAnimation.suspension(9.35f, rate));
            assertTrue(ZenithAnimation.suspension(9.4f, rate) < 0);
            for (float time = 9; time < 12; time += .01f)
                assertTrue(Math.abs(ZenithAnimation.suspension(time, rate)) <= .084f);
            assertEquals(0, ZenithAnimation.suspension(12, rate));
            assertEquals(0, ZenithAnimation.suspension(ZenithFlight.RELEASE, rate));
        }
    }

    @Test void freightPanelsClipAtTheIntakeAndReverseOnTheOppositeSide() {
        var matrices = new PoseStack();
        var panels = new Bounds();
        var scene = new ProjectWorksRenderer.Scene(matrices, panels, panels, true, 0, true);
        for (int face : new int[]{-1, 1}) {
            int before = panels.count;
            ZenithPanel.LEFT.clipped(scene, panels, face, 17, 7, 3, 2, 2, 15);
            assertEquals(before, panels.count);
            ZenithPanel.LEFT.clipped(scene, panels, face, 15, 7, 3, 2, 2, 15);
            assertEquals(before+4, panels.count);
            assertEquals(15, panels.maxX);
            assertEquals(face > 0 ? .125f : .25f - .5f/1024, panels.lastU, .00001f);
        }
    }

    @Test void editedShaftScalesKeepAllFacesWhenTheCameraTransformIsNotRigid() {
        var matrices = new PoseStack();
        var mesh = new Bounds();
        var scene = new ProjectWorksRenderer.Scene(matrices, mesh, mesh, true, 0, true);
        matrices.translate(0, 3, 5);
        scene.exterior().box(0, 0, 0, 1, 1, 1, 0xffffff);
        assertEquals(12, mesh.count);
        matrices.scale(.5f, 1.25f, .5f);
        scene.exterior().box(0, 0, 0, 1, 1, 1, 0xffffff);
        assertEquals(12 + 24, mesh.count);
    }

    // Capture the rendering passes without loading a level, a GPU or a RenderType.
    private static int frame(ZenithTier tier, float elapsed, boolean detail) {
        var matrices = new PoseStack();
        var mesh = new Bounds();
        float time = 3.2f + Math.max(0, elapsed) * tier.ticks() / 600;
        var scene = new ProjectWorksRenderer.Scene(matrices, mesh, mesh, elapsed >= 0, time, detail);
        var panels = new Bounds();
        ZenithAnimation.render(scene, elapsed, tier, tier.slots(), mesh, panels);
        assertTrue(matrices.clear());
        assertTrue(mesh.count > 0 && mesh.count % 4 == 0);
        if (detail) assertTrue(panels.count > 0 && panels.count % 4 == 0);
        else assertEquals(0, panels.count);
        return mesh.count + panels.count;
    }

    private static final class Bounds implements VertexConsumer {
        int count;
        double maxX;
        float lastU;
        public VertexConsumer vertex(double x, double y, double z) {
            maxX = Math.max(x, maxX);
            if (!(Math.abs(x) <= 51.01 && Math.abs(z) <= 51.01 && y >= 0 && y <= 268))
                fail("Zenith vertex outside the site " + x + ", " + y + ", " + z);
            return this;
        }
        public VertexConsumer color(int r, int g, int b, int a) {
            if (a < 0 || a > 255) fail("Invalid light opacity " + a);
            return this;
        }
        public VertexConsumer uv(float u, float v) {
            assertTrue(u >= 0 && v >= 0 && u <= 1 && v <= 1);
            lastU = u;
            return this;
        }
        public VertexConsumer overlayCoords(int u, int v) { return this; }
        public VertexConsumer uv2(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
        public void endVertex() { count++; }
        public void defaultColor(int r, int g, int b, int a) {}
        public void unsetDefaultColor() {}
    }
}
