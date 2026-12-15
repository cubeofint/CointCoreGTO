package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMaterial.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.REACTOR;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorMaterialTest {
    private static final UUID ID=UUID.randomUUID();
    private static final HubReactorMaterial PLANKS=new HubReactorMaterial("minecraft:oak_planks","minecraft:planks",8,15);
    private static final HubReactorMaterial GEM=new HubReactorMaterial("minecraft:diamond","",1000000,1500000);
    private static final HubReactorRules DEMO_RULES=HubReactorRules.defaults(true);

    private static HubReactorRules bill(List<HubReactorMaterial> rows) {
        var bills=new ArrayList<>(DEMO_RULES.bills());
        bills.set(0,rows);
        bills.set(6,rows);
        return new HubReactorRules(DEMO_RULES.values(),bills);
    }
    private static Delivery planks() {
        return new Delivery(UUID.randomUUID(),ID,ID,"e","minecraft:birch_planks",17,Author.UNKNOWN,PLANKS.id(),PLANKS.tag());
    }

    @Test void exactQuantitiesAndLimits() {
        for (String text:List.of("1M","1m","1М","1м","1000k","1000000")) assertEquals(1000000,quantity(text));
        assertEquals(1500000,quantity("1,5М"));
        assertEquals(2501,quantity("2.501К"));
        assertEquals(1,quantity("0.000001M"));
        assertEquals(50000000,quantity("50m"));
        for (String bad:List.of("","0","0K","-10","+2","2..5K","1e5","1.5","3.00001K","1MM","1MB","100M","50000001","9999999999999999M"))
            assertThrows(IllegalArgumentException.class,()->quantity(bad),bad);
    }
    @Test void rejectMalformedAndDuplicateRows() {
        for (String id:List.of("minecraft:air","test","a:A","a:",":","a:item,1","a:b|c","a:"+"i".repeat(127)))
            assertThrows(IllegalArgumentException.class,()->new HubReactorMaterial(id,"",1,1));
        assertThrows(IllegalArgumentException.class,()->bill(List.of()));
        assertThrows(IllegalArgumentException.class,()->bill(List.of(PLANKS,PLANKS)));
        assertThrows(IllegalArgumentException.class,()->bill(List.of(PLANKS,new HubReactorMaterial("minecraft:spruce_planks",PLANKS.tag(),1,1))));
        assertThrows(IllegalArgumentException.class,()->bill(Collections.nCopies(LIMIT+1,GEM)));
        assertThrows(IllegalArgumentException.class,()->HubReactorRules.parse(bill(List.of(GEM)).serialize()+"|"));
    }
    @Test void paidRowsSurviveReorderAndConcurrentEdits() {
        var plan=new HubReactorPlan(Site.gui(ID,true,false),"n","e",bill(List.of(GEM,PLANKS)),null);
        assertEquals(15,plan.accept(planks()));
        assertEquals(15,plan.total(1,1));
        assertEquals("",bill(List.of(PLANKS)).validate(plan));
        assertEquals("",bill(List.of(PLANKS,GEM)).validate(plan));
        assertFalse(bill(List.of(GEM)).validate(plan).isBlank());
        var exact=new HubReactorMaterial(PLANKS.id(),"",8,15);
        assertFalse(bill(List.of(GEM,exact)).validate(plan).isBlank());
        var stale=new HubReactorPlan(plan.site,"n","e",bill(List.of(exact,GEM)),null);
        assertEquals(0,stale.accept(planks()));
        assertEquals(0,stale.overall());
        assertEquals(0,new HubReactorPlan(plan.site,"n","e",bill(List.of(GEM)),null).accept(planks()));
    }
    @Test void dynamicProgressAndScoresUseAllRows() {
        for (int n=1;n<=LIMIT;n++) {
            var rows=new ArrayList<HubReactorMaterial>();
            for (int i=0;i<n;i++) rows.add(new HubReactorMaterial("test:row_"+i,"",3,7));
            var rules=bill(rows);
            var p=new HubReactorPlan(Site.gui(ID,true,false),"n","e",rules,null);
            var scores=new HubReactorScores(rules,REACTOR);
            for (int i=0;i<n;i++) for (int side=0;side<2;side++) {
                assertFalse(p.complete());
                p.credit(side==0?"n":"e",i,rows.get(i).goal(side));
                scores.add(ID,Author.UNKNOWN,side,i,rows.get(i).goal(side),1);
            }
            assertTrue(p.complete());
            var page=scores.finish().page(ID,HubReactorScores.Tab.MINE,2,0,id->"User");
            assertEquals(50000,page.scores().normal());
            assertEquals(50000,page.scores().expert());
            assertEquals(n,page.materials().size());
            var report=new HubReactorNetwork.Report(new HubReactorNetwork.Query(ID,HubReactorScores.Tab.MINE,2,0),page);
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try {
                report.encode(b);
                assertEquals(report,HubReactorNetwork.Report.decode(b));
                assertFalse(b.isReadable());
            } finally { b.release(); }
        }
    }

    @Test void fluidQuotasAreDistinctAndRequireBulkReceipts() {
        String id="example:resin", liquid=fluid(id);
        var rows=List.of(new HubReactorMaterial(id,"",512,1024),
                new HubReactorMaterial(liquid,"",quantity("1M"),quantity("1K")));
        var config=bill(rows);
        assertEquals(config,HubReactorRules.parse(config.serialize()));
        assertThrows(IllegalArgumentException.class,()->new HubReactorMaterial(liquid,"forge:resin",1,1));
        assertThrows(IllegalArgumentException.class,()->new HubReactorMaterial("fluid@minecraft:empty","",1,1));
        assertThrows(IllegalArgumentException.class,()->new Delivery(ID,ID,ID,"e",liquid,1,Author.UNKNOWN,liquid,""));
        assertThrows(IllegalArgumentException.class,()->new Delivery(ID,ID,ID,"e",id,65,Author.UNKNOWN,id,""));
        assertThrows(IllegalArgumentException.class,()->new Delivery(ID,ID,ID,"e",id,1,Author.UNKNOWN,liquid,"",true));
        var plan=new HubReactorPlan(Site.gui(ID,true,false),"n","e",config,null);
        assertEquals(1000,plan.accept(new Delivery(ID,ID,ID,"e",liquid,1000000,Author.UNKNOWN,liquid,"",true)));
        assertEquals(0,plan.total(1,0));
        assertEquals(1000,plan.total(1,1));
        assertEquals(512,plan.accept(new Delivery(ID,ID,ID,"n",id,512,Author.UNKNOWN,id,"",true)));
        var cargo=new Panel(ID,1,Phase.LOAD,0,Route.HELIOS,null,List.of(0,0,0),Collections.nCopies(4,0),config);
        assertEquals(64,cargo.limit(true,0,1,2000000));
        assertEquals(1000000,cargo.bulkLimit(true,0,1,2000000));
        assertEquals(1000,cargo.bulkLimit(true,1,1,2000000));
    }

    @Test void personalHistoryPreservesBothStackAndBulkAmounts() {
        var scores=new HubReactorScores(bill(List.of(GEM)),REACTOR);
        scores.add(ID,Author.UNKNOWN,1,0,1000000,1);
        scores.add(ID,Author.UNKNOWN,1,0,64,2);
        var table=scores.finish().page(ID,HubReactorScores.Tab.HISTORY,2,0,id->"User");
        assertEquals(2,table.history().size());
        var report=new HubReactorNetwork.Report(new HubReactorNetwork.Query(ID,HubReactorScores.Tab.HISTORY,2,0),table);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            report.encode(b);
            assertEquals(report,HubReactorNetwork.Report.decode(b));
            assertFalse(b.isReadable());
        } finally { b.release(); }
    }

    @Test void maxManifestFitsPacketAndRoundTripsWithIndependentCargo() {
        var rows=new ArrayList<HubReactorMaterial>();
        for (int i=0;i<LIMIT;i++) {
            var id="x:"+"a".repeat(124)+String.format(java.util.Locale.ROOT,"%02d",i);
            rows.add(new HubReactorMaterial(id,id,HubReactorRules.CAP,HubReactorRules.CAP,maxWeight(-1)));
        }
        var config=new HubReactorRules(DEMO_RULES.values(),Collections.nCopies(9,rows));
        assertEquals(config,HubReactorRules.parse(config.serialize()));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var request=new HubReactorAdminNetwork.Request(true,20,config);
            request.encode(b);
            assertTrue(b.readableBytes()<32767);
            assertEquals(request,HubReactorAdminNetwork.Request.decode(b));
            var frame=new HubReactorNetwork.Frame(ID,1,true,1,true,false,true,
                    Collections.nCopies(LIMIT,new HubReactorNetwork.Row(0,50000000,8)),"","",REACTOR,config);
            frame.encode(b);
            assertEquals(frame,HubReactorNetwork.Frame.decode(b));
            assertEquals(5000,frame.overall());
            var pinned=DEMO_RULES.withCargo(config);
            assertEquals(DEMO_RULES.bill(REACTOR),pinned.bill(REACTOR));
            var panel=new Panel(ID,1,Phase.LOAD,0,Route.HELIOS,null,List.of(0,0,0),Collections.nCopies(2*LIMIT,0),pinned);
            assertEquals(1200000000,panel.missing(true));
            var update=new HubReactorExpeditionNetwork.Update(ID,true,panel,Collections.nCopies(LIMIT,13));
            update.encode(b);
            assertEquals(update,HubReactorExpeditionNetwork.Update.decode(b));
            assertFalse(b.isReadable());
        } finally { b.release(); }
    }
}
