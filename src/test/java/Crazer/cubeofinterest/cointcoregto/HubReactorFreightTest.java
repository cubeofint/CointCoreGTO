package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightStore.Arrival;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorFreightTest {
    @Test void assemblyFollowsTheCorrectLaneAfterTheCraneIsFree() {
        var center=new BlockPos(-233,72,90);
        for (int turns=0;turns<4;turns++) for (int side=0;side<2;side++) {
            var anchor=new HubReactorFreight.Anchor(center,turns);
            var pad=anchor.pad(side);
            var port=new Port(pad,turns,"Реактор",new Flight(8,43_225,"Игрок","minecraft:iron_ingot",91,0,Mode.LIVE));
            int x=side==0?-12:12;
            var block=HubReactorFreight.Anchor.offset(pad,turns,x,-23).above(9);
            var job=HubReactorFreight.Dispatch.launch(port,side,43_225,block);
            var parked=new Port(pad,turns,"Реактор",null);
            assertEquals(new Job(225,x,9,-23),job.at(port,43_225));
            assertEquals(new Job(4250,x,9,-23),job.at(parked,47_250));
            assertNotNull(job.at(parked,54_999));
            assertNull(job.at(parked,55_000));
            assertNull(job.at(null,46_000));
            assertNull(job.at(new Port(pad.north(),turns,"Реактор",null),46_000));
            assertNull(job.at(new Port(pad,turns,"Врата",null),46_000));
            assertTrue(HubReactorFreight.Dispatch.launch(port,side,43_225,null).destination().stand());
        }
    }

    @Test void assemblyTailUsesTheOriginalTwoPortPrefixAndValidatesBothLanes() {
        var port=new Port(BlockPos.ZERO,0,"Реактор",null);
        var frame=new Frame(port,port,new Job(0,-28,63,-78),new Job(11999,-6,0,-15),3999);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            frame.encode(b);
            assertEquals(port,Port.read(b));
            assertEquals(port,Port.read(b));
            b.readerIndex(0);
            assertEquals(frame,Frame.decode(b));
            assertFalse(b.isReadable());
            for (var bad:List.of(new Job(0,7,5,-18),new Job(0,-2,64,-18),new Job(0,0,1,0),
                    new Job(12000,0,0,0),new Job(-1,0,0,0),new Job(0,-29,2,-45))) {
                b.clear();
                new Frame(port,port,bad,null,-1).encode(b);
                assertThrows(DecoderException.class,()->Frame.decode(b));
            }
            b.clear();
            new Frame(null,port,null,new Job(0,-7,3,-15),-1).encode(b);
            assertThrows(DecoderException.class,()->Frame.decode(b));
            b.clear();
            new Frame(port,null,null,new Job(0,0,0,0),-1).encode(b);
            assertThrows(DecoderException.class,()->Frame.decode(b));
        } finally { b.release(); }
    }

    @Test void completionIsNotReplayedOnRestartOrWhenTheStageChanges() {
        var c=new HubReactorFreight.Ceremony();
        c.observe(UUID.randomUUID(),true,0);
        assertEquals(-1,c.elapsed(200));
        var stage=UUID.randomUUID();
        c.observe(stage,false,250);
        c.observe(stage,true,500);
        c.observe(stage,true,850);
        assertEquals(350,c.elapsed(850));
        assertEquals(-1,c.elapsed(4500));
        c.preview(6000);
        assertEquals(-1,c.elapsed(56_999));
        assertEquals(0,c.elapsed(57_000));
        c.observe(UUID.randomUUID(),false,58_000);
        assertEquals(-1,c.elapsed(58_000));
    }

    private static Arrival iron(long id,int side,int n) {
        return new Arrival(id,REACTOR,side,"Crazer","minecraft:iron_ingot",n);
    }

    @Test void bootstrapAndRetriesDoNotReplayOldReceipts() {
        var q=new HubReactorFreightQueue();
        assertEquals(-1,q.cursor());
        q.accept(List.of(iron(55,0,60)),0);
        assertNull(q.flight(0,0));
        q.accept(List.of(iron(55,0,60),iron(57,0,8),iron(57,0,8)),250);
        assertEquals(57,q.cursor());
        assertEquals(8,q.flight(0,300).amount());
        assertEquals(50,q.flight(0,300).elapsed());
        q.advance(DURATION+250);
        assertNull(q.flight(0,DURATION+250));
        q.accept(List.of(iron(55,0,60),iron(57,0,8)),DURATION+350);
        assertNull(q.flight(0,DURATION+350));
    }

    @Test void independentLanesBatchOnlyLikeCargoAndNeverRewriteTheCurrentFlight() {
        var q=new HubReactorFreightQueue();
        q.accept(List.of(),0);
        var water=new Arrival(3,REACTOR,1,"Expert","fluid@minecraft:water",50000);
        q.accept(List.of(iron(1,0,100),iron(2,0,150),water),100);
        assertEquals(250,q.flight(0,101).amount());
        assertEquals(50000,q.flight(1,101).amount());
        q.accept(List.of(iron(4,0,3),iron(5,0,2),
                new Arrival(6,REACTOR,0,"Helper","minecraft:iron_ingot",500),
                new Arrival(7,REACTOR,0,"Crazer","minecraft:copper_ingot",2000),
                new Arrival(8,GATE,0,"Crazer","minecraft:iron_ingot",15)),5000);
        assertEquals(250,q.flight(0,5010).amount());
        assertFalse(q.preview(REACTOR,5010));
        q.advance(100+DURATION);
        assertNull(q.flight(1,100+DURATION));
        assertEquals(5,q.flight(0,100+DURATION).amount());
        assertEquals(2,q.flight(0,100+DURATION).more());
        assertEquals(REACTOR,q.project(0,GATE));
        q.advance(100+2L*DURATION);
        assertEquals(GATE,q.project(0,STATION));
        assertEquals(15,q.flight(0,100+2L*DURATION).amount());
    }

    @Test void previewNeverMovesTheReceiptCursorOrDropsTheNextDelivery() {
        var q=new HubReactorFreightQueue();
        q.accept(List.of(),0);
        assertTrue(q.preview(REACTOR,0));
        assertTrue(q.flight(1,50).preview());
        assertEquals(0,q.cursor());
        q.accept(List.of(iron(11,1,71)),250);
        assertTrue(q.flight(1,500).preview());
        q.advance(DURATION);
        assertFalse(q.flight(1,DURATION).preview());
        assertEquals(11,q.flight(1,DURATION).id());
        assertEquals(71,q.flight(1,DURATION).amount());
        assertNull(q.flight(0,DURATION));
    }

    @Test void restartShowsOnlyConfirmedSidesAndNeverChangesCredit() {
        var q=new HubReactorFreightQueue();
        q.accept(List.of(),0);
        q.replay(List.of(),0);
        assertNull(q.flight(0,0));
        assertNull(q.flight(1,0));
        q.replay(List.of(iron(3,0,0),iron(4,1,71)),100);
        assertNull(q.flight(0,100));
        assertEquals(Mode.REPLAY,q.flight(1,30_099).mode());
        assertEquals(71,q.flight(1,45_099).amount());
        assertFalse(q.lane(1,true,200).active());
        assertEquals(HubReactorDispatch.Phase.CREDIT,q.lane(1,true,200).phase(4,0));
        assertEquals(0,q.cursor());
        q.accept(List.of(iron(5,1,38),iron(6,0,9)),500);
        assertEquals(Mode.LIVE,q.flight(0,500).mode());
        assertEquals(HubReactorDispatch.Phase.QUEUE,q.lane(1,true,500).phase(5,0));
        q.replay(List.of(iron(1,0,12)),600);
        assertEquals(6,q.flight(0,600).id());
        q.advance(45_100);
        assertEquals(Mode.LIVE,q.flight(1,45_100).mode());
        assertEquals(5,q.flight(1,45_100).id());
        assertEquals(38,q.flight(1,45_100).amount());
    }

    @Test void restartAllowsTimeToReachTheHubAndNeverPlaysOutsideTheWindow() {
        long start=java.time.Instant.parse("2026-12-16T21:00:00Z").toEpochMilli();
        for (int i=0;i<4;i++,start+=21_600_000L) {
            assertFalse(HubReactorShift.at(start+14_999).freightWindow());
            assertTrue(HubReactorShift.at(start+15_000).freightWindow());
            assertTrue(HubReactorShift.at(start+59_999).freightWindow());
            assertFalse(HubReactorShift.at(start+60_000).freightWindow());
            assertEquals(start-21_600_000L,HubReactorShift.at(start+15_000).previousStart());
        }
    }

    @Test void padsAndRailsRotateAroundTheProject() {
        var base=new BlockPos(10,65,21);
        var expected=new int[][]{{0,30},{-30,0},{0,-30},{30,0}};
        for (int turns=0;turns<4;turns++) {
            var a=HubReactorFreight.Anchor.front(base,turns,15);
            assertEquals(base.offset(expected[turns][0],0,expected[turns][1]),a.center());
            assertEquals(16,a.pad(0).distManhattan(a.pad(1)));
            assertEquals(8,a.center().distManhattan(a.pad(1)));
            assertEquals(23,base.distManhattan(HubReactorFreight.Anchor.offset(a.pad(0),turns,0,-15)));
        }
    }

    @Test void networkRoundTripIncludesRealFluidVolumesAndSupportsRemovingEitherPad() {
        var flight=new Flight(80,44_999,"Crazer","fluid@minecraft:water",3_000_000_000L,10,Mode.REPLAY);
        var pad=new Port(new BlockPos(-2025,-58,1500),3,"Орбитальные врата",flight);
        var empty=new Port(new BlockPos(0,64,-100),1,"Реактор",null);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var frame:List.of(new Frame(null,null),new Frame(pad,empty),new Frame(null,pad))) {
                frame.encode(b);
                assertEquals(frame,Frame.decode(b));
                assertEquals(0,b.readableBytes());
            }
            new Flight(80,DURATION,"","minecraft:iron_ingot",4,0,Mode.LIVE).write(b);
            assertThrows(DecoderException.class,()->Flight.read(b));
        } finally {
            b.release();
        }
    }
}
