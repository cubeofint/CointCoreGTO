package Crazer.cubeofinterest.cointcoregto.client;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static java.lang.Math.*;

/** The same angular projection is used for aiming and for developing a saved plate. */
final class ClientHubScope {
    record Plate(int x,int y,int w,int h,Aim aim) {
        float degrees() { return 116f/aim.zoom(); }
        float pixels() { return w/degrees(); }
        float left() { return 2048+(aim.yaw()-degrees()/2)*4096/360; }
        float top() { return 1024-(aim.pitch()+h/pixels()/2)*4096/360; }
        int span() { return round(degrees()*4096/360); }
        int height() { return round(h/pixels()*4096/360); }
        float px(Bearing b) { return x+w*.5f+wrap(b.yaw()-aim.yaw())*pixels(); }
        float py(Bearing b) { return y+h*.5f-(b.pitch()-aim.pitch())*pixels(); }
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }

    static final int W=600,H=340;
    static final int ARCHIVE=10, EXIT=11, LESS=12, MORE=13, SCAN=14, CARGO=15, DIAL=20;
    static final int CIPHER=30, TAP=31, HOLD=32, CLEAR=33;
    boolean cipher;
    String pulse="";
    boolean decoded() { return pulse.equals("...-"); }
    boolean key(int key) {
        if (!archive || shots.size()!=TARGETS.size()) return false;
        if (key==CIPHER) { cipher=!cipher; return true; }
        if (!cipher) return false;
        if (key==CLEAR) { pulse=""; return true; }
        if (pulse.length()>=4 || key!=TAP && key!=HOLD) return false;
        pulse+=key==TAP?".":"-";
        return true;
    }

    final float[] phases=new float[TARGETS.size()];
    final Bearing[] flights=new Bearing[2];
    List<Shot> shots=List.of();
    Aim lens=HOME;
    Target selected=Target.NORMAL;
    int stage,elapsed,freight=-1;
    long tick;
    boolean archive,fromWall,following,exposing,local,connected;

    ClientHubScope() {
        java.util.Arrays.fill(phases,-1);
    }

    Shot find(Target t) {
        for (var s:shots) if (s.target()==t) return s;
        return null;
    }

    Plate plate() {
        var s=find(selected);
        return archive ? new Plate(12,46,298,170,s==null?HOME:s.lens()) : new Plate(12,46,398,227,lens);
    }
    void update(long time,int installed) {
        stage=installed; tick=time;
        for (var t:TARGETS) phases[t.ordinal()]=t.phase(tick,stage);
    }
    float phase(Target t) { return phases[t.ordinal()]; }
    boolean visible(Target t) { return t==Target.NORMAL || t==Target.EXPERT || phase(t)>=0; }

    void select(Target t) {
        stop();
        selected=t;
        if (archive || !visible(t) && t.stage>stage) return;
        following=true;
        zoom(t.echo==null && t!=Target.BUOY?2:3);
        follow();
    }
    void stop() { following=false; exposing=false; freight=-1; elapsed=0; }
    void follow() {
        if (archive) return;
        if (freight>=0) {
            var b=flights[freight];
            if (b==null) { stop(); return; }
            point(b.yaw(),b.pitch(),lens.zoom());
        } else if (following) {
            var b=selected.bearing(max(0,phase(selected)));
            point(b.yaw(),b.pitch(),lens.zoom());
        }
    }
    void point(float yaw,float pitch,int zoom) {
        float edge=min(80,90-34f/zoom);
        lens=new Aim(wrap(yaw),max(-edge,min(edge,pitch)),zoom,lens.mode());
    }
    void pan(float dx,float dy) {
        stop();
        point(lens.yaw()+dx,lens.pitch()+dy,lens.zoom());
    }
    void zoom(int zoom) {
        exposing=false;
        point(lens.yaw(),lens.pitch(),max(1,min(5,zoom)));
    }
    void mode(Mode mode) {
        exposing=false;
        lens=new Aim(lens.yaw(),lens.pitch(),lens.zoom(),mode);
    }
    Target centered() {
        for (var t:TARGETS) if (t.ready(lens,phase(t))) return t;
        return null;
    }
    boolean begin() {
        var t=centered();
        if (archive || !connected || t==null || find(t)!=null) return false;
        selected=t;
        freight=-1;
        exposing=true;
        return true;
    }
    String hint() {
        if (!connected) return "Нет связи с архивом";
        if (freight>=0) return "Сопровождение «Зенита»";
        var t=centered();
        if (t==null) t=selected;
        if (find(t)!=null) return "Снимок в архиве";
        if (stage<t.stage) return "Нужен контур "+ClientHubHelios.TAPES.get(t.stage-1).tier();
        if (phase(t)<0) return "До контакта   "+countdown(t);
        if (!t.bearing(phase(t)).centered(lens)) return "Наведите на цель";
        if (lens.zoom()<2) return "Увеличьте до ×2";
        if (t.mode!=lens.mode()) return "Канал   /   "+t.mode.label;
        return exposing?"Идёт экспозиция":"Сканировать";
    }
    String countdown(Target t) {
        long seconds=(t.waitTicks(tick)+19)/20;
        return seconds/60+":"+(seconds%60<10?"0":"")+seconds%60;
    }
    static String name(Target t) {
        return switch (t) {
            case NORMAL -> "Normal";
            case EXPERT -> "Expert";
            case TWIN -> "Второй контур";
            case BUOY -> "Буй 17";
            case SEAM -> "Судно «Шов»";
        };
    }

    int hit(double x,double y) {
        if (y>=8 && y<35) {
            if (archive && shots.size()==TARGETS.size() && x>=220 && x<399) return CIPHER;
            if (x>=562 && x<588) return EXIT;
            if (x>=410 && x<554) return ARCHIVE;
        }
        if (archive) {
            if (cipher) {
                if (y>=230 && y<266 && x>=94 && x<505) return TAP+(int)((x-94)/137);
                return -1;
            }
            if (y>=291 && y<328 && x>=12 && x<587) return (int)((x-12)/115);
            return -1;
        }
        if (x>=422 && x<588 && y>=70 && y<220) return (int)((y-70)/30);
        if (x>=422 && x<588 && y>=245 && y<273) return CARGO+(x<505?0:1);
        if (y>=285 && y<316) {
            if (x>=12 && x<297) return DIAL+(int)((x-12)/95);
            if (x>=308 && x<337) return LESS;
            if (x>=381 && x<410) return MORE;
            if (x>=422 && x<588) return SCAN;
        }
        return -1;
    }
}
