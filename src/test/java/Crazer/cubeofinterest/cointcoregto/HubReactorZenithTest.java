package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorZenithNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorZenithTest {
    private static final String WATER="fluid@minecraft:water";
    private static final long NOW=1_800_000_000_000L;

    @Test void carrierIdentityIsNeverSuppliedByTheClient() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var query=new Query(UUID.randomUUID(),17,4294967299L);
            query.encode(b);
            assertEquals(28,b.readableBytes());
            assertEquals(query,Query.decode(b));
            b.clear();
            new Query(query.window(),18,-1).encode(b);
            assertThrows(DecoderException.class,()->Query.decode(b));
            b.clear();
            query.encode(b);
            b.writeUUID(UUID.randomUUID());
            assertThrows(DecoderException.class,()->Query.decode(b));
        } finally { b.release(); }
    }

    private static void roundTrip(Panel panel) {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var reply=new Reply(UUID.randomUUID(),9,panel);
            reply.encode(b);
            assertEquals(reply,Reply.decode(b));
            b.clear();
            reply.encode(b);
            b.writeByte(7);
            assertThrows(DecoderException.class,()->Reply.decode(b));
        } finally { b.release(); }
    }

    @Test void pageIncludesActualCargoTeamQuotaAndOwnerOnlyPorts() {
        var p=new Port("minecraft:overworld",-582,76,11,"UEV",Status.PAUSED,"Пауза",300,
                List.of(new Parcel(WATER,1_000_000,8_000)));
        var cargo=new HubReactorDispatch.Cargo(99999,0,HubReactorChain.REACTOR,"Crazer","Орион",WATER,8000,NOW);
        var q=new HubReactorQuota.View(9000,20000,8,true,false);
        var goal=new Goal(WATER,8000,9000,8000,98000,q,NOW+37000);
        var ports=new Ports(List.of(p),13);
        roundTrip(new Panel(0,"Орион",NOW,false,true,List.of(cargo),true,List.of(goal),ports));
        roundTrip(new Panel(-1,"",NOW,true,false,List.of(cargo),false,List.of(),Ports.EMPTY));
        roundTrip(new Panel(1,"",NOW,true,true,List.of(),false,List.of(new Goal(WATER,0,0,0,1,null,0)),Ports.EMPTY));
        roundTrip(null);
        assertThrows(IllegalArgumentException.class,()->new Panel(-1,"",NOW,true,false,List.of(),false,List.of(),ports));
        assertThrows(IllegalArgumentException.class,()->new Ports(java.util.Collections.nCopies(MAX_PORTS+1,p),99));
        assertThrows(IllegalArgumentException.class,()->new Goal(WATER,1,1,2,9,null,0));
    }

    @Test void forecastExcludesOldReceiptsAndFirstSameTimeBurstRegardlessOfReadOrder() {
        var t=new HubReactorZenithStore.Totals();
        var q=new HubReactorQuota.View(700,1000,5,true,false);
        t.add(NOW,NOW-1_800_001,400,false);
        t.add(NOW,NOW-60_000,50,true);
        t.add(NOW,NOW,100,true);
        t.add(NOW,NOW-120_000,100,false);
        t.add(NOW,NOW-120_000,50,true);
        assertEquals(700,t.paid);
        assertEquals(200,t.network);
        assertEquals(NOW+240_000,t.forecast(NOW,300,q));
        assertEquals(0,t.forecast(NOW,299,q));
        assertEquals(0,t.forecast(NOW+300_001,300,q));
        assertEquals(0,t.forecast(NOW,300,null));
        assertEquals(0,t.forecast(NOW,300,new HubReactorQuota.View(700,1000,5,true,true)));
        assertEquals(0,t.forecast(NOW,300,new HubReactorQuota.View(1000,1000,5,true,false)));
    }

    @Test void noEstimateForASingleManifest() {
        var t=new HubReactorZenithStore.Totals();
        var q=new HubReactorQuota.View(40,100,5,false,false);
        t.add(NOW,NOW-2000,20,true);
        assertEquals(0,t.forecast(NOW,1000,q));
        t.add(NOW,NOW,20,true);
        assertEquals(0,t.forecast(NOW,1000,q));
    }

    @Test void changesAccountingDateAtMoscowMidnight() {
        long midnight=java.time.Instant.parse("2026-12-15T21:00:00Z").toEpochMilli();
        assertEquals(HubReactorZenithStore.day(midnight-1)+1,HubReactorZenithStore.day(midnight));
        assertEquals(HubReactorZenithStore.day(midnight),HubReactorZenithStore.day(midnight+86_399_999L));
    }
}
