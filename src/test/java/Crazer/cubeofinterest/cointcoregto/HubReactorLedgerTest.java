package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.REACTOR;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMaterial.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPhase.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorLedgerTest {
    private static final UUID PLAYER=UUID.randomUUID();
    private static HubReactorRules rules(List<HubReactorMaterial> rows) {
        var base=HubReactorRules.defaults(false);
        var bills=new ArrayList<>(base.bills());
        bills.set(REACTOR.ordinal(),rows);
        return new HubReactorRules(base.values(),bills,true);
    }
    private static HubReactorPlan plan(HubReactorRules rules) {
        return new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),"n","e",rules,null);
    }
    private static HubReactorPlan.Delivery send(HubReactorPlan p,HubReactorMaterial row,int tier) {
        return new HubReactorPlan.Delivery(UUID.randomUUID(),p.site.id(),PLAYER,"n",row.id(),1,
                HubReactorPlan.Author.UNKNOWN,row.ledgerKey(),row.tag(),tier>=0,tier);
    }
    private static List<HubReactorMaterial> legacy() {
        var old=new ArrayList<HubReactorMaterial>();
        old.add(new HubReactorMaterial(DENSE_IRON,"",5000,5000));
        old.add(new HubReactorMaterial(DENSE_COPPER,"",2500,2500));
        old.add(new HubReactorMaterial(DENSE_STEEL,"",1000,1000));
        for (var phase:ALL) old.add(new HubReactorMaterial(phase.component,"",2,2));
        return old;
    }

    @Test void oldBillsKeepTheirReceiptKeysAndAcceptEarlierInFlightOrders() {
        var v4=rules(legacy());
        String previous=v4.serialize();
        assertTrue(previous.startsWith("v4:"));
        assertEquals(v4,HubReactorRules.parse(previous));
        assertEquals(v4,HubReactorRulesStore.launchRules(new HubReactorRulesStore.Version(3,v4),false));
        var active=plan(v4);
        for (var row:active.rows) {
            assertEquals(row.id(),row.ledgerKey());
            assertEquals(-1,row.minTier());
        }
        var original=active.rows.get(0);
        assertEquals(1,active.accept(send(active,original,0)));
        var edited=new ArrayList<>(active.rows);
        edited.add(new HubReactorMaterial(original.id(),"",20,20,8,1,1));
        var mixed=rules(edited);
        assertEquals("",mixed.validate(active));
        assertEquals(mixed,HubReactorRules.parse(mixed.serialize()));
        assertEquals(0,plan(mixed).index(original.id()));
        assertEquals(12,plan(mixed).index(edited.get(12).ledgerKey()));
        edited.remove(0);
        assertFalse(rules(edited).validate(active).isEmpty());
    }

    @Test void recurringLiquidGetsIndependentCountersAndLateReceiptCannotSpillOver() {
        var rows=legacy();
        var id=fluid("gtceu:helium");
        var first=new HubReactorMaterial(id,"",10_000,20_000,8,0,0);
        var second=new HubReactorMaterial(id,"",50_000,30_000,10,1,1);
        rows.add(first);
        rows.add(second);
        var season=rules(rows);
        var p=plan(season);
        var late=send(p,first,0);
        assertTrue(late.matchesReceipt(id));
        assertFalse(send(p,second,1).matchesReceipt(id));
        assertTrue(send(p,second,1).matchesReceipt(second.ledgerKey()));
        assertEquals(0,p.accept(send(p,second,1)));
        for (int i=0;i<rows.size();i++) if (rows.get(i).phase()==FOUNDATION) {
            p.credit("n",i,rows.get(i).normal());
            p.credit("e",i,rows.get(i).expert());
        }
        assertEquals(1,p.phase());
        assertEquals(0,p.accept(late));
        assertEquals(0,p.accept(send(p,second,0)));
        assertEquals(1,p.accept(send(p,second,1)));
        assertEquals(10_000,p.total(0,p.index(first.ledgerKey())));
        assertEquals(1,p.total(0,p.index(second.ledgerKey())));
        var after=plan(HubReactorRules.parse(season.serialize()));
        for (int i=0;i<rows.size();i++) after.credit("n",after.index(rows.get(i).ledgerKey()),p.total(0,i));
        assertEquals(1,after.total(0,after.index(second.ledgerKey())));
        var scores=new HubReactorScores(season,REACTOR);
        scores.add(PLAYER,HubReactorPlan.Author.UNKNOWN,0,p.index(first.ledgerKey()),40,500);
        scores.add(PLAYER,HubReactorPlan.Author.UNKNOWN,0,p.index(second.ledgerKey()),91,501);
        var mine=scores.finish().page(PLAYER,HubReactorScores.Tab.MINE,2,0,id2->"test").materials();
        assertEquals(40,mine.get(p.index(first.ledgerKey())).normal());
        assertEquals(91,mine.get(p.index(second.ledgerKey())).normal());
    }

    @Test void legacyEditsOverTwelveTotalRowsCanBeReadAfterSaving() {
        var rows=legacy();
        rows.add(new HubReactorMaterial("minecraft:stone","",1,1));
        var season=rules(rows);
        assertTrue(season.serialize().startsWith("v5:"));
        assertEquals(season,HubReactorRules.parse(season.serialize()));
        var p=plan(season);
        var old=new HubReactorPlan.Delivery(UUID.randomUUID(),p.site.id(),PLAYER,"n",OTHER_STEEL,1,
                HubReactorPlan.Author.UNKNOWN,STEEL,"");
        assertTrue(old.matchesReceipt(OTHER_STEEL));
    }

    @Test void ordinaryMaterialsWithTierCannotBypassReceiverOrNewMinimum() {
        var rows=legacy();
        var mat=new HubReactorMaterial("minecraft:stone","",30,30,1,0,0);
        rows.add(mat);
        var p=plan(rules(rows));
        assertTrue(mat.requiresZenith());
        assertEquals(0,p.accept(send(p,mat,-1)));
        assertEquals(1,p.accept(send(p,mat,0)));
        var late=send(p,mat,0);
        rows.set(rows.size()-1,new HubReactorMaterial(mat.id(),"",30,30,1,0,3));
        var changed=new HubReactorPlan(p.site,"n","e",rules(rows),null);
        assertEquals(0,changed.accept(late));
        assertEquals(1,changed.accept(send(changed,mat,3)));
        assertThrows(IllegalArgumentException.class,()->new HubReactorMaterial(mat.id(),"",30,30,1025,0,0));
        for (var tier:ZenithTier.values()) assertEquals(tier.items(),maxWeight(tier.ordinal()));
    }

    @Test void all108SlotsSurviveAdminAndStatisticsPacketsAndCannotExceedPhaseLimit() {
        var rows=new ArrayList<HubReactorMaterial>();
        for (var phase:ALL) {
            int k=phase.ordinal();
            rows.add(new HubReactorMaterial(phase.component,"",12,12,maxWeight(k),k,k));
            for (int i=1;i<LIMIT;i++) rows.add(new HubReactorMaterial("test:part"+i,"",1,2,8,k,0));
        }
        assertEquals(TOTAL_LIMIT,rows.size());
        var r=rules(rows);
        int last=rows.size()-1;
        var id=UUID.randomUUID();
        var request=new HubReactorAdminNetwork.Request(false,42,r);
        var completed=new HubReactorAdminNetwork.Reply(HubReactorAdminNetwork.Kind.OPEN,false,42,9,r,"");
        var stats=new HubReactorScores(r,REACTOR);
        stats.add(PLAYER,HubReactorPlan.Author.UNKNOWN,0,last,1,15);
        stats.finish();
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            request.encode(buf);
            assertTrue(buf.readableBytes()<32767);
            assertEquals(request,HubReactorAdminNetwork.Request.decode(buf));
            completed.encode(buf);
            assertEquals(completed,HubReactorAdminNetwork.Reply.decode(buf));
            for (var tab:List.of(HubReactorScores.Tab.MINE,HubReactorScores.Tab.HISTORY)) {
                var report=new HubReactorNetwork.Report(new HubReactorNetwork.Query(id,tab,2,0),
                        stats.page(PLAYER,tab,2,0,x->"test"));
                report.encode(buf);
                assertEquals(report,HubReactorNetwork.Report.decode(buf));
            }
            assertFalse(buf.isReadable());
        } finally {buf.release();}
        var invalid=new ArrayList<>(rows);
        invalid.remove(2);
        invalid.add(new HubReactorMaterial("test:extra","",1,2,1,8,8));
        assertThrows(IllegalArgumentException.class,()->rules(invalid));
        invalid.remove(invalid.size()-1);
        invalid.add(rows.get(1));
        assertThrows(IllegalArgumentException.class,()->rules(invalid));
    }
}
