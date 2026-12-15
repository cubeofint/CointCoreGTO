package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubFreightModelTest {
    @Test void builderClearsTheHookAndFitsThePanelBeforeRelease() {
        for (float height:new float[]{.5f,8.5f,39.5f,63.5f}) {
            for (int i=0;i<=1200;i++) {
                float t=i*.01f;
                var p=ClientHubBuilder.path(t,28,height,-77.5f);
                assertTrue(p.wings()>=-.0001 && p.wings()<=1.0001);
                if (p.z()>-10) assertTrue(p.y()<5.5f);
                if (p.z()< -14) assertEquals(28,p.x(),.4);
                if (t>=6.25f && t<7.91f) {
                    assertEquals(1,p.fit(),.0001);
                    assertEquals(0,p.release(),.0001);
                    assertEquals(-74.48,p.z(),.001);
                }
                if (p.y()>.4 && p.y()<1.65) assertEquals(1,p.doors(),.001);
            }
            var end=ClientHubBuilder.path(12,28,height,-77.5f);
            assertEquals(ClientHubBuilder.path(0,28,height,-77.5f).y(),end.y(),.001);
            assertEquals(0,end.doors(),.001);
        }
    }

    @Test void hangarAndTestStandFitInsideBothBaysIncludingTheReturnTrip() {
        var matrices=new PoseStack();
        var mesh=new Bounds();
        for (int side=0;side<2;side++) for (int i=-1;i<=240;i++) {
            float t=i*.05f;
            mesh.count=0;
            ClientHubBuilder.draw(matrices,mesh,side,t,0,ClientHubBuilder.TEST_HEIGHT,ClientHubBuilder.BENCH,i%2==0);
            assertTrue(mesh.count>0 && mesh.count%4==0);
            if (t>=8) ClientHubBuilder.finale(matrices,mesh,side,t-8);
        }
    }

    @Test void freightStopsOverEachDeckBeforeTheHoistMoves() {
        assertEquals(34,altitude(0),.001);
        assertEquals(0,altitude(5),.001);
        assertEquals(PAD,freightZ(10.5f),.001);
        assertEquals(PIT,freightZ(14.5f),.001);
        float previous=PAD;
        for (int i=0;i<=2000;i++) {
            float t=i/100f;
            float next=freightZ(t);
            assertTrue(next<=previous+.0001 && next>=PIT-.0001);
            if (t<=10.5f) assertEquals(PAD,next,.001);
            if (t>=14.5f) assertEquals(PIT,next,.001);
            previous=next;
        }
    }

    @Test void bothCranesStayInsideTheirOwnBayThroughoutTheCycle() {
        var matrices=new PoseStack();
        var mesh=new Bounds();
        for (int side=0;side<=1;side++) for (int frame=-1;frame<=200;frame++) {
            mesh.count=0;
            float t=frame*.1f;
            ClientHubFreightModel.draw(matrices,mesh,side,t,t,frame%2==0);
            assertTrue(mesh.count>0 && mesh.count%4==0);
        }
    }

    private static final class Bounds implements VertexConsumer {
        int count;
        public VertexConsumer vertex(double x,double y,double z) {
            // The bay spans 16 x 23 blocks, including the end stops at the project face.
            if (!(Math.abs(x)<8 && y>=-.001 && y<48 && z>=-16 && z<=7))
                fail("Dock vertex outside the site "+x+", "+y+", "+z);
            return this;
        }
        public VertexConsumer uv(float u,float v) {
            if (!(u>0 && u<1 && v>0 && v<1)) fail("Out of atlas bounds");
            return this;
        }
        public VertexConsumer color(int r,int g,int b,int a) { return this; }
        public VertexConsumer overlayCoords(int u,int v) { return this; }
        public VertexConsumer uv2(int u,int v) { return this; }
        public VertexConsumer normal(float x,float y,float z) { return this; }
        public void endVertex() { count++; }
        public void defaultColor(int r,int g,int b,int a) {}
        public void unsetDefaultColor() {}
    }
}
