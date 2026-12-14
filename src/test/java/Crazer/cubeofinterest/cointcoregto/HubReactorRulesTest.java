package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorRules.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorRulesTest {
    private final UUID id=UUID.randomUUID();
    private HubReactorRules change(int... pairs) {
        var list=new ArrayList<>(defaults(true).values());
        for (int i=0;i<pairs.length;i+=2) list.set(pairs[i],pairs[i+1]);
        return new HubReactorRules(list);
    }

    @Test void existingRunsUseThePreviousBillsAndSchedules() {
        for (boolean demo:List.of(true,false)) {
            var rules=defaults(demo);
            assertEquals(rules,parse(rules.serialize()));
            assertEquals(HubReactorGrid.timing(demo),rules.grid());
            assertEquals(HubReactorExpedition.timing(demo),rules.flight());
            for (var stage:ALL) for (var item:Material.values()) for (int side=0;side<2;side++)
                assertEquals(stage.goal(item,demo),rules.goal(stage,item,side));
            for (var route:HubReactorExpedition.ROUTES) {
                for (int i=0;i<3;i++) for (int side=0;side<2;side++)
                    assertEquals(route.cargo.get(i).goal(demo),rules.cargo(route,i,side));
                assertEquals(route.effect,rules.effect(route));
            }
            for (var bonus:HubReactorGrid.OPTIONS) assertEquals(bonus.amount,rules.amount(bonus));
        }
    }

    @Test void blockBadConfigurationBeforeSaving() {
        assertThrows(IllegalArgumentException.class,()->change(0,0));
        assertThrows(IllegalArgumentException.class,()->change(59,CAP+1));
        assertThrows(IllegalArgumentException.class,()->change(65,-1));
        assertThrows(IllegalArgumentException.class,()->change(79,91));
        assertThrows(IllegalArgumentException.class,()->change(78,0,79,0,80,0));
        assertThrows(IllegalArgumentException.class,()->change(81,0,82,0,83,0));
        assertThrows(IllegalArgumentException.class,()->change(TIMES,9));
        assertThrows(IllegalArgumentException.class,()->change(89,604801));
        assertThrows(IllegalArgumentException.class,()->parse("v1:1,2"));
        assertThrows(IllegalArgumentException.class,()->parse("v2:"));
        assertThrows(UnsupportedOperationException.class,()->defaults(true).values().set(0,6));
        assertEquals(1814400000,change(84,604800,85,604800,86,604800).grid().period());
    }

    @Test void existingPaymentsLimitEditsAndOnlyDeliveryCanFinish() {
        var plan=new HubReactorPlan(Site.gui(id,true,false),"n","e");
        for (var mat:Material.values()) {
            plan.credit("n",mat,plan.goal(mat)-(mat==Material.IRON?2:0));
            plan.credit("e",mat,plan.goal(mat));
        }
        assertFalse(change(0,5).validate(plan).isEmpty());
        assertFalse(change(0,6).validate(plan).isEmpty());
        assertTrue(change(0,7,1,10).validate(plan).isEmpty());
        plan.credit("n",Material.IRON,2);
        var next=plan.successor(UUID.randomUUID(),GATE.key);
        assertFalse(change(0,9).validate(next).isEmpty());
        assertTrue(change(10,9).validate(next).isEmpty());
    }

    @Test void twoIndependentGoalsAndPacketRoundTrip() {
        var rules=change(0,CAP,1,4,POWER,33,60,8);
        var p=new HubReactorPlan(Site.gui(id,true,false),"n","e",rules,null);
        p.credit("n",Material.IRON,CAP-1);
        p.credit("e",Material.IRON,4);
        assertEquals(1999,p.progress(0));
        assertEquals(2000,p.progress(1));
        var rows=new ArrayList<HubReactorNetwork.Row>();
        for (var mat:Material.values()) rows.add(new HubReactorNetwork.Row(p.total(0,mat),p.total(1,mat),64));
        var frame=new HubReactorNetwork.Frame(id,1,true,0,true,false,true,rows,"","",REACTOR,rules);
        assertEquals(1,frame.limit(0));
        assertEquals(p.progress(0),frame.progress(0));
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            frame.encode(buf);
            assertEquals(frame,HubReactorNetwork.Frame.decode(buf));
            var request=new Request(false,35,rules);
            request.encode(buf);
            assertEquals(request,Request.decode(buf));
            var reply=new Reply(Kind.SAVED,false,36,4,rules,"",new Options(id,"Сезон",List.of("Продолжить")));
            reply.encode(buf);
            assertEquals(reply,Reply.decode(buf));
            new Request(true,3,null).encode(buf);
            buf.writeByte(0);
            assertThrows(DecoderException.class,()->Request.decode(buf));
        } finally { buf.release(); }
    }

    @Test void networkPreservesPinnedFlightAndGridRules() {
        var rules=change(60,30000,61,1000,78,50,81,75,84,1800,89,604800);
        var grid=new HubReactorGridNetwork.Update(id,HubReactorGridNetwork.Kind.SYNC,
                new HubReactorGrid.Panel(7,HubReactorGrid.Phase.VOTE,1800000,
                        new HubReactorGrid.Counts(0,0,0),null,rules));
        var flight=new HubReactorExpeditionNetwork.Update(id,true,
                new HubReactorExpedition.Panel(id,4,HubReactorExpedition.Phase.LOAD,0,
                        HubReactorExpedition.Route.HELIOS,null,List.of(1,0,0),List.of(29998,0,0,500,0,0),rules));
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            grid.encode(buf);
            assertEquals(grid,HubReactorGridNetwork.Update.decode(buf));
            flight.encode(buf);
            var decoded=HubReactorExpeditionNetwork.Update.decode(buf);
            assertEquals(flight,decoded);
            assertEquals(2,decoded.panel().limit(true,0,0,64));
            assertEquals(500,decoded.panel().remaining(true,1,0));
            var mining=new HubReactorGridNetwork.Mining(3000,70);
            mining.encode(buf);
            assertEquals(mining,HubReactorGridNetwork.Mining.decode(buf));
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    @Test void splitDeliveriesDoNotLoseRoundingPoints() {
        var scores=new HubReactorScores(change(0,3,1,6),REACTOR);
        var author=new Author("Player",id,"Team");
        for (int i=0;i<3;i++) {
            scores.add(id,author,0,Material.IRON,1,100);
            scores.add(id,author,1,Material.IRON,1,100);
        }
        var page=scores.finish().page(id,HubReactorScores.Tab.MINE,2,0,x->"");
        assertEquals(10000,page.scores().normal());
        assertEquals(5000,page.scores().expert());
    }

    @Test void costsCannotOverflowAndBoostStrengthIsEffective() {
        assertEquals(100,HubReactorGrid.acceleratedDuration(135,35));
        assertEquals(1,HubReactorGrid.reducedCost(1,90));
        assertEquals(Long.MAX_VALUE/10+1,HubReactorGrid.reducedCost(Long.MAX_VALUE,90));
        assertEquals(135,HubReactorExpedition.boostedExperience(100,35,0));
        assertEquals(2,HubReactorExpedition.boostedExperience(1,35,34));
        assertEquals(1,HubReactorExpedition.boostedExperience(1,35,35));
        assertEquals(Integer.MAX_VALUE,HubReactorExpedition.boostedExperience(Integer.MAX_VALUE,200,0));
    }
}
