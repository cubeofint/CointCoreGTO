package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchiveTerminal;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubGuidance.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.Target.*;
import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubRouteTest {
    private static final Probe OPEN=(x,z)->Tile.CLEAR;

    @Test void archiveKeepsTheMainAisleAndBothLiftRoutesClearFromSpawn() {
        assertTrue(HubArchiveTerminal.obstructs(-4,139));
        assertFalse(walkable(cell(-4,139)));
        for (int z=136;z<=145;z++) assertTrue(walkable(cell(0,z)));
        var graph=new ClientHubRoute();
        for (var destination:new Target[]{NORMAL,EXPERT,HELIOS,REACTOR}) {
            var path=graph.find(cell(0,145),destination);
            assertNotNull(path,destination.title);
            for (int i=0;i<=path.last();i++)
                assertFalse(HubArchiveTerminal.obstructs(path.x(i),path.z(i)));
        }
    }

    @Test void allDestinationsUseConnectedDeckAndStayOutOfBoardingZones() {
        var graph=new ClientHubRoute();
        for (int id=1;id<=9;id++) assertFalse(Target.choices(id).isEmpty());
        for (Target t:Target.values()) {
            assertEquals(t.sector,ClientHubCircuits.sector(t.x,t.z));
            var p=graph.find(cell(0,136),t);
            assertNotNull(p,t.title);
            assertEquals(cell(0,136),p.cell(0));
            assertEquals(cell(t.x,t.z),p.cell(p.last()));
            for (int i=1;i<=p.last();i++) {
                int x=p.x(i),z=p.z(i);
                assertTrue(walkable(p.cell(i)));
                assertTrue(abs(x)>24 || abs(z)>24);
                assertTrue(x<164 || x>188 || abs(z)>17);
                assertTrue(hypot(abs(x)-24,z-116)>4);
                assertTrue(walkable(cell(x,p.z(i-1))));
                assertTrue(walkable(cell(p.x(i-1),z)));
                assertTrue(p.at(i)>p.at(i-1));
                assertTrue(p.at(i)-p.at(i-1)<1.415);
            }
        }
        assertNull(graph.find(cell(0,0),REACTOR));
        assertNull(graph.find(cell(-24,116),NORMAL));
        assertNull(graph.find(cell(251,10),GATE));
        assertEquals(-1,cell(Integer.MIN_VALUE,0));
    }

    @Test void noTrailIntoUnloadedChunksEvenOnDiagonals() {
        var guide=new ClientHubGuidance(EXPERT);
        assertEquals(Status.WAIT,guide.update(0,136,0,(x,z)->x==1 && z==136?Tile.UNKNOWN:Tile.CLEAR));
        assertEquals(0,guide.end());
        assertEquals(Status.READY,guide.update(0,136,0,(x,z)->x>=5?Tile.UNKNOWN:Tile.CLEAR));
        assertEquals(4,guide.path().x(guide.end()));
        assertEquals(Status.READY,guide.update(0,136,0,OPEN));
        assertEquals(guide.path().last(),guide.end());
    }

    @Test void detoursAroundNewWallsAndReturnsAfterTheGoalReopens() {
        var guide=new ClientHubGuidance(REACTOR);
        Probe wall=(x,z)->abs(x)<=1 && z==130?Tile.BLOCKED:Tile.CLEAR;
        assertEquals(Status.DETOUR,guide.update(0,136,0,wall));
        assertNull(guide.path());
        assertEquals(Status.READY,guide.update(0,136,0,wall));
        assertTrue(guide.remaining()>104);
        var p=guide.path();
        for (int i=1;i<=p.last();i++) {
            assertEquals(Tile.CLEAR,wall.check(p.x(i),p.z(i)));
            assertEquals(Tile.CLEAR,wall.check(p.x(i-1),p.z(i)));
            assertEquals(Tile.CLEAR,wall.check(p.x(i),p.z(i-1)));
        }
        assertEquals(Status.DETOUR,guide.update(0,39,0,(x,z)->z==32?Tile.BLOCKED:Tile.CLEAR));
        assertEquals(Status.DETOUR,guide.update(0,39,0,OPEN));
        for (int i=0;i<15;i++) guide.update(0,39,0,OPEN);
        assertEquals(Status.READY,guide.status());
    }

    @Test void followsPlayerReusesPathAndStopsAtDestination() {
        var g=new ClientHubGuidance(REACTOR);
        assertEquals(Status.READY,g.update(0,136,0,OPEN));
        assertEquals(104,g.remaining());
        var path=g.path();
        assertEquals(40,g.end());
        assertEquals(Status.READY,g.update(0,130,1.25,OPEN));
        assertSame(path,g.path());
        assertEquals(98,g.remaining());
        assertEquals(Status.READY,g.update(2,130,0,OPEN));
        assertNotSame(path,g.path());
        assertEquals(cell(2,130),g.path().cell(0));
        assertEquals(Status.OFF_DECK,g.update(2,130,-2,OPEN));
        assertNull(g.path());
        assertEquals(Status.READY,g.update(0,34,0,OPEN));
        assertEquals(Status.ARRIVED,g.update(0,33,0,OPEN));
        assertEquals(Status.ARRIVED,g.update(0,32,0,OPEN));
        assertEquals(Status.OFF_DECK,g.update(0,32,5,OPEN));
    }

    @Test void quadsAreFiniteBoundedAndAnimated() {
        var g=new ClientHubGuidance(EXPERT);
        g.update(0,136,0,OPEN);
        int[] counts=new int[2];
        double[] sums=new double[2];
        for (int t=0;t<2;t++) {
            int frame=t;
            ClientHubTrail.draw(g.path(),0,g.end(),EXPERT.color,t,(x,y,z,c)->{
                assertTrue(x>=-1 && x<=26 && z>=120 && z<=137);
                assertTrue(y>0 && y<2);
                counts[frame]++;
                sums[frame]+=x+y+z;
            });
            assertEquals(0,counts[t]%4);
            assertTrue(counts[t]>100 && counts[t]<5000);
        }
        assertNotEquals(sums[0],sums[1]);
    }

    @Test void mapControlRowIsSeparateFromAllNineSectorsOnlyOnStation() {
        for (int w:new int[]{288,395,507,584}) for (int h:new int[]{186,260,267,306}) {
            var l=new ClientLogisticsStationLayout(16,39,w,h,true);
            for (int id=1;id<=9;id++) {
                int x=l.markerX(id),y=l.markerY(id);
                assertEquals(id,l.hit(x,y,-1,-1));
                assertEquals(id,l.hit(l.markerX(id,x,y),l.markerY(id,x,y),x,y));
                assertTrue(y+7<l.navTop());
            }
            assertEquals(0,l.hit(l.cx(),l.navTop()+10,-1,-1));
            assertEquals(2,l.navHit(l.cx(),l.navTop(),true));
            assertEquals(-1,l.navHit(l.x()+5,l.navTop(),true));
            assertEquals(1,l.navHit(l.right()-12,l.navTop(),true));
            assertEquals(0,l.navHit(l.right(),l.navTop(),true));
            assertEquals(0,new ClientLogisticsStationLayout(16,39,w,h).navHit(l.cx(),l.navTop(),true));
        }
    }
}
