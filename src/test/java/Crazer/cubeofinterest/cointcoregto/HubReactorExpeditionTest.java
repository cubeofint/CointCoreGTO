package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Phase.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Route.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpeditionNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorExpeditionTest {
    private final UUID mission=UUID.randomUUID(), window=UUID.randomUUID();
    private final List<Integer> totals=List.of(2,7,5), empty=List.of(0,0,0,0,0,0);

    @Test void dormantSeasonDoesNotStartPollsOrAcceptUncommittedCargoAfterGateCompletion() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(HubReactorExpedition.enabled());
        var reactor=new HubReactorPlan(HubReactorPlan.Site.gui(window,true,false),"normal","expert");
        var gate=reactor.successor(UUID.randomUUID(),HubReactorChain.GATE.key);
        for (var stage:List.of(reactor,gate)) {
            for (var mat:HubReactorPlan.Material.values()) {
                stage.credit("normal",mat,stage.goal(0,mat));
                stage.credit("expert",mat,stage.goal(1,mat));
            }
        }
        assertTrue(gate.gateBuilt());
        assertTrue(gate.canAdvance(HubReactorChain.STATION));
        var db=new HubReactorStore(()->{ throw new AssertionError("Unexpected mission transaction"); },
                "hub","normal","expert");
        var store=new HubReactorExpeditionStore(db);
        assertNull(store.sync(gate,true,null).state());
        var vote=new HubReactorExpeditionStore.Vote(mission,window,HELIOS);
        assertFalse(store.sync(gate,false,vote).voted());
        var receipt=new HubReactorPlan.Delivery(UUID.randomUUID(),mission,window,"normal","minecraft:copper_ingot",4);
        assertEquals(0,HubReactorExpeditionStore.accept(null,gate,receipt));
        var service=new HubReactorExpeditionService(null,store);
        service.tick();
        assertNull(service.panel(window));
        assertEquals(0,service.limitBulk(null,mission,gate.rows.get(0),0,100));
        var votes=new ArrayList<Boolean>();
        service.vote(null,mission,HELIOS,votes::add);
        assertEquals(List.of(false),votes);
    }

    @Test void resettingAnOldEditorPreservesHiddenBillsStrengthsAndTimers() {
        var draft=HubReactorRules.defaults(true);
        var numbers=new ArrayList<>(HubReactorRules.defaults(false).values());
        numbers.set(HubReactorRules.POWER,17);
        numbers.set(HubReactorRules.POWER+3,31);
        var prior=new HubReactorRules(numbers);
        var saved=HubReactorRulesStore.seasonEdit(prior,draft);
        var retained=HubReactorExpedition.enabled()?draft:prior;
        for (var stage:HubReactorChain.ALL) {
            var source=HubReactorChain.reactorOnly() && stage!=HubReactorChain.REACTOR ? prior : draft;
            assertEquals(source.bill(stage),saved.bill(stage));
        }
        for (var bonus:HubReactorGrid.OPTIONS) assertEquals(draft.percent(bonus),saved.percent(bonus));
        assertEquals(draft.grid(),saved.grid());
        for (var route:ROUTES) {
            assertEquals(retained.bill(route),saved.bill(route));
            assertEquals(retained.percent(route),saved.percent(route));
        }
        assertEquals(retained.flight(),saved.flight());
        assertEquals(saved,HubReactorRules.parse(saved.serialize()));
    }

    @Test void smallExperienceDropsAreNotRoundedDownEveryTime() {
        for (int base=1;base<50;base++) {
            int total=0;
            for (int roll=0;roll<5;roll++) total+=boostedExperience(base,roll);
            assertEquals(6*base,total);
        }
        assertEquals(Integer.MAX_VALUE,boostedExperience(Integer.MAX_VALUE,0));
    }

    @Test void noAutomaticWinnerAndTiesRotate() {
        assertNull(winner(0,List.of(0,0,0)));
        assertEquals(HELIOS,winner(0,List.of(4,4,0)));
        assertEquals(BOREAS,winner(1,List.of(4,4,0)));
        assertEquals(EDEN,winner(2,List.of(4,4,4)));
        assertEquals(BOREAS,winner(3,totals));
    }

    @Test void elapsedTimeSurvivesDowntimeWithoutExtendingRewards() {
        for (var t:List.of(timing(false),timing(true))) {
            assertEquals(new Flight(OUTBOUND,t.leg()),flight(t,0));
            assertEquals(new Flight(OUTBOUND,1),flight(t,t.leg()-1));
            assertEquals(new Flight(RETURN,t.leg()),flight(t,t.leg()));
            assertEquals(new Flight(REWARD,t.reward()),flight(t,t.leg()*2L));
            assertEquals(new Flight(REWARD,1),flight(t,t.leg()*2L+t.reward()-1));
            assertNull(flight(t,t.leg()*2L+t.reward()));
            assertNull(flight(t,Long.MAX_VALUE));
        }
    }

    @Test void cargoIsPerNodeAndLimitedToExistingStockAndOneStack() {
        var p=new Panel(mission,0,LOAD,0,BOREAS,null,totals,List.of(4,2,1,1,2,1));
        assertEquals(10000,p.progress(true,0));
        assertEquals(7500,p.progress(true,1));
        assertEquals(3,p.missing(true));
        assertEquals(0,p.limit(true,-1,0,20));
        assertEquals(0,p.limit(true,0,0,20));
        assertEquals(3,p.limit(true,1,0,20));
        assertEquals(2,p.limit(true,1,0,2));
        assertEquals(64,p.limit(false,0,0,100));
        assertEquals(0,p.limit(false,0,-1,100));
        assertEquals(0,new Panel(mission,0,RETURN,1,EDEN,null,totals,empty).limit(false,0,1,8));
    }

    @Test void validStockIsDifferentForEachRoute() {
        for (var r:ROUTES) {
            assertEquals(3,r.cargo.stream().map(Supply::item).distinct().count());
            for(int i=0;i<3;i++) {
                var s=r.cargo.get(i);
                assertEquals(i,r.index(s.item()));
                assertTrue(s.demo()>0 && s.demo()<=s.full() && s.full()<=512);
            }
        }
    }

    @Test void viewerSeesOnlyOwnBallotAndAggregate() {
        var p=new Panel(mission,9,VOTE,1,null,null,totals,empty);
        var snap=new Snapshot(window,p,System.nanoTime(),Map.of(window,EDEN));
        assertEquals(EDEN,snap.panel(window).mine());
        assertNull(snap.panel(UUID.randomUUID()).mine());
        assertEquals(14,snap.panel(window).totalVotes());
    }

    @Test void rejectsInvalidRequests() {
        assertThrows(DecoderException.class,()->new Request(window,mission,0,3,0));
        assertThrows(DecoderException.class,()->new Request(window,mission,0,HubReactorMaterial.LIMIT,1));
        assertThrows(DecoderException.class,()->new Request(window,mission,0,-1,0));
        assertThrows(DecoderException.class,()->new Request(window,mission,0,0,65));
        assertThrows(DecoderException.class,()->new Request(window,mission,-1,0,0));
        assertThrows(DecoderException.class,()->new Request(window,mission,0,0,-1));
        assertThrows(IllegalArgumentException.class,()->new Panel(mission,1,LOAD,0,null,null,totals,empty));
    }

    @Test void optionalChannelRoundTrip() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var a:List.of(new Request(window,mission,0,0,0),new Request(window,mission,5,2,64))) {
                a.encode(b);
                assertEquals(a,Request.decode(b));
            }
            for (var u:List.of(new Update(window,true,null),
                    new Update(window,false,new Panel(mission,4,VOTE,3000,null,HELIOS,totals,empty)),
                    new Update(window,true,new Panel(mission,5,LOAD,0,EDEN,null,totals,List.of(512,5,0,0,0,3))))) {
                u.encode(b);
                assertEquals(u,Update.decode(b));
            }
            assertFalse(b.isReadable());
        } finally { b.release(); }
    }
}
