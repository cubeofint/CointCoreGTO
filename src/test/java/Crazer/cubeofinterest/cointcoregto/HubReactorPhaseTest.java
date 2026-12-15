package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.REACTOR;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPhase.ALL;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorPhaseTest {
    private static HubReactorPlan plan(HubReactorRules rules) {
        return new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),"n","e",rules,null);
    }

    private static HubReactorPlan.Delivery parcel(HubReactorPlan p, int i, int side, int amount) {
        var m=p.rows.get(i);
        return new HubReactorPlan.Delivery(UUID.randomUUID(),p.site.id(),UUID.randomUUID(),
                side==0?"n":"e",m.id(),amount,HubReactorPlan.Author.UNKNOWN,m.ledgerKey(),m.tag(),true,m.minTier());
    }

    private static void compareClient(HubReactorPlan p) {
        var rows=new ArrayList<HubReactorNetwork.Row>();
        for (int i=0;i<p.rows.size();i++) rows.add(new HubReactorNetwork.Row(p.total(0,i),p.total(1,i),64));
        var frame=new HubReactorNetwork.Frame(UUID.randomUUID(),1,true,1,false,false,true,rows,"","",REACTOR,p.rules);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            frame.encode(buf);
            var received=HubReactorNetwork.Frame.decode(buf);
            assertEquals(frame,received);
            assertEquals(p.phase(),received.phase());
            for (int i=0;i<p.rows.size();i++) {
                assertEquals(p.open(i),received.accepting(i));
                assertEquals(Math.min(64,p.acceptable(1,i)),received.limit(i));
            }
            for (int side=0;side<2;side++) assertEquals(p.progress(side),received.progress(side));
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    @Test void eachStageWaitsForBothNodesEvenWhenOneFinishesFirst() {
        var p=plan(HubReactorRules.defaults(false).aurora(false));
        assertTrue(p.rows.size()>HubReactorMaterial.LIMIT);
        assertEquals(0,p.overall());
        assertFalse(p.complete());
        assertEquals(0,p.accept(parcel(p,11,0,1)));
        assertEquals(1,p.accept(parcel(p,0,0,5000),1));
        assertEquals(1,p.total(0,0));
        int points=0;
        for (var phase:ALL) {
            int n=phase.ordinal();
            assertEquals(n,p.phase());
            for (int side=0;side<2;side++) {
                for (int i=0;i<p.rows.size();i++) {
                    var m=p.rows.get(i);
                    if (m.phase()!=phase) continue;
                    assertTrue(p.open(i));
                    int left=p.remaining(side,i);
                    assertEquals(left,p.accept(parcel(p,i,side,m.goal(side))));
                    assertEquals(0,p.accept(parcel(p,i,side,1)));
                    if (side==0) points+=p.rules.points(REACTOR,i);
                }
                assertEquals(HubReactorPhase.boundary(n+1),p.progress(side));
                assertEquals(n+side,p.phase());
                if (side==0 && n+1<ALL.size()) {
                    int next=HubReactorMaterial.index(p.rows,ALL.get(n+1).component);
                    assertEquals(0,p.accept(parcel(p,next,0,1)));
                    assertEquals(0,p.total(0,next));
                }
                compareClient(p);
            }
            assertEquals(n==8,p.complete());
        }
        assertEquals(50_000,points);
        assertEquals(10_000,p.overall());
        assertFalse(p.canAdvance(HubReactorChain.GATE));
    }

    @Test void reloadingTotalsDoesNotRequireDeliveryOrderAndAlmostDoneIsNeverDone() {
        var rules=HubReactorRules.defaults(false).aurora(false);
        var p=plan(HubReactorRules.parse(rules.serialize()));
        for (int i=p.rows.size()-1;i>=0;i--) {
            p.credit("e",i,p.rows.get(i).expert());
            p.credit("n",i,p.rows.get(i).normal()-(i==0?1:0));
        }
        assertEquals(0,p.phase());
        assertTrue(p.progress(0)<HubReactorPhase.boundary(1));
        assertFalse(p.complete());
        assertEquals(1,p.accept(parcel(p,0,0,1)));
        assertTrue(p.complete());
    }

    @Test void rulesSurviveRestartAndProtectPaidPhasesAndHistoricalManifests() {
        for (boolean demo:new boolean[]{false,true}) {
            var prior=HubReactorRules.defaults(demo);
            var fresh=HubReactorRulesStore.launchRules(new HubReactorRulesStore.Version(0,prior),demo);
            assertTrue(fresh.phased());
            int finalRow=HubReactorMaterial.index(fresh.bill(REACTOR),HubReactorPhase.IGNITION.component);
            assertTrue(finalRow>=0);
            assertEquals(demo?1:HubReactorCargo.manifest(false).get(finalRow).normal(),fresh.bill(REACTOR).get(finalRow).normal());
            assertTrue(fresh.serialize().startsWith("v5:"));
            assertEquals(fresh,HubReactorRules.parse(fresh.serialize()));
            assertEquals(fresh,HubReactorRulesStore.launchRules(new HubReactorRulesStore.Version(1,fresh),demo));
            var legacy=prior.forNewSeason(true);
            assertFalse(legacy.phased());
            assertEquals(legacy,HubReactorRules.parse(legacy.serialize()));
            assertEquals(legacy,HubReactorRulesStore.launchRules(new HubReactorRulesStore.Version(1,legacy),demo));
            assertFalse(fresh.validate(plan(legacy)).isEmpty());
            assertTrue(prior.serialize().startsWith("v1:"));
        }

        var rules=HubReactorRules.defaults(false).aurora(false);
        var p=plan(rules);
        var bills=new ArrayList<>(rules.bills());
        var rows=new ArrayList<>(p.rows);
        bills.set(0,rows);
        for (int i=0;i<rows.size() && rows.get(i).phase()==ALL.get(0);i++) for (int side=0;side<2;side++)
            assertTrue(p.accept(parcel(p,i,side,p.rows.get(i).goal(side)))>0);
        assertEquals(1,p.phase());
        rows.set(0,new HubReactorMaterial(rows.get(0).id(),"",6000,6000));
        assertFalse(new HubReactorRules(rules.values(),bills,true).validate(p).isEmpty());
        rows.set(0,p.rows.get(0));
        int nextPhase=HubReactorMaterial.index(rows,ALL.get(1).component);
        int last=HubReactorMaterial.index(rows,ALL.get(8).component);
        Collections.swap(rows,nextPhase,last);
        assertTrue(new HubReactorRules(rules.values(),bills,true).validate(p).isEmpty());
        rows.remove(last);
        assertThrows(IllegalArgumentException.class,()->new HubReactorRules(rules.values(),bills,true));
    }

    @Test void onlyAPausedUnpaidDemoMayOptInAfterStarting() {
        var old=HubReactorRules.defaults(true);
        var demo=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),true,true),"n","e",old,null);
        var next=old.aurora(true);
        assertEquals("",HubReactorEscrow.validate(old,next,true));
        assertEquals("",next.validate(demo));
        demo.credit("n",0,1);
        assertFalse(next.validate(demo).isEmpty());
    }
}
