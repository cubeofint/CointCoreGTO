package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Bonus.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Phase.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorGridNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorGridTest {
    private final UUID run = UUID.randomUUID(), player = UUID.randomUUID();

    @Test void deadlinesAreExclusiveAndRestartUsesTheOriginalEpoch() {
        for (var t : new Timing[]{DEMO, FULL}) {
            assertEquals(new Cycle(0,VOTE,1),t.at(t.poll()-1));
            assertEquals(new Cycle(0,ACTIVE,t.boost()),t.at(t.poll()));
            assertEquals(new Cycle(0,ACTIVE,1),t.at(t.poll()+t.boost()-1));
            assertEquals(new Cycle(0,CHARGE,t.recharge()),t.at(t.poll()+t.boost()));
            assertEquals(new Cycle(0,CHARGE,1),t.at(t.period()-1));
            assertEquals(new Cycle(1,VOTE,t.poll()),t.at(t.period()));
            assertEquals(new Cycle(350,ACTIVE,t.boost()-1),t.at(350L*t.period()+t.poll()+1));
        }
        assertThrows(IllegalArgumentException.class,()->new Timing(100,50,50));
        assertEquals("06:00:00",timer(FULL.poll()));
        assertEquals("12:00:00",timer(FULL.boost()));
        assertEquals("30:00:00",timer(FULL.recharge()));
        assertEquals("00:00:01",timer(1));
    }

    @Test void bonusCannotStartFromAnOldPollOrOutliveItsDeadline() {
        var votes = Map.of(player,MINING);
        var poll = Snapshot.create(run,DEMO,59999,0L,votes);
        assertNull(poll.active(0L));
        assertNull(poll.active(2_000_000L));
        var active = Snapshot.create(run,DEMO,149999,0L,votes);
        assertEquals(MINING,active.active(0L));
        assertNull(active.active(1_000_000L));
        assertNull(Snapshot.create(run,DEMO,150000,0L,votes).active(0L));
    }

    @Test void noBallotsSaveTheChargeUntilTheNextCycle() {
        for (long age : new long[]{60_000, 110_000, 160_000, 179_999}) {
            var s = Snapshot.create(run,DEMO,age,100L,Map.of());
            assertEquals(SKIPPED,s.phase());
            assertNull(s.active(100L));
            var p = s.panel(player,100L);
            assertEquals(180_000-age,p.remaining());
            assertEquals(10000,p.charge(DEMO,p.remaining()));
        }
        var votes = Map.of(player,ECONOMY);
        assertEquals(5000,Snapshot.create(run,DEMO,105000,0,votes).panel(player,0).charge(DEMO,45000));
        assertEquals(5000,Snapshot.create(run,DEMO,165000,0,votes).panel(player,0).charge(DEMO,15000));
    }

    @Test void aVoteBelongsToOneAccountAndOnlyItsOwnerSeesTheChoice() {
        var votes = new HashMap<UUID,Bonus>();
        votes.put(player,ECONOMY);
        var first = Snapshot.create(run,FULL,0,0,votes);
        votes.put(player,SPEED);
        votes.put(UUID.randomUUID(),MINING);
        var next = Snapshot.create(run,FULL,1000,0,votes);
        assertEquals(ECONOMY,first.panel(player,0).mine());
        assertEquals(SPEED,next.panel(player,0).mine());
        assertEquals(new Counts(1,0,1),next.counts());
        assertNull(next.panel(UUID.randomUUID(),0).mine());
        assertThrows(IllegalArgumentException.class,()->new Panel(1,VOTE,5,next.counts(),ECONOMY));
    }

    @Test void tiesRotateButNeverOverrideAMajority() {
        var tie = new Counts(4,4,4);
        assertEquals(SPEED,tie.winner(0));
        assertEquals(ECONOMY,tie.winner(1));
        assertEquals(MINING,tie.winner(2));
        assertEquals(SPEED,tie.winner(3));
        assertEquals(MINING,new Counts(3,4,5).winner(1));
        assertNull(new Counts(0,0,0).winner(0));
    }

    @Test void energyRoundingNeverGivesFreePowerAndDoesNotTouchGeneration() {
        assertEquals(85,reducedCost(100));
        assertEquals(1,reducedCost(1));
        assertEquals(7,reducedCost(8));
        assertEquals(0,reducedCost(0));
        assertEquals(-100,reducedCost(-100));
        assertEquals(Long.MIN_VALUE,reducedCost(Long.MIN_VALUE));
        assertEquals(Long.MAX_VALUE-Long.MAX_VALUE/20*3-Long.MAX_VALUE%20*3/20,reducedCost(Long.MAX_VALUE));
    }

    @Test void speedDoesNotRoundDownToFreeWorkOrExceedTenPercent() {
        assertEquals(1,acceleratedDuration(1));
        assertEquals(10,acceleratedDuration(10));
        assertEquals(100,acceleratedDuration(110));
        assertEquals(182,acceleratedDuration(200));
        for (int d : new int[]{5,10,11,12,100,999,20_000,Integer.MAX_VALUE}) {
            long scaled = acceleratedDuration(d) * 11L;
            assertTrue(scaled >= d * 10L && scaled < d * 10L + 11);
        }
    }

    @Test void voteAndPanelRoundTripWithoutSendingAVoterList() {
        var b = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var vote = new Vote(run,1024,ECONOMY);
            vote.encode(b);
            assertEquals(vote,Vote.decode(b));
            for (Kind kind : Kind.values()) {
                var panel = new Panel(1024,ACTIVE,1234567,new Counts(17,250,0),ECONOMY);
                var update = new Update(run,kind,kind==Kind.OPEN?null:panel);
                update.encode(b);
                assertEquals(update,Update.decode(b));
            }
            new Mining(15000).encode(b);
            assertEquals(new Mining(15000),Mining.decode(b));
            assertEquals(0,b.readableBytes());
            assertThrows(DecoderException.class,()->new Mining(15001));
            assertThrows(DecoderException.class,()->new Vote(run,-1,SPEED));
        } finally {
            b.release();
        }
    }
}
