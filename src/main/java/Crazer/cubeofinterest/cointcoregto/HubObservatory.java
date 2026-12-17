package Crazer.cubeofinterest.cointcoregto;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubEchoClock.*;
import static java.lang.Math.*;

/** Bearings are measured east of north, in degrees. The client never chooses what it discovered. */
public final class HubObservatory {
    private HubObservatory() {}
    public static final double X=.5, DECK=112, DESK=235.5, PIVOT=119, Z=242.5;
    public static final int EXPOSURE=32, KEEP_ALIVE=10;
    public enum Mode {
        SPECTRUM("Спектр"), HEAT("Тепло"), RADIO("Радио");
        public final String label;
        Mode(String label) { this.label=label; }
    }
    public record Aim(float yaw,float pitch,int zoom,Mode mode) {
        public Aim {
            if (!(yaw>=-180 && yaw<=180 && pitch>=-80 && pitch<=80) || zoom<1 || zoom>5 || mode==null)
                throw new IllegalArgumentException("Invalid telescope aim");
        }
    }
    public static final Aim HOME=new Aim(0,23,1,Mode.SPECTRUM);
    public static float wrap(float yaw) { return yaw-360*(float)floor((yaw+180)/360); }
    public record Bearing(float yaw,float pitch) {
        public boolean centered(Aim lens) {
            return hypot(wrap(yaw-lens.yaw)*cos(toRadians(pitch)),pitch-lens.pitch)<=5;
        }
    }

    public enum Target {
        NORMAL(1,Mode.RADIO,-39.4f,17.4f,null),
        EXPERT(2,Mode.HEAT,38.3f,22.2f,null),
        TWIN(3,Mode.SPECTRUM,-3.72f,29.22f,Event.STATION),
        BUOY(5,Mode.RADIO,113.2f,11.8f,null),
        SEAM(6,Mode.HEAT,-27.5f,27.5f,Event.SHIP);

        public final int stage;
        public final Mode mode;
        public final Bearing origin;
        public final Event echo;
        Target(int stage,Mode mode,float yaw,float pitch,Event event) {
            this.stage=stage; this.mode=mode; origin=new Bearing(yaw,pitch); echo=event;
        }
        public Bearing bearing(float fraction) {
            if (echo==null) return origin;
            return this==TWIN ? degrees(-.065+.09*fraction,.51) : degrees(-.48+.96*fraction,.48+.12*fraction);
        }
        private static Bearing degrees(double yaw,double pitch) {
            return new Bearing((float)toDegrees(yaw),(float)toDegrees(pitch));
        }
        public long waitTicks(long tick) { return echo==null?0:max(0,next(tick,echo).start()-tick); }
        public float phase(long tick,int stage) {
            if (stage<this.stage) return -1;
            if (echo==null) return 0;
            var w=at(tick,stage,false);
            return w!=null && w.event()==echo ? (float)(tick-w.start())/echo.duration : -1;
        }
        public boolean ready(Aim aim,float phase) {
            return phase>=0 && phase<1 && aim.zoom>=2 && mode==aim.mode && bearing(phase).centered(aim);
        }
    }

    public static final List<Target> TARGETS=List.of(Target.values());
    public record Shot(Target target,String observer,long time,float phase,Aim lens) {
        public Shot {
            if (observer.isBlank() || observer.length()>32 || time<=0 || !target.ready(lens,phase))
                throw new IllegalArgumentException("Invalid capture");
        }
    }
    public static boolean atDesk(double x,double y,double z) {
        return y>=DECK-.5 && y<=DECK+5 && (x-X)*(x-X)+(z-DESK)*(z-DESK)<=81;
    }

    /** Loss of tracking, a late packet or a short contact cancels the exposure. */
    public static final class Exposure {
        private Target tracking;
        private long start,last;
        public void stop() { tracking=null; }
        public int elapsed(long tick) { return tracking==null ? 0 : (int)(tick-start); }
        public Target sample(long tick,Target target) {
            if (target==null || tracking!=target || tick<last || tick-last>KEEP_ALIVE) {
                tracking=target;
                start=tick;
            }
            last=tick;
            if (tracking==null || tick-start<EXPOSURE) return null;
            tracking=null;
            return target;
        }
    }
}
