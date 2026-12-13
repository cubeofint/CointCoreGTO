package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.StaffActivity.*;
import static org.junit.jupiter.api.Assertions.*;

class StaffActivityTest {
    private static final long MINUTE = 60_000L;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 14);
    private static final long MIDNIGHT = DATE.atStartOfDay(MSK).toInstant().toEpochMilli();
    private final UUID uuid = UUID.randomUUID();
    private final List<Row> rows = new ArrayList<>();
    private StaffActivity session(String node, long at) {
        return new StaffActivity(uuid, "TestStaff", node, at, rows::add);
    }

    @Test void accessIsNarrowerThanMeasurement() {
        for (String rank : List.of("curator", "admin", "headmoderator")) {
            assertTrue(reader(Set.of("helper",rank)));
            assertTrue(staff(Set.of(rank)));
        }
        for (String rank : List.of("moderator", "trainee", "helper")) {
            assertTrue(staff(Set.of(rank)));
            assertFalse(reader(Set.of(rank)));
        }
        assertFalse(staff(Set.of("default","events","media","singularity")));
        assertFalse(reader(Set.of()));
    }

    @Test void inactivityStopsAtFirstInputAndDoesNotBackfillIdleTime() {
        var s = session("n", MIDNIGHT);
        s.advance(MIDNIGHT + 15*MINUTE, false);
        assertEquals(0, s.snapshot().afk());
        s.count(MIDNIGHT + 22*MINUTE, Action.LOCAL);
        s.advance(MIDNIGHT + 23*MINUTE, false);
        assertEquals(7*MINUTE, s.snapshot().afk());
        assertEquals(16*MINUTE, s.snapshot().active());
        s.advance(MIDNIGHT + 20*MINUTE, false);
        assertEquals(23*MINUTE, s.snapshot().active() + s.snapshot().afk());
    }

    @Test void moscowMidnightKeepsIdleDeadlineAndResetsCounters() {
        var s = session("n", MIDNIGHT - 20*MINUTE);
        s.count(MIDNIGHT - 19*MINUTE, Action.GLOBAL);
        s.count(MIDNIGHT + 2*MINUTE, Action.TP);
        assertEquals(1, rows.size());
        var yesterday = rows.get(0);
        assertEquals(DATE.minusDays(1),yesterday.key().day());
        assertEquals(16*MINUTE, yesterday.active());
        assertEquals(4*MINUTE, yesterday.afk());
        assertEquals(1,yesterday.global());
        assertEquals(0,yesterday.tp());
        assertEquals(2*MINUTE, s.snapshot().afk());
        assertEquals(1,s.snapshot().tp());
        assertEquals(0,s.snapshot().global());
        assertNotEquals(yesterday.key(), s.snapshot().key());
    }

    @Test void windowsCombineOnlyRequestedNodesAndOnePersonAcrossSessions() {
        for (int days : List.of(0,6,7,13,14)) {
            long start = MIDNIGHT - days*1440*MINUTE;
            var s = session(days == 0 ? "e" : "n", start);
            s.count(start, Action.TRADE);
            s.advance(start+MINUTE, false);
            rows.add(s.snapshot());
        }
        var hub = session("h", MIDNIGHT);
        hub.count(MIDNIGHT, Action.TRADE);
        rows.add(hub.snapshot());
        assertTrue(report("TestStaff 7").contains("Всего §f2м"));
        assertTrue(report("TestStaff 14").contains("Всего §f4м"));
        assertTrue(report("TestStaff 14 normal").contains("$ 3"));
        assertTrue(report("teststaff 7 expert").contains("$ 1"));
        assertEquals(1,report("").split("TestStaff",-1).length-1);
        assertTrue(report("TestStaff 7").contains("§bNormal"));
        assertTrue(report("TestStaff 7").contains("§dExpert"));
    }

    @Test void olderStaffStillAppearWithNoTimeInWindow() {
        var s = session("n", MIDNIGHT-10*1440*MINUTE);
        s.count(MIDNIGHT-10*1440*MINUTE, Action.TP);
        rows.add(s.snapshot());
        assertTrue(report("TestStaff").contains("ТП §f0"));
        assertTrue(report("TestStaff 14").contains("ТП §f1"));
        assertTrue(report("7 all 2").contains("Всего страниц 1"));
    }

    @Test void malformedArgumentsAreRejected() {
        for (String args : List.of("1","30","7 unknown","14 normal 0","Name 14 all 2","7 all -1","7 all 1 extra"))
            assertThrows(IllegalArgumentException.class, () -> StaffReport.Query.parse(args));
    }

    private String report(String args) {
        return String.join("\n", StaffReport.render(rows, StaffReport.Query.parse(args), DATE,"n","e"));
    }
}
