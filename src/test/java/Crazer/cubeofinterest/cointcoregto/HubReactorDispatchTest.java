package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatchNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightStore.Arrival;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorDispatchTest {
    @Test void onlyLiveApproachesAppearInTheSky() {
        var q = new HubReactorFreightQueue();
        q.accept(List.of(), 0);
        q.accept(List.of(arrival(4, 0), arrival(5, 0)), 100);
        q.accept(List.of(arrival(6, 1), arrival(7, 0)), 400);
        var panel = new Panel(true, q.lane(0, true, 600), q.lane(1, true, 600), List.of());
        assertEquals(new Flights(600, 300), Flights.from(panel, 100));
        assertEquals(new Flights(-1, Flights.FADE - 300), Flights.from(panel, Flights.FADE - 500));
        assertEquals(Flights.EMPTY, Flights.from(panel, GRIP));
        assertEquals(Flights.EMPTY, Flights.from(new Panel(false, IDLE, IDLE, List.of()), 0));
        var waiting = new Lane(true, 0, 0, 0, 7, false);
        var preview = new Lane(true, 0, 0, 0, 0, true);
        assertEquals(new Flights(-1, 150), Flights.from(new Panel(true, waiting, preview, List.of()), 150));
    }

    @Test void independentFlightClocksTolerateJitterAndExpireEvenIfTheFeedStops() {
        var flights = new Flights(900, -1);
        assertEquals(new Flights(1900, 50), new Flights(1880, 50).sync(flights, 1000));
        assertEquals(new Flights(2600, -1), new Flights(2600, -1).sync(flights, 1000));
        assertEquals(Flights.EMPTY, Flights.EMPTY.sync(flights, 1000));
        assertEquals(-1, flights.time(true, 900));
        assertEquals(LAND, flights.time(false, LAND - 900));
        assertEquals(-1, flights.time(false, Flights.FADE - 900));
        assertEquals(-1, flights.time(false, Long.MAX_VALUE));
    }

    @Test void publicTrafficWireCarriesOnlyTwoBoundedClocks() {
        var bytes = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var data = new Traffic(new Flights(-1, Flights.FADE - 1));
            data.encode(bytes);
            assertEquals(4, bytes.readableBytes());
            assertEquals(data, Traffic.decode(bytes));
            assertThrows(DecoderException.class, () -> Traffic.decode(bytes));
            bytes.clear();
            bytes.writeShort(Flights.FADE).writeShort(0);
            assertThrows(DecoderException.class, () -> Traffic.decode(bytes));
            bytes.clear();
            bytes.writeShort(0).writeShort(-2);
            assertThrows(DecoderException.class, () -> Traffic.decode(bytes));
            bytes.clear();
            data.encode(bytes);
            bytes.writeByte(0);
            assertThrows(DecoderException.class, () -> Traffic.decode(bytes));
        } finally { bytes.release(); }
    }

    private Arrival arrival(long seq,int side) {
        return new Arrival(seq,HubReactorChain.REACTOR,side,"Игрок"+seq,"minecraft:iron_ingot",17);
    }

    @Test void intervalsMatchTheActualCranesIncludingBatchedReceipts() {
        assertEquals(END,HubReactorFreightNetwork.DURATION);
        var q=new HubReactorFreightQueue();
        q.accept(List.of(arrival(7,0)),0);
        assertEquals(Phase.CREDIT,q.lane(0,true,0).phase(7,0));
        assertEquals(Phase.QUEUE,q.lane(0,true,0).phase(8,0));
        q.accept(List.of(arrival(8,0),arrival(9,1),arrival(10,0)),1000);
        q.accept(List.of(arrival(11,1),arrival(12,0)),1200);
        var a=q.lane(0,true,2000);
        assertEquals(1,q.flight(0,2000).more());
        assertEquals(q.flight(0,2000).id(),a.first());
        assertEquals(q.flight(0,2000).elapsed(),a.elapsed());
        assertEquals(Phase.FLIGHT,a.phase(8,0));
        assertEquals(Phase.FLIGHT,a.phase(10,0));
        assertEquals(Phase.FLIGHT,q.lane(1,true,2000).phase(9,0));
        assertEquals(Phase.QUEUE,a.phase(12,0));
        assertEquals(Phase.QUEUE,q.lane(1,true,2000).phase(11,0));
        assertEquals(IDLE,q.lane(1,false,2000));
        assertEquals(30_000,LAND);
        assertEquals(45_000,END);
        assertEquals(.5f,a.travel(14_000),.0001);
        assertEquals(Phase.FLIGHT,a.phase(10,28_999));
        assertEquals(Phase.UNLOAD,a.phase(10,29_000));
        assertEquals(1f,a.travel(29_000));
        assertEquals(Phase.TRANSFER,a.phase(8,33_100));
        assertEquals(Phase.DONE,a.phase(8,42_550));
        assertEquals(-1f,a.travel(42_550));
        q.advance(46_000);
        assertEquals(12,q.lane(0,true,46_000).first());
        assertEquals(11,q.lane(1,true,46_000).first());
        assertEquals(Phase.CREDIT,q.lane(0,true,46_000).phase(10,0));
    }

    @Test void previewsCannotClaimRealShipmentsEvenWithMatchingSequenceNumbers() {
        var q=new HubReactorFreightQueue();
        q.accept(List.of(),0);
        assertTrue(q.preview(HubReactorChain.REACTOR,0));
        q.accept(List.of(arrival(1,0),arrival(2,1)),600);
        for (int i=0;i<2;i++) {
            var lane=q.lane(i,true,1000);
            assertTrue(lane.preview());
            assertEquals(Phase.QUEUE,lane.phase(i+1,0));
            assertFalse(lane.contains(i+1));
        }
        q.advance(END);
        assertEquals(Phase.FLIGHT,q.lane(0,true,END).phase(1,0));
    }

    @Test void boundedWireFormatAndServerIssuedTokens() {
        var token=UUID.randomUUID();
        var data=new Update(token,new Panel(true,new Lane(true,44,47,5200,49,false),IDLE,List.of(
                new Cargo(47,0,HubReactorChain.GATE,"Crazer","Горизонт","fluid@minecraft:water",50000000,1770000000000L))));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            data.encode(b);
            assertEquals(data,Update.decode(b));
            b.clear();
            new Watch(token).encode(b);
            assertEquals(new Watch(token),Watch.decode(b));
            b.readerIndex(0);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->Watch.decode(b));
            b.clear();
            new Update(token,new Panel(false,IDLE,IDLE,List.of())).encode(b);
            b.setByte(b.writerIndex()-1,MAX_ROWS+1);
            assertThrows(DecoderException.class,()->Update.decode(b));
            b.clear();
            data.encode(b);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->Update.decode(b));
        } finally { b.release(); }
        assertThrows(IllegalArgumentException.class,()->new Lane(true,7,5,0,0,false));
        assertThrows(IllegalArgumentException.class,()->new Lane(true,7,7,0,7,false));
        assertThrows(IllegalArgumentException.class,()->new Lane(true,7,7,0,0,true));
        assertThrows(IllegalArgumentException.class,()->new Lane(true,0,0,END,0,true));
        assertThrows(IllegalArgumentException.class,()->new Cargo(1,1,HubReactorChain.REACTOR,"A","","minecraft:air",1,100));
    }
}
