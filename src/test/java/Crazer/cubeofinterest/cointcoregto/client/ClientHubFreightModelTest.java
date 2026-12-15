package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubFreightModelTest {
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
