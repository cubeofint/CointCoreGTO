package Crazer.cubeofinterest.cointcoregto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Time and counters for one staff login, written as cumulative snapshots per Moscow day. */
final class StaffActivity {
    static final ZoneId MSK = ZoneId.of("Europe/Moscow");
    static final long IDLE_MS = 15 * 60_000L;
    enum Action { LOCAL, GLOBAL, TRADE, TP }

    static boolean reader(Set<String> groups) {
        return groups.contains("curator") || groups.contains("admin") || groups.contains("headmoderator");
    }

    static boolean staff(Set<String> groups) {
        return reader(groups) || groups.contains("moderator") || groups.contains("helper") || groups.contains("trainee");
    }

    static LocalDate day(long ms) {
        return Instant.ofEpochMilli(ms).atZone(MSK).toLocalDate();
    }

    record Key(UUID session, LocalDate day) {}
    record Row(Key key, UUID player, String name, String node, long login, long seen, long active, long afk,
               int local, int global, int trade, int tp) {}

    private final UUID session = UUID.randomUUID();
    private final UUID player;
    private final String name, node;
    private final Consumer<Row> finished;
    private final long login;
    private long cursor, lastInput, midnight, active, afk;
    private LocalDate date;
    private int local, global, trade, tp;

    StaffActivity(UUID player, String name, String node, long now, Consumer<Row> finished) {
        this.player = player;
        this.name = name;
        this.node = node;
        this.finished = finished;
        login = cursor = lastInput = now;
        startDay(day(now));
    }

    private void startDay(LocalDate day) {
        date = day;
        midnight = day.plusDays(1).atStartOfDay(MSK).toInstant().toEpochMilli();
        active = afk = local = global = trade = tp = 0;
    }

    void advance(long now, boolean input) {
        while (now > cursor) {
            long end = Math.min(now, midnight);
            long busy = Math.max(0, Math.min(end, lastInput + IDLE_MS) - cursor);
            active += busy;
            afk += end - cursor - busy;
            cursor = end;
            if (cursor == midnight) {
                finished.accept(snapshot());
                startDay(date.plusDays(1));
            }
        }
        if (input) lastInput = cursor;
    }

    void count(long now, Action action) {
        advance(now, true);
        switch (action) {
            case LOCAL -> local++;
            case GLOBAL -> global++;
            case TRADE -> trade++;
            case TP -> tp++;
        }
    }

    Row snapshot() {
        return new Row(new Key(session, date), player, name, node, login, cursor, active, afk, local, global, trade, tp);
    }
}
