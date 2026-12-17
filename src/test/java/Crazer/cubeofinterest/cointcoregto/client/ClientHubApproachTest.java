package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubApproachTest {
    @Test void launchStaysOnTheCorrectPlanetFromAnywhereOnTheStation() {
        for (int side=0; side<2; side++) {
            double lon=side==0?-.69:.66, lat=side==0?.315:.39;
            var centre=new Vector3f((float)(Math.sin(lon)*Math.cos(lat)),(float)Math.sin(lat),
                    (float)(-Math.cos(lon)*Math.cos(lat)));
            for (float range : new float[]{96, 512}) {
                for (int x : new int[]{-220,0,220}) {
                    var path=new ClientHubApproach(side,0,new Vector3f(x,-14,-110),range);
                    var p=new Vector3f();
                    float size=path.project(0,p);
                    assertTrue(size>0);
                    assertEquals(range,p.length(),.001);
                    assertEquals(1,Math.sin(p.angle(centre))/(side==0?.218:.159),.12);
                    for (int i=0;i<=500;i++) {
                        assertTrue(path.project(i*.06f,p)>0);
                        assertTrue(p.isFinite() && p.length()<=range+.001);
                    }
                }
            }
        }
    }

    @Test void bothLoadedCradlesClearAuroraAndMatchEveryDockOrientation() {
        for (int turn=0;turn<4;turn++) for (int side=0;side<2;side++) {
            float yaw=-(float)Math.PI*.5f*turn;
            var pad=new Vector3f(side==0?-8:8,0,39).rotateY(yaw);
            var path=new ClientHubApproach(side,turn,pad,640);
            var pose=new PoseStack();
            var mesh=new Probe();
            for (int i=0;i<=500;i++) {
                float t=i*.06f;
                path.vessel(pose,mesh,t);
                assertTrue(pose.last().pose().equals(new Matrix4f(),.00001f));
                if (t>=ClientHubApproach.VERTICAL) {
                    var centre=path.point(t,new Vector3f());
                    var expected=new Vector3f(0,DECK+2.55f+ClientHubApproach.lift(t),PAD).rotateY(yaw).add(pad);
                    assertTrue(centre.distance(expected)<.0001);
                }
            }
            assertTrue(mesh.count>0 && mesh.count%4==0);
            mesh.count=0;
            path.vessel(pose,mesh,30);
            int landed=mesh.count;
            mesh.checkFlight=false;
            var dock=new PoseStack();
            dock.last().pose().translate(pad).rotateY(yaw);
            mesh.count=0;
            new ClientHubFreightModel(dock,mesh,side,5,0,true).draw(true);
            int empty=mesh.count;
            mesh.count=0;
            draw(dock,mesh,side,5,0,true);
            assertEquals(empty+landed,mesh.count);
            assertEquals(0,ClientHubApproach.lift(30));
        }
    }

    @Test void onlyTheIncomingFlightIsSlower() {
        assertEquals(30,ClientHubApproach.LAND);
        assertEquals(-1,craneTime(-1));
        assertEquals(2.5f,craneTime(15));
        assertEquals(5,craneTime(30));
        assertEquals(9.1f,craneTime(34.1f),.00001);
        assertEquals(PIT,freightZ(craneTime(39.5f)),.00001);
        assertEquals(20,craneTime(45));
    }

    @Test void axialViewProducesNoInvalidTrailVertices() {
        var mesh=new Probe();
        ClientFreightTrail.draw(mesh,new Matrix4f(),(t,v)->v.set(0,t,0),3,.7f,1,0xffffff,1);
        assertEquals(0,mesh.count);
        ClientFreightTrail.draw(mesh,new Matrix4f(),(t,v)->v.set(t,t,50),3,.7f,1,0xffffff,1);
        assertTrue(mesh.count>0 && mesh.count%4==0);
    }

    @Test void thrustersShutDownBeforeDocking() {
        var path=new ClientHubApproach(1,0,new Vector3f(8,-6,-40),360);
        var mesh=new Probe();
        mesh.checkFlight=false;
        var frame=new Matrix4f();
        path.wake(mesh,frame,22.8f);
        assertTrue(mesh.count>0 && mesh.count%4==0);
        mesh.count=0;
        path.wake(mesh,frame,ClientHubApproach.ENGINES_OFF);
        path.wake(mesh,frame,ClientHubApproach.LAND);
        assertEquals(0,mesh.count);
    }

    private static final class Probe implements VertexConsumer {
        int count;
        boolean checkFlight=true;
        public VertexConsumer vertex(double x,double y,double z) {
            if (!Double.isFinite(x+y+z)) fail("Non-finite freight vertex");
            if (checkFlight && Math.abs(x)<24.5 && Math.abs(z)<24.5 && y<60)
                fail("Inside the reactor at "+x+", "+y+", "+z);
            return this;
        }
        public VertexConsumer uv(float u,float v) { return this; }
        public VertexConsumer color(int r,int g,int b,int a) { return this; }
        public VertexConsumer overlayCoords(int u,int v) { return this; }
        public VertexConsumer uv2(int u,int v) { return this; }
        public VertexConsumer normal(float x,float y,float z) { return this; }
        public void endVertex() { count++; }
        public void defaultColor(int r,int g,int b,int a) {}
        public void unsetDefaultColor() {}
    }
}
