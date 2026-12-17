package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitPower;
import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsTabs.Page.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientLogisticsStationTest {
    private static final long MORNING=Instant.parse("2026-12-17T05:30:00Z").toEpochMilli();

    private static BitSet installed(int completed) {
        var mask=new BitSet();
        var parts=HubReactorAurora.preview();
        for (int i=0;i<parts.size();i++) if (parts.get(i).threshold()<=HubReactorPhase.boundary(completed)) mask.set(i);
        return mask;
    }

    @Test void serviceMarkersPreserveTheNavigationSectorAndDockLocations() {
        assertEquals(2,ClientLogisticsStationData.sector(5));
        assertEquals(4,ClientLogisticsStationData.sector(4));
        for (int i=0;i<=9;i++) assertEquals(i,ClientLogisticsStationData.stage(ClientLogisticsStationData.sector(i)));
    }

    private static ClientLogisticsStationData report(Phase phase,BitSet mask,int normal,int expert) {
        var parts=HubReactorAurora.preview();
        var supplies=new Supplies(10,0);
        int funded=(int)parts.stream().filter(p->p.earned(normal,expert)).count();
        return ClientLogisticsStationData.read(new HubReactorBuildView(parts.hashCode(),phase,false,MORNING,
                normal,expert,funded,mask,List.of(-1,-1,-1,-1),supplies,supplies));
    }

    @Test void dispatchSlotsNeverOverlapCloseOrBackAtAnySupportedWidth() {
        for (int width=308;width<=604;width++) for (int flags=0;flags<=3;flags++) {
            var tabs=ClientLogisticsTabs.layout(width,(flags&1)!=0,(flags&2)!=0);
            assertEquals(3+Integer.bitCount(flags),tabs.size());
            int end=29;
            for (var tab:tabs) {
                assertTrue(tab.x()>=end+3);
                assertTrue(tab.contains(tab.x()));
                end=tab.x()+tab.width();
                assertFalse(tab.contains(end));
            }
            assertTrue(end<=width-32,"width "+width);
        }
        assertTrue(STATION.construction() && BUILD.construction());
        assertTrue(FREIGHT.dispatch() && ZENITH.dispatch());
        assertFalse(HISTORY.dispatch() || HISTORY.construction());
    }

    @Test void everyVisibleTagAndRowIsSelectableEvenAtThePlayerPosition() {
        for (int w:new int[]{288,395,507,584}) for (int h:new int[]{186,260,267,306}) {
            var l=new ClientLogisticsStationLayout(16,39,w,h);
            assertTrue(l.radius()>0);
            for (int i=1;i<=9;i++) {
                int px=l.markerX(i),py=l.markerY(i);
                assertEquals(i,l.hit(px,py,-1,-1));
                assertEquals(i,l.hit(l.markerX(i,px,py),l.markerY(i,px,py),px,py));
                int x=l.list()?l.right()+7:(l.cell(i-1)+l.cell(i))/2;
                int y=l.list()?l.listTop()+l.row()*(i-1)+6:l.listTop()+9;
                assertEquals(i,l.hit(x,y,-1,-1));
            }
            assertEquals(2,l.hit(l.u(97),l.v(0),-1,-1));
            assertEquals(4,l.hit(l.u(-178),l.v(0),-1,-1));
            assertEquals(0,l.hit(l.x()-1,l.y(),-1,-1));
            assertEquals(0,l.hit(l.right(),l.y()+h,-1,-1));
        }
    }

    @Test void eachTierHasItsOwnDenominatorAndIndependentDeliveries() {
        int n=HubReactorPhase.boundary(4),e=HubReactorPhase.boundary(3);
        var data=report(Phase.MATERIALS,installed(3),n,e+(n-e)/2);
        assertEquals(3,data.powered());
        assertEquals(4,data.focus());
        assertEquals(100,data.course(4).normal());
        assertTrue(data.course(4).expert()>=49 && data.course(4).expert()<=50);
        assertEquals(0,data.course(4).percent());
        assertEquals(100,data.course(3).percent());
        assertEquals(0,data.course(5).normal());
        assertEquals(HubReactorAurora.preview().size(),data.courses().stream().mapToInt(c->c.total()).sum());
    }

    @Test void missingEarlyPanelDoesNotConcealLaterInstalledParts() {
        var mask=installed(8);
        mask.clear(0);
        var data=report(Phase.WAITING,mask,10000,10000);
        assertEquals(0,data.powered());
        assertEquals(99,data.course(1).percent());
        assertEquals(100,data.course(8).percent());
        assertTrue(data.status(1,true,0).contains("12:00 МСК"));
        assertEquals("Сначала этап 1",data.status(8,true,0));
        assertEquals("Последние данные",data.status(1,false,0));
    }

    @Test void launchAndPreviewAreIndependentFromActualConstruction() {
        var mask=installed(9);
        var ready=report(Phase.ASSEMBLED,mask,10000,10000);
        assertEquals(8,ready.powered());
        assertEquals(9,ready.focus());
        assertEquals("Подготовка запуска",ready.status(9,true,0));
        var clock=new ClientHubCircuits();
        clock.receive(new HubOrbitPower(8,14000),700);
        clock.preview(0,800);
        assertEquals(0,clock.at(900).circuits());
        var ignition=report(Phase.IGNITION,mask,10000,10000);
        assertEquals(14100,ignition.lighting(clock.liveAt(800),true).launch());
        assertEquals(-1,ignition.lighting(clock.liveAt(800),false).launch());
        assertEquals(8,ignition.lighting(clock.at(800),true).circuits());
        var online=report(Phase.ONLINE,mask,10000,10000);
        assertEquals(9,online.powered());
        assertEquals(9,online.focus());
    }

    @Test void unboundOrIncompatibleSitesHaveNoInventedPowerData() {
        var zero=new Supplies(0,0);
        for (var phase:List.of(Phase.NO_SITE,Phase.INCOMPATIBLE)) {
            var view=new HubReactorBuildView(0,phase,false,MORNING,0,0,0,new BitSet(),List.of(-1,-1,-1,-1),zero,zero);
            assertNull(ClientLogisticsStationData.read(view));
        }
    }
}
