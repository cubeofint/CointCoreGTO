package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildStore.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorBuildViewTest {
    private static final long OPEN=Instant.parse("2026-12-15T03:00:00Z").toEpochMilli();
    private static final Supplies NORMAL=new Supplies(10,32_000), EXPERT=new Supplies(5,0);

    private static HubReactorBuildView sample(HubReactorShell hull,BitSet mask,List<Integer> goals) {
        return new HubReactorBuildView(hull.layout,Phase.BUILDING,false,OPEN,10000,8300,hull.parts.size(),
                mask,goals,NORMAL,EXPERT);
    }

    @Test void allLayoutsPreserveExactNoncontiguousIndicesAndFreezeMutableInputs() {
        for (var hull:HubReactorShell.values()) {
            var mask=new BitSet();
            for (int i=0;i<hull.parts.size();i+=2) mask.set(i);
            var positions=new ArrayList<>(List.of(1,3,-1,7));
            var original=sample(hull,mask,positions);
            var raw=encode(original);
            mask.clear();
            positions.clear();
            original.owned().clear();
            var restored=decode(raw);
            assertEquals(original,restored);
            assertEquals(List.of(1,3,-1,7),restored.targets());
            assertEquals((hull.parts.size()+1)/2,restored.built());
            assertSame(hull.parts,restored.parts());
            assertEquals(hull.radius,restored.radius());
            assertEquals(hull.height,restored.height());
            assertEquals(hull.coreY,restored.coreY());
            assertEquals(HEADER_BYTES+restored.owned().toByteArray().length,raw.length);
            assertTrue(raw.length<=MAX_BYTES);
        }
    }

    @Test void invalidHullDuplicateTargetsAndExistingBlocksCannotBeShownAsNewFlights() {
        var hull=HubReactorShell.INDUSTRIAL;
        var mask=new BitSet();
        mask.set(0);
        assertThrows(IllegalArgumentException.class,()->sample(hull,mask,List.of(0,-1,-1,-1)));
        assertThrows(IllegalArgumentException.class,()->sample(hull,mask,List.of(1,-1,1,-1)));
        assertThrows(IllegalArgumentException.class,()->sample(hull,mask,List.of(hull.parts.size(),-1,-1,-1)));
        assertThrows(IllegalArgumentException.class,()->sample(hull,mask,List.of(-1,-1)));
        var raw=encode(sample(hull,mask,IDLE));
        raw[1]^=1;
        assertThrows(IllegalArgumentException.class,()->decode(raw));
        mask.set(hull.parts.size());
        assertThrows(IllegalArgumentException.class,()->sample(hull,mask,IDLE));
        assertThrows(IllegalArgumentException.class,()->decode(new byte[MAX_BYTES+1]));
        assertThrows(IllegalArgumentException.class,()->decode(new byte[0]));
    }

    @Test void timerTracksTheHubEvenIfLocalTimezoneOrClockDiffers() {
        var frame=sample(HubReactorShell.CLASSIC,new BitSet(),IDLE);
        assertTrue(frame.inShift(299999));
        assertEquals(1,frame.untilBoundary(299999));
        assertFalse(frame.inShift(300000));
        assertEquals(21_300_000,frame.untilBoundary(300000));
        assertEquals("12:00 МСК",frame.nextShift(300000));
        var demo=new HubReactorBuildView(0,Phase.NO_SITE,true,OPEN,0,0,0,new BitSet(),IDLE,NORMAL,EXPERT);
        assertTrue(demo.inShift(300000));
        assertTrue(demo.parts().isEmpty());
        assertEquals(24,demo.radius());
        assertEquals(60,demo.height());
        assertEquals(29,demo.coreY());
    }

    @Test void updatesAndRequestsRetainWindowAndHubFlagAndRejectStaleOrTrailingBytes() {
        var token=UUID.randomUUID();
        var view=sample(HubReactorShell.INDUSTRIAL,new BitSet(),List.of(3,4,5,6));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var u:List.of(new Update(token,false,new Sample(view,470)),new Update(token,true,null))) {
                b.clear();
                u.encode(b);
                assertEquals(u,Update.decode(b));
                b.readerIndex(0);
                b.writeByte(0);
                assertThrows(DecoderException.class,()->Update.decode(b));
            }
            b.clear();
            new Update(token,false,new Sample(view,TTL_MS)).encode(b);
            assertThrows(DecoderException.class,()->Update.decode(b));
            b.clear();
            new Watch(token).encode(b);
            assertEquals(new Watch(token),Watch.decode(b));
            b.readerIndex(0);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->Watch.decode(b));
        } finally { b.release(); }
    }

    @Test void resourceCountersSeparateFluidsAndOnlyTrackTheReactorBill() {
        var defaults=HubReactorRules.defaults(false);
        var bills=new ArrayList<>(defaults.bills());
        bills.set(0,List.of(new HubReactorMaterial("minecraft:iron_ingot","",16,16),
                new HubReactorMaterial("fluid@minecraft:water","",40000,40000)));
        var plan=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),"normal","expert",
                new HubReactorRules(defaults.values(),bills),null);
        plan.credit("normal",0,10);
        plan.credit("normal",1,32000);
        plan.credit("expert",0,5);
        assertEquals(NORMAL,Supplies.from(plan,0));
        assertEquals(EXPERT,Supplies.from(plan,1));
    }
}
