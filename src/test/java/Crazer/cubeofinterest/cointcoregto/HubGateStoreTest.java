package Crazer.cubeofinterest.cointcoregto;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import static Crazer.cubeofinterest.cointcoregto.HubGateStore.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubGateStoreTest {
    @Test void onlySupportedComponentsAndTheRemainingScore() {
        assertEquals(0,value("gtceu:mv_sensor"));
        assertEquals(0,value("other:hv_sensor"));
        assertEquals(0,value("gtceu:iv_circuit"));
        assertEquals(1,value("gtceu:hv_electric_motor"));
        assertEquals(2,value("gtceu:ev_conveyor_module"));
        assertEquals(4,value("gtceu:iv_sensor"));
        assertEquals(4,value("gtceu:luv_robot_arm"));
        assertEquals(0,value("gtceu:max_electric_motor"));
        for(String suffix:PARTS)assertEquals(4,value("gtocore:max_"+suffix));
        assertEquals(1,count(9999,64,4));
        assertEquals(0,count(10000,64,1));
        assertEquals(0,count(9900,64,0));
    }
    @Test void bonusesBelongToThreeLeadersOnTheirOriginalWorld() {
        var ranks=new LinkedHashMap<Account,Rank>();
        var id=UUID.randomUUID();
        for(int i=0;i<4;i++)ranks.put(new Account("node"+i,UUID.randomUUID()),new Rank("A"+i,2500,id));
        assertTrue(summarize(9999,new HashMap<>(),Map.of(),ranks).credits().isEmpty());
        var result=summarize(10000,new HashMap<>(),Map.of(),ranks);
        assertEquals(Map.of(new Account("node0",id),1000,new Account("node1",id),500,new Account("node2",id),250),result.credits());
        assertEquals(3,result.teams().size());
    }
    @Test void dockFloorWallsAndOpenWalkwaysRotateWithThePad() {
        for(int t=0;t<4;t++) {
            var port=new Port(BlockPos.ZERO,t,"test",null);
            var pair=new Frame(null,port);
            double a=t*Math.PI/2;
            double cx=.5+5.4*Math.sin(a),cz=.5-5.4*Math.cos(a);
            var feet=new AABB(cx-.13,.57,cz-.13,cx+.13,.8,cz+.13);
            assertFalse(HubDockCollision.shapes(List.of(),feet,pair,0).isEmpty());
            assertTrue(HubDockCollision.shapes(List.of(),feet.move(0,1,0),pair,0).isEmpty());
            assertFalse(HubDockCollision.shapes(List.of(),feet.move(4.82*Math.cos(a),3,4.82*Math.sin(a)),pair,0).isEmpty());
        }
    }
}
