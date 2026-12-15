package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.BitSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HubReactorShiftTest {
    @Test void fourMoscowWindowsIncludeTheOpeningButNotTheClosingTick() {
        long midnight=Instant.parse("2026-12-31T21:00:00Z").toEpochMilli();
        var season=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),"normal","expert");
        var demo=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),true,false),"normal","expert");
        String[] times={"00","06","12","18"};
        for(int i=0;i<8;i++) {
            long start=midnight+i*21_600_000L;
            var before=HubReactorShift.at(start-1);
            assertFalse(before.allows(season));
            assertTrue(before.allows(demo));
            assertEquals("Монтаж с "+times[i%4]+":00 МСК",before.status());
            var now=HubReactorShift.at(start);
            assertTrue(now.allows(season));
            assertEquals("Монтаж до "+times[i%4]+":05 МСК",now.status());
            assertEquals(300000,now.remaining());
            assertEquals(1,HubReactorShift.at(start+299999).remaining());
            var closed=HubReactorShift.at(start+300000);
            assertFalse(closed.allows(season));
            assertTrue(closed.allows(demo));
            assertFalse(closed.allows(null));
            assertFalse(HubReactorShift.at(start+600000).open());
        }
    }

    private static int flight(HubReactorConstruction.Route route, BitSet placed, int tick) {
        assertTrue(route.schedule((6000L-tick)*50));
        int before=placed.cardinality();
        for (int lane=0;lane<4;lane++) for (int index:route.take(lane)) {
            assertFalse(placed.get(index));
            placed.set(index);
        }
        assertTrue(placed.cardinality()-before<=48);
        assertTrue(route.ticks>=6 && route.ticks<=20);
        assertTrue(tick+route.ticks<6000);
        return tick+route.ticks;
    }

    @Test void fullSeasonUsesTheWholeWindowWithoutExceedingEditBudget() {
        for(int total:new int[]{1,2,29,13403,26356,26357,40000}) {
            var route=new HubReactorConstruction.Route(total,new BitSet(),BlockPos.ZERO,0,
                    i->new BlockPos(i%32,i/1024,i/32%32),false);
            var placed=new BitSet();
            route.refresh(placed,i->true);
            int ticks=0;
            while(route.hasWork()) {
                ticks=flight(route,placed,ticks);
                assertEquals((double)total*ticks/6000,placed.cardinality(),48);
            }
            assertEquals(total,placed.cardinality());
            assertTrue(ticks>=5980);
        }
    }

    private static HubReactorConstruction.Route hull(BitSet placed,int normal,int expert) {
        return hull(HubReactorShell.INDUSTRIAL,placed,normal,expert);
    }

    private static HubReactorConstruction.Route hull(HubReactorShell shell,BitSet placed,int normal,int expert) {
        var parts=shell.parts;
        var route=new HubReactorConstruction.Route(parts.size(),new BitSet(),BlockPos.ZERO,0,
                i->HubReactorWorldSite.position(BlockPos.ZERO,0,parts.get(i)),false);
        route.refresh(placed,i->parts.get(i).earned(normal,expert));
        return route;
    }

    @Test void newHullsKeepTheWholeFiveMinuteWindowAndOnlyBuildFundedBlocks() {
        for (var shell:new HubReactorShell[]{HubReactorShell.AURORA,HubReactorShell.AURORA_INDUSTRIAL}) {
            for (int progress:new int[]{1000,10000}) {
                var placed=new BitSet();
                var route=hull(shell,placed,progress,progress);
                var funded=new BitSet();
                for (int i=0;i<shell.parts.size();i++)
                    if (shell.parts.get(i).earned(progress,progress)) funded.set(i);
                int tick=0;
                while (route.hasWork()) {
                    tick=flight(route,placed,tick);
                    assertEquals((double)funded.cardinality()*tick/6000,placed.cardinality(),48);
                }
                assertTrue(tick>=5980);
                assertEquals(funded,placed);
            }
        }
    }

    @Test void tenPercentKeepsDronesFlyingForFiveMinutesEvenWithAsymmetricFunding() {
        var parts=HubReactorShell.INDUSTRIAL.parts;
        for(int expert:new int[]{1000,0}) {
            var placed=new BitSet();
            var route=hull(placed,1000,expert);
            var funded=new BitSet();
            for(int i=0;i<parts.size();i++) if(parts.get(i).earned(1000,expert)) funded.set(i);
            int tick=0;
            while(route.hasWork()) {
                int before=placed.cardinality();
                tick=flight(route,placed,tick);
                assertTrue(placed.cardinality()>before);
                assertEquals(funded.cardinality()*tick/6000.0,placed.cardinality(),12);
            }
            assertTrue(tick>=5980);
            assertEquals(funded,placed);
        }
    }

    @Test void restartsAndMidShiftDeliveriesUseOnlyTheRemainingTimeAndCells() {
        var placed=new BitSet();
        var route=hull(placed,1000,1000);
        int tick=0;
        while(tick<1200) tick=flight(route,placed,tick);
        int before=placed.cardinality();
        route=hull(placed,1000,1000);
        tick=1800; // 30 seconds unavailable
        while(tick<3000) tick=flight(route,placed,tick);
        var parts=HubReactorShell.INDUSTRIAL.parts;
        long funded=parts.stream().filter(p->p.earned(1000,1000)).count();
        assertEquals(before+(funded-before)*(tick-1800)/4200.0,placed.cardinality(),12);
        int changed=tick, initial=placed.cardinality();
        while(route.hasWork()) {
            route.refresh(placed,i->true); // Re-polling must not restart the shift.
            tick=flight(route,placed,tick);
            assertEquals(initial+(double)(parts.size()-initial)*(tick-changed)/(6000-changed),placed.cardinality(),40);
        }
        assertTrue(tick>=5980);
        assertEquals(parts.size(),placed.cardinality());
    }

    @Test void aDelayedFinalFlightCanUseTheMarginButNeverCrossClosingTime() {
        var route=new HubReactorConstruction.Route(80,new BitSet(),BlockPos.ZERO,0,
                i->new BlockPos(i%8,0,i/8),false);
        var placed=new BitSet();
        route.refresh(placed,i->true);
        int tick=flight(route,placed,5983);
        assertEquals(40,placed.cardinality());
        tick=flight(route,placed,tick+2); // 100 ms of server jitter
        assertEquals(80,placed.cardinality());
        assertTrue(tick<6000);
        assertFalse(route.schedule(300));
    }

    @Test void lastSecondDeliveryIsBoundedAndTheRestCarriesToTheNextShift() {
        var placed=new BitSet();
        var route=hull(placed,10000,10000);
        int tick=5980;
        while(6000-tick>6) tick=flight(route,placed,tick);
        assertFalse(route.schedule((6000L-tick)*50));
        assertTrue(placed.cardinality()>0 && placed.cardinality()<=3*48);
        assertTrue(route.hasWork());
        route=hull(placed,10000,10000);
        tick=0;
        while(route.hasWork()) tick=flight(route,placed,tick);
        assertTrue(tick>=5980);
        assertEquals(HubReactorShell.INDUSTRIAL.parts.size(),placed.cardinality());
    }
}
