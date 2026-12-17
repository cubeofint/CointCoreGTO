package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/** Positions are relative to the installed map. Integer tenths keep repeated edits reversible. */
public enum HubStationBoard {
    NORMAL("Normal", -19, 119.5 + 70/27d, 121.5),
    ARRIVALS("Зал прибытия", .5, 118.125, 122.75),
    EXPERT("Expert", 20, 119.5 + 70/27d, 121.5),
    MEMORIAL("Стена инженеров", .5-HubHorizon.WALL_X, 117.25-119/48d, HubHorizon.WALL_Z+.5),
    HELIOS("Чёрный ящик", .5+HubHorizon.WALL_X, 117.25-119/48d, HubHorizon.WALL_Z+.5),
    OBSERVATORY("Обсерватория", HubObservatory.X, 114, HubObservatory.DESK),
    // Both signs travel with the actual reactor site. Its local origin is supplied by the renderer.
    REACTOR("Реактор", 0,0,0);

    public final String title;
    public final Vec3 center;
    HubStationBoard(String title,double x,double y,double z) {
        this.title=title;
        this.center=new Vec3(x,y,z);
    }

    public record Pose(int x,int y,int z,int scale,int yaw) {
        public static final Pose DEFAULT=new Pose(0,0,0,100,0);
        public Pose {
            if (x< -5000 || x>5000 || z< -5000 || z>5000 || y< -640 || y>640
                    || scale<25 || scale>300 || yaw< -180 || yaw>=180)
                throw new IllegalArgumentException("Invalid board transform");
        }
        public Vec3 move(Vec3 at) { return at.add(x/10d,y/10d,z/10d); }
        public float factor() { return scale/100f; }
        public double angle() { return toRadians(yaw); }
    }

    public boolean accepts(Pose pose) {
        if (this==REACTOR) return max(max(abs(pose.x),abs(pose.z)),abs(pose.y))<=240;
        var point=pose.move(center);
        return max(abs(point.x-.5),abs(point.z-.5))<=300;
    }

    public static boolean atDesk(Pose offset,double x,double y,double z) {
        return HubObservatory.atDesk(x-offset.x/10d,y-offset.y/10d,z-offset.z/10d);
    }
}
