package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.Util;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.*;
import static java.lang.Math.*;

/** Collision hulls in local port space. Quarter turns match the renderer for manual and automatic pads. */
public final class HubDockCollision {
    private static Level clientLevel;
    private static Frame clientFrame;
    private static long received;
    private HubDockCollision() {}
    public static void receive(Level level,Frame frame) {
        clientLevel=frame==null?null:level;
        clientFrame=frame;
        received=Util.getMillis();
    }
    static List<VoxelShape> collide(List<VoxelShape> original,Level level,AABB box) {
        if(level.dimension()!=Level.OVERWORLD)return original;
        long now=Util.getMillis();
        if(level instanceof ServerLevel server) {
            var service=HubReactor.get(server.getServer());
            if(service==null || service.freight==null)return original;
            return shapes(original,box,service.freight.collision,now-service.freight.collisionAt);
        }
        if(clientFrame==null || level!=clientLevel || now-received>12000)return original;
        return shapes(original,box,clientFrame,now-received);
    }
    static List<VoxelShape> shapes(List<VoxelShape> src,AABB box,Frame frame,long delay) {
        if(frame==null)return src;
        var list=port(src,box,frame.normal(),delay);
        return port(list,box,frame.expert(),delay);
    }
    private static List<VoxelShape> port(List<VoxelShape> src,AABB area,Port port,long delay) {
        if(port==null)return src;
        var p=port.center();
        if(area.minY>p.getY()+11 || area.maxY<p.getY() || area.minX>p.getX()+17 || area.maxX<p.getX()-16
                || area.minZ>p.getZ()+17 || area.maxZ<p.getZ()-16)return src;
        var hull=new Hull(area,new ArrayList<>(src),port.turns(),p.getX()+.5,p.getY(),p.getZ()+.5);
        hull.box(0,-3.15,11.9,13.4,0,.53);
        hull.box(0,-4,6.7,11.4,.53,.72);
        hull.box(0,2.8,8,6.42,0,.77);
        hull.box(0,2.8,6.53,4.76,.77,1.38);
        hull.box(0,-12.3,6.72,5.07,0,1.06);
        hull.box(0,-14.74,7.1,.44,0,2.69);
        float elapsed=port.flight()==null?-1:(port.flight().elapsed()+delay)*.001f;
        float age=elapsed<0 || elapsed>=DURATION*.001f?-1:Math.max(0,elapsed-HubReactorDispatch.LAND*.001f)+5;
        float crane=craneZ(age);
        for(int s=-1;s<=1;s+=2) {
            hull.box(4.82*s,-4.47,3.06,20.86,0,.68);
            hull.box(6.14*s,-4.46,.85,20.85,0,1.03);
            hull.box(4.82*s,-4.44,.67,20.3,.68,1.26);
            hull.box(4.82*s,-14.6,1.54,1.12,.68,1.75);
            hull.box(4.82*s,5.48,1.54,1.12,.68,1.75);
            hull.box(3.15*s,-12.3,.62,4.66,1.06,1.78);
            hull.box(4.82*s,crane,1.5,3.9,1.26,2.56);
            hull.box(4.82*s,crane,1.18,1.44,2.56,9.17);
            float width=2.81f*(1-ease(age,11,14.35f)+ease(age,18.6f,19.92f));
            if(width>.01)hull.box(s*(2.84-width*.5),-12.3,width,4.33,1.06,1.37);
        }
        hull.box(0,crane,10.6,1.42,8.94,10.36);
        return hull.out.size()==src.size()?src:hull.out;
    }
    private static float ease(float t,float a,float b) {
        float k=min(1,max(0,(t-a)/(b-a)));
        return k*k*k*(10+k*(6*k-15));
    }
    public static float craneZ(float t) {
        return -5.4f+8.2f*ease(t,6.1f,7.8f)-15.1f*ease(t,10.5f,14.5f)+6.9f*ease(t,17.1f,20);
    }

    private record Hull(AABB area,List<VoxelShape> out,int turns,double x,double y,double z) {
        void box(double a,double b,double width,double depth,double lo,double hi) {
            if(area.minY>=y+hi || area.maxY<=y+lo)return;
            double cx=x+switch(turns){case 1->-b;case 2->-a;case 3->b;default->a;};
            double cz=z+switch(turns){case 1->a;case 2->-b;case 3->-a;default->b;};
            double dx=((turns&1)==0?width:depth)*.5,dz=((turns&1)==0?depth:width)*.5;
            if(area.intersects(cx-dx,y+lo,cz-dz,cx+dx,y+hi,cz+dz))
                out.add(Shapes.box(cx-dx,y+lo,cz-dz,cx+dx,y+hi,cz+dz));
        }
    }
}
