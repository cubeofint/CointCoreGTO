package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitPower;
import Crazer.cubeofinterest.cointcoregto.HubReactorLaunch;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;

import static java.lang.Math.*;

/** The same plan drives the walkable deck and the orthographic view from either planet. */
final class ClientHubCircuits {
    static final String[] NAMES = {"Резервное питание", "Зал прибытия", "Доки Normal и Expert",
            "Южные переходы", "Боковые магистрали", "Северные переходы",
            "Северная галерея", "Жилое кольцо", "Обсерватория", "Центральный узел"};
    static final int TIMEOUT = 60_000;
    private static final int STEP = 3_000;

    static int sector(int x, int z) {
        int r2 = x*x + z*z;
        if (r2 < 38*38) return 9;
        if (r2 >= 212*212) return z > 207 ? 8 : 7;
        int ax = abs(x), az = abs(z);
        if (ax*5 <= az*2 || z >= 97 && z <= 150 && ax <= 42) return z > 0 ? 1 : 6;
        if (az*5 <= ax*2) return ax < 135 ? 2 : 4;
        return z > 0 ? 3 : 5;
    }

    // The pulse reaches the outer ring at the eight bridge heads, then runs along the rim.
    // Inside the ring this is just the radial distance. Cache for fixed lamps and sky vertices.
    static float waveDistance(double x,double z) {
        double radius=hypot(x,z);
        if (radius<212) return (float)radius;
        double arc=abs(IEEEremainder(atan2(z,x),PI/4));
        return (float)(radius+arc*radius);
    }

    // Lettering is made of the very same lamps as the ceiling. Keep the signs on the emergency bus.
    static boolean safetyLight(int x, int height, int z) {
        int ax=abs(x);
        return z==102 && ax>=13 && ax<=40 && height>=8 && height<=12
                || z==112 && ax>=13 && ax<=40 && height>=9 && height<=15
                || height==0 && ax>=5 && ax<=24 && abs(z-(136-min(14,ax-5)))<=2
                || z==29 && abs(ax-97)<=4 && height>=-6 && height<=-2
                || abs(ax-24)<=6 && abs(z-116)<=7 && height>=0 && height<=7;
    }

    private static float smooth(float n) {
        n = max(0, min(1, n));
        return n*n*(3-2*n);
    }

    record Frame(int circuits, int previous, int age, int launch) {
        static final Frame OFF = new Frame(-1,-1,0,-1);
        static final Frame RESERVE = new Frame(0,0,0,-1);
        Frame onStation() { return active() ? this : RESERVE; }
        boolean active() { return circuits >= 0; }
        boolean steady() { return !active() || launch >= HubReactorLaunch.DURATION; }

        float blackout() {
            if (launch < 0) return 0;
            return smooth((launch - 9_600) / 950f) * (1-smooth((launch-HubOrbitPower.FLASH)/480f));
        }

        float wave(float radius) {
            if (launch < HubOrbitPower.FLASH) return 0;
            return 1 - smooth(abs(launch - HubOrbitPower.FLASH - radius*16) / 430f);
        }

        float power(int sector, float radius) {
            if (steady()) return 1;
            if (launch >= HubOrbitPower.FLASH)
                return smooth((launch - HubOrbitPower.FLASH - radius*16 + 150) / 620f);
            int threshold = HubStationSystems.lightsAt(sector,radius);
            float from = previous >= threshold ? 1 : 0;
            float to = circuits >= threshold ? 1 : 0;
            float fade = smooth((age - radius*4) / 850f);
            return (from + (to-from)*fade) * (1 - blackout());
        }
    }

    private HubOrbitPower live = HubOrbitPower.OFFLINE;
    private long changed, ignition;
    private int previous = -1;
    private long previewAt;
    private int preview = -1;

    void receive(HubOrbitPower next, long now) {
        if (live.circuits() != next.circuits()) {
            previous = live.circuits() < 0 ? next.circuits() : live.circuits();
            changed = now;
        }
        if (next.ignitionMs() >= 0 && (live.ignitionMs() < 0 || abs(now-ignition-next.ignitionMs()) > 180))
            ignition = now - next.ignitionMs();
        live = next;
    }

    void preview(int mode, long now) {
        preview = mode;
        previewAt = now;
    }

    long railFrom() {
        if (preview == 10) return previewAt + STEP*HubStationSystems.RAIL;
        return previewAt + (HubStationSystems.rail(preview) ? 0 : TIMEOUT);
    }

    boolean previewing(long now) { return preview >= 0 && now-previewAt < TIMEOUT; }

    Frame at(long now) {
        if (previewing(now)) {
            int age = (int)(now-previewAt);
            if (preview <= 9) return new Frame(preview,preview,age,preview==9?HubReactorLaunch.DURATION:-1);
            if (preview == 10 && age < STEP*9) {
                int n = age/STEP;
                return new Frame(n,max(0,n-1),age%STEP,-1);
            }
            int launch = age - (preview == 10 ? STEP*9 : 0);
            return new Frame(launch >= HubReactorLaunch.DURATION ? 9 : 8,8,age,launch);
        }
        return liveAt(now);
    }

    Frame liveAt(long now) {
        if (live.circuits()<0) return Frame.OFF;
        int launch = live.ignitionMs() < 0 ? -1 : (int)min(HubReactorLaunch.DURATION,now-ignition);
        return new Frame(live.circuits(),previous,(int)min(TIMEOUT,now-changed),launch);
    }
}
