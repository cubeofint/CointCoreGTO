package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import java.util.zip.CRC32;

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

    @Test void orbitalViewCarriesTheActualBlocksAndCanClearThePreviousSeason() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var shell : HubReactorShell.values()) {
                var mask = new BitSet();
                mask.set(0);
                mask.set(shell.parts.size() - 1);
                var expected = new Sky(sample(shell, mask, List.of(1, 2, -1, -1)));
                buffer.clear();
                expected.encode(buffer);
                assertEquals(expected, Sky.decode(buffer));
                assertFalse(buffer.isReadable());
            }
            buffer.clear();
            new Sky(null).encode(buffer);
            assertNull(Sky.decode(buffer).view());
            buffer.clear().writeByte(1);
            assertThrows(DecoderException.class, () -> Sky.decode(buffer));
            buffer.clear().writeZero(MAX_BYTES + 1);
            assertThrows(DecoderException.class, () -> Sky.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test void orbitTracksOccupancyAndIgnitionIndependentlyOfSupplies() {
        var shell = HubReactorShell.AURORA_INDUSTRIAL;
        var mask = new BitSet();
        mask.set(1);
        var first = sample(shell, mask, IDLE);
        assertTrue(HubReactorOrbit.changed(null, first));
        var supplied = new HubReactorBuildView(shell.layout, Phase.BUILDING, false, OPEN + 300, 10000,
                10000, shell.parts.size(), mask, IDLE, NORMAL, NORMAL);
        assertFalse(HubReactorOrbit.changed(first, supplied));
        mask.clear(1);
        mask.set(3);
        assertTrue(HubReactorOrbit.changed(first, sample(shell, mask, IDLE)));
        assertTrue(HubReactorOrbit.changed(first, sample(HubReactorShell.AURORA, first.owned(), IDLE)));
        mask.set(0, shell.parts.size());
        var built = sample(shell, mask, IDLE);
        var online = new HubReactorBuildView(shell.layout, Phase.ONLINE, false, OPEN + 600, 10000,
                10000, shell.parts.size(), mask, IDLE, NORMAL, NORMAL);
        assertTrue(built.sameHull(online));
        assertTrue(HubReactorOrbit.changed(built, online));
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

    @Test void countersSpanAllPhasesAndRoundTripBeyondSignedAndUnsignedInts() {
        int cap=HubReactorRules.CAP;
        var defaults=HubReactorRules.defaults(false);
        var bills=new ArrayList<>(defaults.bills());
        var rows=new ArrayList<HubReactorMaterial>();
        for (var phase:HubReactorPhase.ALL) {
            for (int i=0;i<HubReactorMaterial.LIMIT;i++) {
                String id=i==0?phase.component:(i%2==0?"test:part_":"fluid@test:coolant_")+i;
                rows.add(new HubReactorMaterial(id,"",cap,cap,1,phase.ordinal(),phase.ordinal()));
            }
        }
        bills.set(0,rows);
        var plan=new HubReactorPlan(HubReactorPlan.Site.gui(UUID.randomUUID(),false,false),"normal","expert",
                new HubReactorRules(defaults.values(),bills,true),null);
        for (int i=0;i<rows.size();i++) plan.credit("normal",i,cap);
        var normal=Supplies.from(plan,0);
        assertEquals(new Supplies(2_700_000_000L,2_700_000_000L),normal);
        assertEquals(new Supplies(0,0),Supplies.from(plan,1));
        long limit=(long)HubReactorMaterial.TOTAL_LIMIT*cap;
        assertThrows(IllegalArgumentException.class,()->new Supplies(limit,1));
        assertThrows(IllegalArgumentException.class,()->new Supplies(Long.MAX_VALUE,Long.MAX_VALUE));
        var view=new HubReactorBuildView(HubReactorShell.INDUSTRIAL.layout,Phase.BUILDING,false,OPEN,
                10000,9999,100,BitSet.valueOf(new long[]{9}),IDLE,normal,new Supplies(7,limit-7));
        var raw=encode(view);
        assertEquals(2,raw[0]);
        assertEquals(view,decode(raw));
        assertThrows(IllegalArgumentException.class,()->decode(java.util.Arrays.copyOf(raw,MAX_HEADER_BYTES-1)));
        var first=sample(HubReactorShell.INDUSTRIAL,new BitSet(),IDLE);
        var frames=List.of(first,HubReactorReplay.timed(view,OPEN+500,false),HubReactorReplay.timed(first,OPEN+900,true));
        var tape=new HubReactorReplay(OPEN,1000,frames);
        assertEquals(frames,HubReactorReplay.decode(tape.encode()).frames());
        var update=new Update(UUID.randomUUID(),true,new Sample(view,100));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            update.encode(b);
            assertEquals(update,Update.decode(b));
        } finally { b.release(); }
    }

    @Test void legacyBuildAndReplayHeadersKeepTheOriginalMaskOffsets() {
        var shell=HubReactorShell.INDUSTRIAL;
        var expected=sample(shell,BitSet.valueOf(new long[]{5}),IDLE);
        var legacy=ByteBuffer.allocate(45+1).put((byte)1).putInt(shell.layout)
                .put((byte)Phase.BUILDING.ordinal()).put((byte)0).putLong(OPEN)
                .putShort((short)10000).putShort((short)8300).putShort((short)shell.parts.size())
                .putLong(0).putInt(10).putInt(32_000).putInt(5).putInt(0).put((byte)5).array();
        assertEquals(expected,decode(legacy));
        assertArrayEquals(legacy,encode(expected));
        var tape=ByteBuffer.allocate(18+45+6+4).putInt(0x52504c01).putLong(OPEN).putInt(1000).putShort((short)1);
        tape.put(legacy,0,45).putShort((short)2).putShort((short)0).putShort((short)2);
        var crc=new CRC32();
        crc.update(tape.array(),0,tape.position());
        tape.putInt((int)crc.getValue());
        var restored=HubReactorReplay.decode(tape.array());
        assertEquals(expected,restored.at(0));
        assertEquals(expected,HubReactorReplay.decode(restored.encode()).at(0));
    }
}
