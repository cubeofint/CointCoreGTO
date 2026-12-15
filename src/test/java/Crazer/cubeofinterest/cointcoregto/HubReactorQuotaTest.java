package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HubReactorQuotaTest {
    private final UUID stage=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID(), team=UUID.randomUUID();
    private final String iron="minecraft:iron_ingot", water="fluid@minecraft:water";

    private HubReactorQuota nextDay(HubReactorQuota before,int gap) {
        var next=new HubReactorQuota(stage,"normal",before.day+gap);
        next.counters.putAll(before.counters);
        return next;
    }

    @Test void streaksArePerMaterialAndRequireExactCompletion() {
        var book=new HubReactorQuota(stage,"normal",100);
        for (int day=0;day<8;day++) {
            var q=book.view(a,null,iron,10_000);
            assertEquals(Math.min(5+day,10),q.percent());
            assertEquals(q.percent()*100,q.left());
            book.credit(a,null,iron,q,q.left());
            assertEquals(0,book.view(a,null,iron,10_000).left());
            book=nextDay(book,1);
            assertEquals(5,book.view(a,null,water,50_000_000).percent());
        }
        assertEquals(5,nextDay(book,1).view(a,null,iron,10000).percent());
        var q=book.view(a,null,iron,10000);
        book.credit(a,null,iron,q,q.limit()-1);
        assertEquals(5,nextDay(book,1).view(a,null,iron,10000).percent());
        assertEquals(1,book.view(b,null,iron,1).left());
        assertEquals(2_500_000,book.view(b,null,water,50_000_000).left());
    }

    @Test void sharedBalanceSurvivesRelogAndCannotBeRenewedByLeavingParty() {
        var book=new HubReactorQuota(stage,"normal",100);
        book.credit(a,team,iron,book.view(a,team,iron,1000),45);
        var q=book.view(b,team,iron,1000);
        assertEquals(5,q.left());
        assertThrows(IllegalArgumentException.class,()->book.credit(b,team,iron,q,6));
        assertEquals(0,book.view(a,null,iron,1000).left());
        assertTrue(book.view(a,UUID.randomUUID(),iron,1000).changed());
        assertEquals(5,book.view(a,team,iron,1000).left());
        book.credit(b,team,iron,q,5);
        var tomorrow=nextDay(book,1);
        assertEquals(6,tomorrow.view(a,team,iron,1000).percent());
        assertEquals(5,tomorrow.view(a,null,iron,1000).percent());
        assertFalse(tomorrow.merge(book));
        assertFalse(book.merge(new HubReactorQuota(stage,"expert",100)));
        assertFalse(book.merge(new HubReactorQuota(UUID.randomUUID(),"normal",100)));
        book.credit(b,null,water,book.view(b,null,water,50000),1);
        assertTrue(book.view(b,team,water,50000).changed());
    }

    @Test void bothMenusRoundTripSharedQuotaSeparatelyFromStockAndServerTotals() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var q=new HubReactorQuota.View(48,50,5,true,false);
            var r=new HubReactorNetwork.Row(50,100,64,q);
            var frame=new HubReactorNetwork.Frame(UUID.randomUUID(),2,true,0,false,false,true,
                    List.of(r,new HubReactorNetwork.Row(0,0,1),new HubReactorNetwork.Row(0,0,1),
                            new HubReactorNetwork.Row(0,0,0),new HubReactorNetwork.Row(0,0,0)),"","");
            assertEquals(2,frame.limit(0));
            frame.encode(buf);
            assertEquals(frame,HubReactorNetwork.Frame.decode(buf));
            var me=new ProjectReceiverNetwork.Panel(BlockPos.ZERO,UUID.randomUUID(),"Зенит",1,
                    List.of(new ProjectReceiverNetwork.Row(water,2,500000,false,q)),"",true,"",0,
                    ZenithTier.UEV,0,true,null,"",null);
            me.encode(buf);
            assertEquals(me,ProjectReceiverNetwork.Panel.decode(buf));
            assertEquals(0,buf.readableBytes());
        } finally {buf.release();}
    }
}
