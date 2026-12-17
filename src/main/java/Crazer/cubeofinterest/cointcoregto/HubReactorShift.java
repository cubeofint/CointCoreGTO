package Crazer.cubeofinterest.cointcoregto;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Independent of the restart scheduler. Only physical construction follows this clock. */
record HubReactorShift(long start, long now) {
    private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(MOSCOW);
    static final int WINDOW_SECONDS = 300;
    private static final long PERIOD_MS = 6 * 3_600_000L;

    static HubReactorShift at(long now) {
        int offset = MOSCOW.getRules().getOffset(Instant.ofEpochMilli(now)).getTotalSeconds();
        return new HubReactorShift(now - Math.floorMod(now + offset * 1000L, PERIOD_MS), now);
    }

    long remaining() { return Math.max(0, start + WINDOW_SECONDS * 1000L - now); }
    long nextStart() { return start + PERIOD_MS; }
    long previousStart() { return start - PERIOD_MS; }

    // Let players arrive from the restarting nodes before the capsules depart.
    boolean freightWindow() { return now-start>=15_000 && now-start<60_000; }
    static String time(long ms) { return TIME.format(Instant.ofEpochMilli(ms)) + " МСК"; }
    boolean open() { return remaining() > 0; }
    boolean allows(HubReactorPlan plan) { return plan != null && (plan.site.demo() || open()); }

    String status() {
        long boundary = start + (open() ? WINDOW_SECONDS * 1000L : PERIOD_MS);
        return (open() ? "Монтаж до " : "Монтаж с ") + time(boundary);
    }
}
