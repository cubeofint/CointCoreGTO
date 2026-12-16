package Crazer.cubeofinterest.cointcoregto;

import java.util.concurrent.TimeUnit;

/** The last receipt reserves one launch. The hub releases it when the site is ready. */
public record HubReactorLaunch(long zeroNanos, String player, int side, boolean waiting) {
    public static final int COUNTDOWN = 180_000;
    public static final int DURATION = 24_000;
    // Give the other nodes a full poll (three seconds) before the shared show begins.
    static final int SYNC_LEAD = 4_000;

    public HubReactorLaunch(long zeroNanos, String player, int side) {
        this(zeroNanos, player, side, false);
    }

    static HubReactorLaunch fromReceipt(long startsMs, long databaseMs, long nowNanos, String player, int side) {
        // Zero in storage is an interlock, never a Unix epoch or an advancing countdown.
        return startsMs == 0 ? new HubReactorLaunch(0, new HubReactorPlan.Author(player, null, "").name(), side, true)
                : at(startsMs, databaseMs, nowNanos, player, side);
    }

    static HubReactorLaunch at(long startsMs, long databaseMs, long nowNanos, String player, int side) {
        long offset = Math.max(-COUNTDOWN, Math.min(DURATION, databaseMs - startsMs));
        return new HubReactorLaunch(nowNanos - TimeUnit.MILLISECONDS.toNanos(offset),
                new HubReactorPlan.Author(player, null, "").name(), side);
    }

    int position(long nowNanos) {
        if (waiting) return -COUNTDOWN;
        long elapsed = TimeUnit.NANOSECONDS.toMillis(nowNanos - zeroNanos);
        return (int)Math.max(-COUNTDOWN, Math.min(DURATION, elapsed));
    }

    int position() { return position(System.nanoTime()); }

    public static String timer(int position) {
        int seconds = (Math.max(0, -position) + 999) / 1000;
        return "0" + seconds / 60 + ":" + seconds % 60 / 10 + seconds % 10;
    }

    public static String status(int position) {
        if (position < 0) return "Запуск через " + timer(position);
        return position < DURATION ? "Идёт запуск" : "Ядро запущено";
    }

    public static String credit(String player, int side) {
        if (side == 2) return "Последний кристалл · " + player + " · Хаб";
        if (player.isBlank()) return "Общий проект Normal и Expert";
        return "Последняя поставка · " + player + (side == 0 ? " · Normal" : " · Expert");
    }
}
