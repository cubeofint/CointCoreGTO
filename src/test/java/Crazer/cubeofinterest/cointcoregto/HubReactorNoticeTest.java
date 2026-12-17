package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorNotice.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorNotice.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorNoticeTest {
    private final UUID run = UUID.randomUUID();
    private final long center = new BlockPos(-120, 63, 180).asLong();
    private final long start = Instant.parse("2026-12-31T21:00:00Z").toEpochMilli();

    @Test void onlyAnnounceFundedShiftsInTheLastTwoMinutesAndExpireAtOpening() {
        for (int i = 0; i < 4; i++) {
            long open = start + i * 21_600_000L;
            var early = HubReactorShift.at(open - INVITE_MS - 1);
            assertNull(work(run, center, early, false, true, false, false));
            var soon = HubReactorShift.at(open - INVITE_MS);
            assertNull(work(run, center, soon, false, false, false, false));
            assertNull(work(run, center, soon, true, true, false, false));
            var invite = work(run, center, soon, false, true, false, false);
            assertEquals(INVITE, invite.phase());
            assertEquals(open, invite.shift());
            var last = work(run, center, HubReactorShift.at(open - 1000), false, true, false, false);
            assertTrue(last.live(run, open - 1));
            assertFalse(last.live(run, open));
            assertFalse(last.live(UUID.randomUUID(), open - 1));
        }
    }

    @Test void liveFlightsOnlyAndNoCountdownGuessedFromSupplyTotals() {
        var clock = HubReactorShift.at(start + 299_500);
        assertNull(work(run, center, clock, false, true, false, true));
        var active = work(run, center, clock, false, true, true, false);
        assertEquals(BUILDING, active.phase());
        assertEquals(start + 300_000, active.expires());
        assertEquals(FINAL, work(run, center, clock, false, true, true, true).phase());
        var closed = HubReactorShift.at(start + 301_000);
        assertNull(work(run, center, closed, false, true, true, true));
        assertEquals(FINAL, work(run, center, closed, true, true, true, true).phase());
        assertEquals(ASSEMBLED, ceremony(run, center, 0, -1, start).phase());
        assertEquals(IGNITION, ceremony(run, center, 0, 0, start).phase());
        assertEquals(IGNITION, ceremony(run, center, start, 23_999, start).phase());
        var done = ceremony(run, center, start, 24_000, start);
        assertEquals(ONLINE, done.phase());
        assertTrue(done.live(run, start + RESULT_MS - 1));
        assertFalse(done.live(run, start + RESULT_MS));
    }

    @Test void noReplayOnReconnectAndLateJoinersOnlyGetTheCurrentPhase() {
        var audience = new Audience();
        UUID user = UUID.randomUUID(), late = UUID.randomUUID();
        var invite = work(run, center, HubReactorShift.at(start-120000), false, true, false, false);
        assertTrue(audience.first(user, invite));
        assertFalse(audience.first(user, work(run, center, HubReactorShift.at(start-5000), false, true, false, false)));
        var launch = ceremony(run, center, start, 0, start);
        assertTrue(audience.first(user, launch));
        assertFalse(audience.first(user, invite));
        assertTrue(audience.first(late, launch));
        var done = ceremony(run, center, start, 24000, start+24000);
        assertTrue(audience.first(user, done));
        assertTrue(audience.first(late, done));
        assertFalse(audience.first(user, done));
        assertTrue(audience.first(user, work(run, center, HubReactorShift.at(start+21600000), false, true, true, false)));
        assertTrue(audience.first(user, ceremony(UUID.randomUUID(), center, start, 0, start)));
    }

    @Test void phasedCompletionAndDelayedSignalAreOncePerAudienceAndNeverReplayedLate() {
        var audience = new Audience();
        var user = UUID.randomUUID();
        var late = UUID.randomUUID();
        var done = ceremony(run,center,0,24_000,start);
        var plan = new HubReactorPlan(HubReactorPlan.Site.gui(run, false, false), "normal", "expert",
                HubReactorRules.defaults(false).aurora(false), null);
        for (boolean lobby : new boolean[]{true,false})
            assertTrue(HubReactorAnnouncements.message(done,lobby,plan).getString().contains("АВРОРА"));
        assertTrue(audience.first(user,done));
        assertFalse(audience.signal(user,done,start+3000));
        assertFalse(audience.signal(user,done,start+8999));
        assertFalse(audience.first(user,done));
        assertTrue(audience.signal(user,done,start+9000));
        assertFalse(audience.signal(user,done,start+9500));
        assertTrue(audience.first(late,done));
        assertFalse(audience.signal(late,done,start+16_000));
        assertFalse(audience.signal(late,done,start+22_000));
        var fresh=ceremony(UUID.randomUUID(),center,0,24000,start+30_000);
        assertTrue(audience.first(user,fresh));
        assertFalse(audience.signal(user,fresh,start+30_000));
        assertTrue(audience.signal(user,fresh,start+36_000));
    }

    @Test void theChatLinkTravelsOnlyFromGameNodesAndReplayIsExplicitlyInTheMenu() {
        var plan = new HubReactorPlan(HubReactorPlan.Site.gui(run, true, false), "normal", "expert");
        var invite = work(run, center, HubReactorShift.at(start-120000), false, true, false, false);
        var game = HubReactorAnnouncements.message(invite, false, plan);
        var hub = HubReactorAnnouncements.message(invite, true, plan);
        assertTrue(hub.getString().contains("00:00 МСК"));
        assertTrue(hub.getString().contains("-120, 63, 180"));
        assertTrue(hub.getSiblings().stream().allMatch(s -> s.getStyle().getClickEvent()==null));
        assertTrue(game.getSiblings().stream().anyMatch(s ->
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/hub").equals(s.getStyle().getClickEvent())));
        for (String node : new String[]{"normal","expert"})
            for (int i=0;i<plan.rows.size();i++) plan.credit(node,i,plan.remaining(plan.side(node),i));
        var done = HubReactorAnnouncements.message(ceremony(run,center,0,24000,start), false, plan);
        assertTrue(done.getString().contains("Повтор в меню"));
        assertTrue(done.getSiblings().stream().anyMatch(s ->
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/project watch").equals(s.getStyle().getClickEvent())));
    }
}
