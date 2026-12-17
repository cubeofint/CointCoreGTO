package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArrival;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Mode;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubBoardData.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubBoardDataTest {
    private static final long MIDNIGHT=Instant.parse("2026-12-16T21:00:00Z").toEpochMilli();

    @Test void allFourMoscowBoundariesAdvanceToTheNextRestart() {
        for (int i=0;i<=4;i++) {
            long slot=MIDNIGHT+i*21_600_000L;
            assertEquals(1,untilRestart(slot-1));
            assertEquals("00:00:01",duration(untilRestart(slot-1)));
            assertEquals("06:00:00",duration(untilRestart(slot)));
            assertEquals("05:59:59",duration(untilRestart(slot+1000)));
        }
        var sample=new Feed(Population.UNKNOWN,Population.UNKNOWN,
                new HubArrival(MIDNIGHT-1000,0,0,false,HubArrival.Gate.UNKNOWN,0),400);
        assertEquals("Рестарт в 00:00",live(sample,400,-1,Cargo.NONE,Cargo.NONE).restartAt());
        assertEquals("Рестарт в 06:00",live(sample,1400,-1,Cargo.NONE,Cargo.NONE).restartAt());
        assertEquals("00:00:00 МСК",live(sample,1400,-1,Cargo.NONE,Cargo.NONE).clock());
    }

    @Test void tabCountsIgnoreTheLobbyAndExpireWithTheHeartbeat() {
        var row=new HubRoster.Row(UUID.randomUUID(),"guest","guest",0,10);
        var hub=new HubRoster.Node("gto-hub","Expert",true,50,List.of(row));
        var n=new HubRoster.Node("gto-normal-test","N",false,75,List.of());
        var e=new HubRoster.Node("gto-expert-test","E",false,40,List.of(row));
        var feed=Feed.read(new HubRoster(List.of(e,hub,n)),100);
        var f=live(feed,100,0,Cargo.NONE,Cargo.NONE);
        assertEquals("0 / 75",f.normal().label());
        assertEquals("1 / 40",f.expert().label());
        assertEquals("—",f.restart());
        assertFalse(f.demo());
        var stale=live(feed,100+STALE,0,Cargo.NONE,Cargo.NONE);
        assertEquals("Нет связи",stale.expert().label());
        assertEquals("Нет связи",stale.normal().label());
    }

    @Test void onlyAnAuthoritativeGateWindowCanOpenOrShowATimer() {
        for (var state:HubArrival.Gate.values()) {
            var feed=new Feed(Population.UNKNOWN,Population.UNKNOWN,
                    new HubArrival(MIDNIGHT,5,85,false,state,4500),300);
            var active=live(feed,800,0,Cargo.NONE,Cargo.NONE);
            boolean timed=switch (state) { case OPEN,NEXT,CHARGING -> true; default -> false; };
            assertEquals(timed?"00:00:04":"",active.timer());
            assertEquals(state==HubArrival.Gate.OPEN,active.open());
            var expired=live(feed,4800,0,Cargo.NONE,Cargo.NONE);
            assertEquals("",expired.timer());
            assertFalse(expired.open());
        }
    }

    @Test void fourPercentNeverBlocksRealFreightOrTheUmbraWindow() {
        var feed=new Feed(Population.UNKNOWN,Population.UNKNOWN,
                new HubArrival(MIDNIGHT,5,85,false,HubArrival.Gate.OPEN,4500),300);
        var arriving=new Cargo("Ферма",100,Mode.LIVE);
        var f=live(feed,500,0,arriving,Cargo.NONE);
        assertEquals(0,f.installed());
        assertEquals("Резерв 4%",Crazer.cubeofinterest.cointcoregto.HubStationSystems.system(f.installed()));
        assertTrue(f.left().moving(500));
        assertTrue(f.open());
        assertEquals(85,f.percent());
        var preview=f.previewPower(9);
        assertTrue(preview.demo());
        assertEquals(f.stage(),preview.stage());
        assertEquals(f.left(),preview.left());
        assertEquals(0,f.installed());
    }

    @Test void theReactorAwaitsThePhysicalPowerSignal() {
        var feed=new Feed(Population.UNKNOWN,Population.UNKNOWN,
                new HubArrival(MIDNIGHT,9,100,false,HubArrival.Gate.INACTIVE,0),50);
        assertEquals("Материалы собраны",live(feed,70,8,Cargo.NONE,Cargo.NONE).stage());
        assertEquals("Реактор запущен",live(feed,70,9,Cargo.NONE,Cargo.NONE).stage());
    }

    @Test void independentFreightLanesAndLocalPreview() {
        var arrival=new Cargo("1 × Груз",1000,Mode.LIVE);
        assertFalse(arrival.moving(999));
        assertEquals("Прибытие",arrival.label(1000));
        assertEquals("Прибытие",arrival.label(30999));
        assertEquals("Стыковка",arrival.label(31000));
        assertEquals("Разгрузка",arrival.label(36000));
        assertEquals("Приём груза",arrival.label(44000));
        assertEquals(1,arrival.position(44000));
        assertFalse(arrival.moving(46000));
        assertEquals("Док свободен",arrival.label(46000));
        assertEquals("Повтор рейса",new Cargo("1 × Груз",1000,Mode.REPLAY).label(45000));
        assertEquals("Нет сигнала",Cargo.NONE.label(21000));
        var f=demo(0,1500);
        assertTrue(f.demo() && f.left().moving(1500));
        assertFalse(f.right().moving(1500));
        assertTrue(demo(0,9050).open());
        assertFalse(live(null,9050,-1,Cargo.NONE,Cargo.NONE).open());
    }
}
