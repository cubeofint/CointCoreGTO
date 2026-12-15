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

    @Test void fullSeasonHasTimeForIgnitionWithoutExceedingEditBudget() {
        for(int total:new int[]{13403,23760,23761,26400,40000}) {
            var route=new HubReactorConstruction.Route(total,new BitSet(),BlockPos.ZERO,0,
                    i->new BlockPos(i%32,i/1024,i/32%32),false);
            var placed=new BitSet();
            route.refresh(placed,i->true);
            int ticks=0;
            while(route.hasWork()) {
                int edits=0;
                for(int lane=0;lane<4;lane++) for(int index:route.take(lane)) {
                    assertFalse(placed.get(index));
                    placed.set(index);
                    edits++;
                }
                assertTrue(edits>0 && edits<=48);
                ticks+=route.ticks;
            }
            assertEquals(total,placed.cardinality());
            assertEquals(HubReactorConstruction.SHIFT_WORK,ticks);
            assertTrue(ticks*50+HubReactorLaunch.SYNC_LEAD+HubReactorLaunch.DURATION<300000);
        }
    }
}
