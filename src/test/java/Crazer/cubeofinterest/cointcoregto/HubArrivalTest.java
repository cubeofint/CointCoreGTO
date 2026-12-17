package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HubArrivalTest {
    @Test void boardTravelsWithTheLobbyRosterAndLegacyJsonIsStillReadable() {
        var node=new HubRoster.Node("gto-normal","Normal",false,75,List.of());
        var snapshot=new HubArrival(1765400000000L,3,44,false,HubArrival.Gate.CHARGING,72000);
        var roster=new HubRoster(List.of(node),snapshot);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            HubRoster.encode(roster,b);
            assertEquals(roster,HubRoster.decode(b));
            assertEquals(0,b.readableBytes());
            b.writeUtf("{\"nodes\":["+HubRoster.json(node)+"]}");
            var old=HubRoster.decode(b);
            assertNull(old.arrival());
            assertEquals(roster.nodes(),old.nodes());
            assertEquals(old.menuSnapshot(1234),roster.menuSnapshot(1234));
        } finally { b.release(); }
    }

    @Test void stagedSuppliesRequireBothPlanetsAndDoNotDeclareIgnition() {
        var plan=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),
                "n","e",HubReactorRules.defaults(false).aurora(false),null);
        for (var phase:HubReactorPhase.ALL) {
            var empty=HubArrival.snapshot(1,plan,HubArrival.Gate.NEXT,2000);
            assertEquals(phase.ordinal(),empty.stage());
            assertEquals(0,empty.percent());
            for (int i=0;i<plan.rows.size();i++) {
                var item=plan.rows.get(i);
                if (item.phase()==phase) plan.credit("n",i,item.normal());
            }
            var half=HubArrival.snapshot(2,plan,HubArrival.Gate.QUOTA,0);
            assertEquals(phase.ordinal(),half.stage());
            assertEquals(50,half.percent());
            for (int i=0;i<plan.rows.size();i++) {
                var item=plan.rows.get(i);
                if (item.phase()==phase) plan.credit("e",i,item.expert());
            }
        }
        var done=HubArrival.snapshot(3,plan,HubArrival.Gate.INACTIVE,0);
        assertEquals(9,done.stage());
        assertEquals(100,done.percent());
    }
}
