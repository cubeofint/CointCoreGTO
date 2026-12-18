package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ZenithAnimationTest {
    @Test void timeCorrectionsDoNotReverseThePlatformOrSnapBetweenTicks() {
        var clock = new ZenithAnimation.FlightClock();
        clock.tick(249,600,true);
        assertEquals(249.75f,clock.at(.75f));
        float last = clock.at(1);
        for (int age : new int[]{249,250,252,253,252,253,255,257,258,259}) {
            clock.tick(age,600,false);
            assertEquals(last,clock.at(0));
            assertTrue(clock.at(.75f) > clock.at(.25f));
            assertTrue(clock.at(1) - last <= 1.5f);
            last=clock.at(1);
        }
        for (int age=260;age<300;age++) clock.tick(age,600,false);
        assertEquals(300,clock.at(1),.001f);
        clock.tick(17,60,true);
        assertEquals(17.5f,clock.at(.5f));
        clock.tick(59,60,false);
        assertEquals(59.75f,clock.at(.75f));
        clock.tick(0,60,true);
        assertEquals(.25f,clock.at(.25f));
    }

    @Test void standbyUsesInstalledWindowsAndDropsSmallDetailsAtDistance() {
        int base = frame(ZenithTier.LUV, -1, true);
        int max = frame(ZenithTier.MAX, -1, true);
        assertTrue(max > base);
        assertTrue(max < 12_000, "Idle MAX vertices " + max);
        assertTrue(frame(ZenithTier.MAX, -1, false) < base);
    }

    @Test void idleMaxStaysWithinBudgetFromDeckToCrown() {
        for (int x : new int[]{0,5,12,25}) for (int y : new int[]{0,6,12,25,32,36,45,68})
            for (int z : new int[]{0,12,25,40,67}) {
                var matrices = new PoseStack();
                matrices.translate(-x, -y, -z);
                var mesh = new Bounds(x,y,z);
                var scene = new ProjectWorksRenderer.Scene(matrices, mesh, mesh, false, 3.2f, x*x+z*z<56*56);
                ZenithAnimation.render(scene, -1, ZenithTier.MAX, 12, mesh, mesh, true);
                assertTrue(mesh.count < 12_000, "Idle MAX " + mesh.count + " at " + x + "," + y + "," + z);
            }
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

    @Test void drumDisplacementMatchesBothLinesForTheEntireFlight() {
        assertEquals(ZenithWinch.slack(-1), ZenithWinch.slack(30));
        for (int tick=0; tick<=600; tick++) {
            float t=tick/20f, lift=ZenithFlight.at(t).cradle();
            assertEquals(lift, -ZenithWinch.rotation(lift)*1.24f, .0001f);
            assertEquals(65, ZenithWinch.weight(lift)+lift, .0001f);
            assertTrue(ZenithWinch.weight(lift)-2.7f > 3);
            if (lift>0) assertEquals(0, ZenithWinch.slack(t));
        }
    }

    @Test void deckAndCrownHaveIndependentCloseupRanges() {
        var matrices = new PoseStack();
        var mesh = new Bounds();
        var scene = new ProjectWorksRenderer.Scene(matrices, mesh, mesh, false, 0, true);
        matrices.translate(0,-6,-20);
        assertTrue(scene.nearHeight(6,28));
        assertFalse(scene.nearHeight(64,28));
        matrices.translate(0,-60,0);
        assertFalse(scene.nearHeight(6,28));
        assertTrue(scene.nearHeight(64,28));
        assertFalse(scene.distant().nearHeight(64,28));
    }

    @Test void stockAndReskinnedTowerHaveMountsButDisplacedOrMissingAnchorsDoNot() {
        assertTrue(ZenithAnimation.hasMounts(null));
        var rows=ZenithLayout.build().aisles();
        for (var aisle : rows) for (int i=0;i<aisle.length;i++)
            aisle[i]=aisle[i].replace('#',' ').replaceAll("[^ X]","A");
        var design=new StructureForm("project_zenith","Reskin",49,64,49,rows,
                java.util.Map.of('A',"minecraft:quartz_block"),java.util.Map.of());
        assertTrue(ZenithAnimation.hasMounts(design));
        assertFalse(ZenithAnimation.hasMounts(new StructureForm(design.id(),design.name(),49,64,49,
                rows,design.blocks(),design.facing(),new StructureForm.Cabin(23,0,24))));
        rows[39][63]=" ".repeat(49);
        assertFalse(ZenithAnimation.hasMounts(new StructureForm(design.id(),design.name(),49,64,49,
                rows,design.blocks(),design.facing())));
    }

    @Test void visibleBoxFacesDependOnTheSideOfEachPlane() {
        var matrices=new PoseStack();
        var mesh=new Bounds();
        var scene=new ProjectWorksRenderer.Scene(matrices,mesh,mesh,true,0,true).exterior();
        scene.box(0,3,5,1,1,1,0xffffff);
        assertEquals(8,mesh.count);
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
        matrices.translate(2, 3, 5);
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
        ZenithAnimation.render(scene, elapsed, tier, tier.slots(), mesh, panels, true);
        assertTrue(matrices.clear());
        assertTrue(mesh.count > 0 && mesh.count % 4 == 0);
        assertTrue(panels.count > 0 && panels.count % 4 == 0);
        // The large signs and the two drums stay visible from the edge of the site.
        if (!detail) assertTrue(panels.count < 600, "Far atlas vertices " + panels.count);
        return mesh.count + panels.count;
    }

    private static final class Bounds implements VertexConsumer {
        final int eyeX, eyeY, eyeZ;
        Bounds() { this(0,0,0); }
        Bounds(int x,int y,int z) { eyeX=x; eyeY=y; eyeZ=z; }
        int count;
        double maxX;
        float lastU;
        public VertexConsumer vertex(double x, double y, double z) {
            x+=eyeX;
            y+=eyeY;
            z+=eyeZ;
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
