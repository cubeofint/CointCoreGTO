package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Phase;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Directory;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Row;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClientReactorChargeTest {
    private static final HubReactorGrid.Timing TIMING=new HubReactorGrid.Timing(180000,30000,50000);

    private static Directory project(boolean complete,boolean online) {
        var rules=HubReactorRules.defaults(false).aurora(false);
        var rows=rules.bill(HubReactorChain.REACTOR).stream().map(m->
                new Row(m.goal(0),complete?m.goal(1):0,0)).toList();
        var id=UUID.randomUUID();
        var frame=new Frame(id,1,true,-1,false,false,online,rows,"","",HubReactorChain.REACTOR,rules);
        return new Directory(frame,true,List.of(),id);
    }

    private static HubReactorGrid.Panel panel(Phase phase) {
        return new HubReactorGrid.Panel(2,phase,30000,new HubReactorGrid.Counts(1,0,0),null);
    }

    @Test void separateSuppliesNeverPowerTheReactor() {
        var partial=project(false,true);
        var data=ClientReactorCharge.read(partial,false,false,panel(Phase.ACTIVE),TIMING,30000);
        assertFalse(data.built());
        assertEquals(10000,data.level(0));
        assertEquals(0,data.level(1));
        assertFalse(data.live());
        assertEquals(0f,data.intensity());
        var idle=new Directory(partial.current(),false,List.of(),partial.replaces());
        assertEquals(0,ClientReactorCharge.read(idle,false,false,null,TIMING,0).level(0));
    }

    @Test void canOnlyLightAfterIgnitionWithFreshData() {
        var full=project(true,true);
        var panel=panel(Phase.ACTIVE);
        assertFalse(ClientReactorCharge.read(full,false,true,panel,TIMING,25000).live());
        assertFalse(ClientReactorCharge.read(full,true,false,panel,TIMING,25000).live());
        assertFalse(ClientReactorCharge.read(project(true,false),false,false,panel,TIMING,25000).live());
        assertFalse(ClientReactorCharge.read(full,false,false,panel,TIMING,0).live());
        assertFalse(ClientReactorCharge.read(full,false,false,null,TIMING,0).live());
    }

    @Test void eachPhaseUsesTheSingleConfiguredReservoir() {
        var full=project(true,true);
        for (var phase:Phase.values()) {
            var data=ClientReactorCharge.read(full,false,false,panel(phase),TIMING,20000);
            assertTrue(data.live());
            int expected=switch (phase) {
                case VOTE, SKIPPED -> 10000;
                case ACTIVE -> 4000;
                case CHARGE -> 8000;
            };
            assertEquals(expected,data.charge());
            assertEquals(expected,data.level(0));
            assertEquals(expected,data.level(1));
            assertEquals(phase,data.phase());
        }
    }

    @Test void inspectionStopsTheAutomaticCameraUntilReset() {
        var camera=new ClientReactorCharge();
        camera.orbit(0);
        float start=camera.yaw();
        assertFalse(camera.drag(50,20));
        camera.grab();
        assertTrue(camera.drag(45,-160));
        assertEquals(-42,camera.pitch());
        float angle=camera.yaw();
        assertNotEquals(start,angle);
        camera.release();
        assertFalse(camera.drag(1,1));
        camera.orbit(7000);
        assertEquals(angle,camera.yaw());
        camera.scroll(100);
        assertEquals(1.95f,camera.zoom());
        camera.scroll(-100);
        assertEquals(.78f,camera.zoom());
        camera.reset();
        camera.orbit(0);
        assertEquals(1,camera.zoom());
        assertEquals(start,camera.yaw());
    }
}
