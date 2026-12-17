package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubStationBoard.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Vertical station displays. Keep text upright, and positive local Z towards the reader on either face. */
final class ClientHubDisplay {
    // Keep room for the scene around an archive, even at the largest Minecraft GUI scale.
    static float inspectorScale(int width,int height,int designWidth,int designHeight) {
        return Math.min(width/(float)designWidth,height/(float)designHeight)*.74f;
    }

    final Vec3 center;
    final AABB bounds;
    final float unit;
    final float width,height;
    private final AABB local;
    private final float angle;

    ClientHubDisplay(AABB original,float pixel,Pose offset) {
        center=offset.move(original.getCenter());
        width=(float)original.getXsize()/pixel;
        height=(float)original.getYsize()/pixel;
        unit=pixel*offset.factor();
        angle=(float)offset.angle();
        double x=width*unit*.5,y=height*unit*.5,z=original.getZsize()*.5;
        local=new AABB(-x,-y,-z,x,y,z);
        double c=Math.abs(Math.cos(angle)),s=Math.abs(Math.sin(angle));
        double dx=x*c+z*s,dz=z*c+x*s;
        bounds=new AABB(-dx,-y,-dz,dx,y,dz).move(center);
    }

    private Vec3 local(Vec3 point) { return point.subtract(center).yRot(-angle); }

    double distance(Vec3 point) { return local.distanceToSqr(local(point)); }

    double hit(Vec3 eye,Vec3 look,double reach) {
        var start=local(eye);
        return local.clip(start,start.add(look.yRot(-angle).scale(reach)))
                .map(start::distanceTo).orElse(Double.POSITIVE_INFINITY);
    }

    Matrix4f plane(Matrix4f view,Vec3 eye) {
        var at=center.subtract(eye);
        float side=local(eye).z>=0?1:-1;
        return new Matrix4f(view).translate((float)at.x,(float)at.y,(float)at.z).rotateY(angle)
                .translate((float)local.minX*side,(float)local.maxY,(float)local.maxZ*side)
                .scale(side*unit,-unit,side*unit);
    }

    static Matrix4f plane(Matrix4f view, AABB bounds, Vec3 eye, float unit) {
        return new ClientHubDisplay(bounds,unit,Pose.DEFAULT).plane(view,eye);
    }
}
