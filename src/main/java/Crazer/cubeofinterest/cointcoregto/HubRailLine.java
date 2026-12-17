package Crazer.cubeofinterest.cointcoregto;

import java.util.List;

import static java.lang.Math.*;

/** The eight cars run one sector apart. The world's game tick is the timetable on both sides. */
public final class HubRailLine {
    public static final int COUNT = 8, RADIUS = 198, DECK = 112, FLOOR = 121;
    public static final int DWELL = 120, MOVE = 240, PERIOD = DWELL + MOVE, CLOSE = DWELL - 18;
    public static final double STEP = 2 * PI / COUNT;
    public static final List<String> NAMES = List.of("Обсерватория", "Юго-восток", "Параллакс", "Северо-восток",
            "Северная галерея", "Северо-запад", "Западный мост", "Юго-запад");

    private HubRailLine() {}

    public static double x(double angle) { return .5 + RADIUS * sin(angle); }
    public static double z(double angle) { return .5 + RADIUS * cos(angle); }
    public static int X(int stop) { return (int) floor(x(stop * STEP)); }
    public static int Z(int stop) { return (int) floor(z(stop * STEP)); }

    public static int pad(double x, double y, double z) {
        if (y < DECK - .08 || y > DECK + 1.5) return -1;
        int stop = floorMod((int) round(atan2(x - .5, z - .5) / STEP), COUNT);
        return hypot(x - X(stop) - .5, z - Z(stop) - .5) <= 2.4 ? stop : -1;
    }

    public static int waitTicks(long tick) {
        int phase = floorMod(tick, PERIOD);
        return phase < CLOSE ? 0 : PERIOD - phase;
    }

    public static double opening(double phase) {
        double t=max(0,min(1,min(phase,DWELL-phase)/(DWELL-CLOSE)));
        return t*t*(3-2*t);
    }

    /** A parked car must not move away from under a visitor when power returns mid-sector. */
    public static boolean parked(boolean wasParked,boolean powered,long tick) {
        return !powered || wasParked && floorMod(tick,PERIOD)>=DWELL;
    }

    public static double progress(double phase) {
        double u = max(0, min(1, (phase - DWELL) / MOVE));
        return u * u * (3 - 2 * u);
    }

    public static Trip plan(int from, int to, long now) {
        if (from < 0 || from >= COUNT || to < 0 || to >= COUNT || from == to)
            throw new IllegalArgumentException("Invalid Horizon route");
        long board = now + waitTicks(now);
        long start = board - floorMod(board, PERIOD);
        return new Trip(from, to, board, start, start + (long) floorMod(to - from, COUNT) * PERIOD);
    }

    public record Trip(int from, int to, long board, long start, long arrival) {
        /** The car keeps its identity when picking up more passengers at the following stop. */
        public int car() { return floorMod(from - floorDiv(start, PERIOD), COUNT); }

        public Trip nextCar() { return plan(from, to, start + PERIOD); }

        public int stop(long now) {
            return (int) ((from + (max(start, min(arrival, now)) - start) / PERIOD) % COUNT);
        }

        public double angle(long now) {
            if (now >= arrival) return to * STEP;
            if (now < board) return from * STEP;
            return (stop(now) + progress(floorMod(now, PERIOD))) * STEP;
        }
    }

    // Three staggered rows leave the passenger's head clear of the glass, chairs and door frames.
    static final int PLACES = 9;
    static double along(int slot) { return switch (slot % 3) { case 1 -> -1.13; case 2 -> 1.13; default -> 0; }; }
    static double across(int slot) { return switch (slot / 3) { case 1 -> .83; case 2 -> -.83; default -> 0; }; }

    static double seatX(double angle, int slot) {
        return x(angle) + cos(angle) * along(slot) + sin(angle) * across(slot);
    }

    static double seatZ(double angle, int slot) {
        return z(angle) - sin(angle) * along(slot) + cos(angle) * across(slot);
    }
}
