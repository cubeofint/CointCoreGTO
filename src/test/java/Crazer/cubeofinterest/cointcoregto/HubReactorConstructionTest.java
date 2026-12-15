package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorConstruction.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorConstructionNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorConstructionTest {
    private static final BlockPos CENTER=new BlockPos(-140,-58,314);
    private static Route route(HubReactorShell shell,int turns) {
        return new Route(shell.parts.size(),new BitSet(),CENTER,turns,
                i->HubReactorWorldSite.position(CENTER,turns,shell.parts.get(i)));
    }

    @Test void allReactorHullsTakeFiveMinutesAndRotationNeverChangesWhichCellsAreOurs() {
        for (var shell:HubReactorShell.values()) {
            var routes=new Route[]{route(shell,0),route(shell,1),route(shell,2),route(shell,3)};
            var placed=new BitSet();
            for (var r:routes) r.refresh(placed,i->true);
            int[] heights=new int[4];
            int elapsed=0;
            while (routes[0].hasWork()) {
                int count=0;
                for (int lane=0;lane<4;lane++) {
                    int[] indices=routes[0].take(lane);
                    for (int rot=1;rot<4;rot++) assertArrayEquals(indices,routes[rot].take(lane));
                    for (int i:indices) {
                        var part=shell.parts.get(i);
                        assertTrue(part.y()>=heights[lane]);
                        heights[lane]=part.y();
                        assertFalse(placed.get(i));
                        placed.set(i);
                        count++;
                    }
                }
                assertTrue(count>0 && count<=48);
                elapsed+=routes[0].ticks;
                assertTrue(elapsed<=6000);
                if (elapsed==3000) assertEquals(shell.parts.size()/2,placed.cardinality(),3);
            }
            assertEquals(6000,elapsed);
            assertEquals(shell.parts.size(),placed.cardinality());
        }
    }

    @Test void unevenSupplyIdleAndRestartNeverGiveCreditOrReplayTheFoundation() {
        var shell=HubReactorShell.INDUSTRIAL;
        var r=route(shell,2);
        var owned=new BitSet();
        r.refresh(owned,i->shell.parts.get(i).earned(3700,0));
        while (r.hasWork()) for (int lane=0;lane<4;lane++)
            for (int i:r.take(lane)) owned.set(i);
        for (int i=0;i<shell.parts.size();i++) assertEquals(shell.parts.get(i).earned(3700,0),owned.get(i));
        for (int i=0;i<10000;i++) assertEquals(0,r.take(i%4).length);
        var next=route(shell,2);
        next.refresh(owned,i->true);
        int[] first=next.take(0);
        assertTrue(first.length>0 && first.length<10);
        // Simulate cancellation after the lookahead packet, then a world reload.
        var resumed=route(shell,2);
        resumed.refresh(owned,i->true);
        assertArrayEquals(first,resumed.take(0));
        Arrays.stream(first).forEach(i->assertFalse(owned.get(i)));
    }

    @Test void libraryUsesBoundedPassesAndNeverConstructsAnimatedParts() {
        var skip=new BitSet();
        for (int i=0;i<40000;i+=9) skip.set(i);
        var r=new Route(40000,skip,CENTER,0,i->CENTER.offset(i%64-32,i/4096,i/64%64-32));
        var owned=new BitSet();
        r.refresh(owned,i->true);
        int time=0;
        while (r.hasWork()) {
            int before=owned.cardinality();
            for (int lane=0;lane<4;lane++) for (int i:r.take(lane)) owned.set(i);
            assertTrue(owned.cardinality()-before<=48);
            time+=r.ticks;
        }
        assertEquals(DURATION,time);
        assertFalse(skip.intersects(owned));
        assertEquals(40000,skip.cardinality()+owned.cardinality());
    }

    @Test void packetPreservesOffsetsAndRejectsDuplicateDronesOrInvalidCells() {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var id=ResourceLocation.tryParse("xtonesreworked:azur_block_10");
            var pass=new Pass(3,id,List.of(CENTER.offset(-32,63,31),CENTER));
            var frame=new Frame(CENTER,2,10,135,13403,List.of(pass));
            frame.encode(buffer);
            assertEquals(frame,Frame.decode(buffer));
            for (var invalid:List.of(new Frame(CENTER,0,10,1,100,List.of(pass,pass)),
                    new Frame(CENTER,0,10,0,100,List.of(new Pass(1,id,List.of(CENTER.offset(0,64,0))))),
                    new Frame(CENTER,0,0,0,100,List.of()),new Frame(CENTER,0,6,101,100,List.of()))) {
                buffer.clear();
                invalid.encode(buffer);
                assertThrows(DecoderException.class,()->Frame.decode(buffer));
            }
        } finally { buffer.release(); }
    }
}
