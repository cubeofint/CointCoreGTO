package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static java.lang.Math.*;

/** Moving, player-only collision geometry. No blocks, entities or tickets are created for empty cars. */
public final class HubRailCabin {
    private HubRailCabin() {}

    // The logical client supplies its own visual clock. Do not reference client classes on the hub.
    private static boolean clientMoving;
    public static void clientPower(boolean powered,long tick) {
        clientMoving=!parked(!clientMoving,powered,tick);
    }
    public static boolean clientParked() { return !clientMoving; }

    public static List<VoxelShape> collide(List<VoxelShape> original,Player p,Vec3 delta,AABB box,Level level) {
        if(!HubOrbitLift.station(level))return original;
        var area=box.expandTowards(delta).inflate(1e-6);
        original=HubArchiveTerminal.collide(original,level,area);
        original=HubDockCollision.collide(original,level,area);
        if (box.minY+min(delta.y,0)>FLOOR+3.6 || box.maxY+max(delta.y,0)<FLOOR-.44
                || !nearTrack(p.getX(),p.getZ())) return original;
        boolean powered=level.isClientSide ? clientMoving : p instanceof ServerPlayer sp && HubMonorail.running(sp);
        return shapes(original,area,level.getGameTime(),powered);
    }

    static boolean nearTrack(double x,double z) {
        double r=(x-.5)*(x-.5)+(z-.5)*(z-.5);
        return r>(RADIUS-4)*(RADIUS-4) && r<(RADIUS+4)*(RADIUS+4);
    }

    static int sector(double x,double z,int phase) {
        return floorMod((int)round(atan2(x-.5,z-.5)/STEP-progress(phase)),COUNT);
    }

    static List<VoxelShape> shapes(List<VoxelShape> original,AABB area,long time,boolean powered) {
        int phase=powered ? floorMod(time,PERIOD) : 0;
        var mid=area.getCenter();
        int stop=sector(mid.x,mid.z,phase);
        double a=(stop+progress(phase))*STEP;
        double cx=x(a),cz=z(a);
        if (abs(mid.x-cx)>7 || abs(mid.z-cz)>7) return original;
        var hull=new Hull(area,new ArrayList<>(original),cx,cz,cos(a),sin(a));
        hull.box(-5.075,5.075,-1.82,1.82,-.44,.014);
        hull.box(-4.95,4.95,-1.84,1.84,3.03,3.29);
        hull.box(-4.18,4.18,-1.62,1.62,3.29,3.51);
        double gap=opening(phase)*1.32;
        for (int sign=-1;sign<=1;sign+=2) {
            double end=sign*4.82, side=sign*1.77;
            hull.box(end-.08,end+.08,-1.76,1.76,0,3.03);
            hull.box(-4.77,-gap,side-.1,side+.1,0,3.03);
            hull.box(gap,4.77,side-.1,side+.1,0,3.03);
            for (int j=-1;j<=1;j+=2) {
                double seat=j*3.01;
                hull.box(seat-1.25,seat+1.25,sign*1.27-.335,sign*1.27+.335,0,.685);
                hull.box(seat-1.25,seat+1.25,sign*1.57-.07,sign*1.57+.07,.685,1.28);
            }
        }
        return hull.out.size()==original.size() ? original : hull.out;
    }

    // Clip to the swept player area in car coordinates first. Tile only that small patch:
    // an enclosing world-aligned box would fill doorways and corners at diagonal stops.
    private record Hull(AABB area,List<VoxelShape> out,double x,double z,double c,double s) {
        void box(double l,double r,double f,double b,double low,double high) {
            if (area.maxY<=FLOOR+low || area.minY>=FLOOR+high || l>=r || f>=b) return;
            double dx=(area.minX+area.maxX)*.5-x,dz=(area.minZ+area.maxZ)*.5-z;
            double along=dx*c-dz*s,across=dx*s+dz*c;
            double du=(abs(c)*area.getXsize()+abs(s)*area.getZsize())*.5+.09;
            double dv=(abs(s)*area.getXsize()+abs(c)*area.getZsize())*.5+.09;
            l=max(l,along-du); r=min(r,along+du); f=max(f,across-dv); b=min(b,across+dv);
            if (l>=r || f>=b) return;
            boolean straight=abs(c*s)<1e-6;
            int nx=straight?1:(int)ceil((r-l)*8), nz=straight?1:(int)ceil((b-f)*8);
            double dw=(r-l)/nx,dd=(b-f)/nz;
            double hx=(abs(c)*dw+abs(s)*dd)*.5,hz=(abs(s)*dw+abs(c)*dd)*.5;
            for (int i=0;i<nx;i++) for (int j=0;j<nz;j++) {
                double u=l+dw*(i+.5),v=f+dd*(j+.5);
                double px=x+c*u+s*v,pz=z-s*u+c*v;
                if (area.intersects(px-hx,FLOOR+low,pz-hz,px+hx,FLOOR+high,pz+hz))
                    out.add(Shapes.box(px-hx,FLOOR+low,pz-hz,px+hx,FLOOR+high,pz+hz));
            }
        }
    }
}
