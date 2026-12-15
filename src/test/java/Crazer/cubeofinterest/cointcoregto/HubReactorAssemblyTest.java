package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreight.Anchor;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorAssemblyTest {
    private final BlockPos base=new BlockPos(-353,-59,486);
    private final HubReactorAssembly assembly=new HubReactorAssembly();

    private static BitSet mask(int size) {
        var m=new BitSet();
        m.set(0,size);
        return m;
    }

    @Test void bothLanesReachTheFrontOfEveryRotatedHull() {
        for (var shell:HubReactorShell.values()) for (int turns=0;turns<4;turns++) {
            var anchor=Anchor.front(base,turns,shell.radius);
            int rotation=turns;
            for (int side=0;side<2;side++) {
                var target=assembly.select(0,anchor,side,base.offset(-shell.radius,0,-shell.radius),
                        base.offset(shell.radius,shell.height-1,shell.radius),
                        mask(shell.parts.size()),i->HubReactorWorldSite.position(base,rotation,shell.parts.get(i)),f->true);
                assertNotNull(target);
                assertTrue(target.getY()>=base.getY()+30);
                int lane=side;
                assertTrue(shell.parts.stream().anyMatch(part->part.side()==lane && part.z()>=shell.radius-12 &&
                        target.equals(HubReactorWorldSite.position(base,rotation,part))));
            }
        }
    }

    @Test void evenBlueprintSpansUseTheActualRotatedFront() {
        var layout=new HubReactorTemplate.Layout(20,35,16);
        for (int turns=0;turns<4;turns++) {
            int depth=turns==0 || turns==3 ? 7 : 8;
            var anchor=Anchor.front(base,turns,depth);
            var left=layout.position(base,turns,(20*32+2)*16+15);
            var right=layout.position(base,turns,(20*32+18)*16+15);
            var blocks=List.of(left,right);
            for (int side=0;side<2;side++)
                assertEquals(blocks.get(side),assembly.select(0,anchor,side,layout.min(base,turns),layout.max(base,turns),
                        mask(2),blocks::get,face->face.inset()==0));
        }
    }

    @Test void recentWorkWinsOnlyWhileOwnedAndExposed() {
        var anchor=Anchor.front(base,0,15);
        var high=base.offset(8,33,14);
        var low=base.offset(8,1,12);
        var blocks=List.of(high,low,low.north(),base.offset(8,35,14));
        var owned=mask(3);
        var min=base.offset(-15,0,-15);
        var max=base.offset(15,39,15);
        assembly.mark(2,499);
        assertEquals(high,assembly.select(500,anchor,1,min,max,owned,blocks::get,f->true));
        assembly.mark(1,501);
        assertEquals(low,assembly.select(1001,anchor,1,min,max,owned,blocks::get,f->true));
        assertEquals(high,assembly.select(1001,anchor,1,min,max,owned,blocks::get,f->f.index()!=1));
        assertEquals(high,assembly.select(1500,anchor,1,min,max,owned,blocks::get,f->true));
        owned.clear();
        assertNull(assembly.select(1600,anchor,1,min,max,owned,blocks::get,f->fail()));
    }

    @Test void outOfBoundsCellsAndRecessedBackWallsNeverReachTheChunkProbe() {
        var dock=new Anchor(base,0);
        var cells=List.of(base.offset(1,10,-16),base.offset(37,10,-16),base.offset(8,-1,-16),
                base.offset(8,64,-16),base.offset(8,10,-14),base.offset(8,10,-28),base.offset(-8,10,-16));
        assertNull(assembly.select(0,dock,1,base.offset(-40,-1,-30),base.offset(40,64,-15),
                mask(cells.size()),cells::get,f->fail("outside the reachable half")));
        var distant=base.offset(36,63,-78);
        assertEquals(distant,assembly.select(0,dock,1,distant,distant,mask(1),i->distant,f->true));
        assertNull(assembly.select(0,dock,1,distant.north(),distant.north(),mask(1),i->distant.north(),f->fail()));
    }

    @Test void bothWorldProbesAndParticleRateStayBounded() {
        int flashes=0;
        for (int tick=1;tick<=40;tick++) for (int i=0;i<48;i++)
            if (assembly.mark(i,tick)) flashes++;
        assertEquals(10,flashes);
        var checks=new AtomicInteger();
        assertNull(assembly.select(40,new Anchor(base,0),1,base.offset(2,0,-15),base.offset(36,63,-15),
                mask(35*64),i->base.offset(2+i%35,i/35,-15),f->{ checks.incrementAndGet();return false; }));
        assertEquals(24,checks.get());
    }
}
