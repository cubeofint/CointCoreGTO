package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorReplayNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorReplayTest {
    private static final long OPEN=Instant.parse("2026-12-15T03:00:00Z").toEpochMilli();
    private static final UUID RUN=UUID.randomUUID();
    private static HubReactorBuildView frame(int ms,int count,boolean demo,int target) {
        var mask=new BitSet();
        mask.set(0,count);
        var shell=HubReactorShell.INDUSTRIAL;
        return new HubReactorBuildView(shell.layout,target<0?Phase.PAUSED:Phase.BUILDING,demo,OPEN+ms,1000,1000,
                2119,mask,List.of(target,-1,-1,-1),new Supplies(30,1250),new Supplies(0,23));
    }

    private static void sample(HubReactorReplayRecorder r,int ms,int count,boolean demo,int target) {
        r.sample(RUN,HubReactorShift.at(OPEN+ms),frame(ms,count,demo,target));
    }

    private static HubReactorReplayRecorder restart(HubReactorReplayRecorder r) {
        var saved=new CompoundTag();
        r.save(saved);
        var copy=new HubReactorReplayRecorder();
        copy.load(saved);
        return copy;
    }

    @Test void sparseSeeksRetainHolesPausesAndLaneTimings() {
        var views=List.of(frame(0,0,false,12),frame(300,4,false,12),frame(500,3,false,-1),frame(750,7,false,19));
        var clip=decode(new HubReactorReplay(OPEN,1000,views).encode());
        assertEquals(views,clip.frames());
        assertEquals(0,clip.targetStart(0,310));
        assertEquals(500,clip.targetEnd(0,310));
        assertEquals(750,clip.targetStart(0,999));
        assertEquals(1000,clip.targetEnd(0,999));
        assertEquals(views.get(3),clip.at(5000));
        assertEquals(3,clip.at(510).built());
        assertEquals(IDLE,clip.at(730).targets());
        assertEquals(4,clip.at(499).built());
        assertEquals(0,clip.at(-1).built());
        assertThrows(UnsupportedOperationException.class,()->clip.frames().clear());
    }

    @Test void detectsCorruptTapesAndInvalidTimeOrMode() {
        var initial=frame(0,0,false,0);
        var bytes=new HubReactorReplay(OPEN,100,List.of(initial)).encode();
        bytes[25]^=1;
        assertThrows(IllegalArgumentException.class,()->decode(bytes));
        assertThrows(IllegalArgumentException.class,()->decode(new byte[MAX_BYTES+1]));
        assertThrows(IllegalArgumentException.class,()->new HubReactorReplay(OPEN,600,List.of(initial,initial)));
        assertThrows(IllegalArgumentException.class,()->new HubReactorReplay(OPEN,600,List.of(initial,frame(599,1,true,1))));
        assertThrows(IllegalArgumentException.class,()->new HubReactorReplay(OPEN,600,List.of(initial,frame(601,8,false,8))));
    }

    @Test void shiftCheckpointSurvivesDowntimeAndClosingTickIncludesFinalLanding() {
        var r=new HubReactorReplayRecorder();
        sample(r,0,0,false,6);
        sample(r,500,6,false,29);
        r.sample(null,HubReactorShift.at(OPEN+2000),null);
        r=restart(r);
        sample(r,88000,6,false,29);
        sample(r,299850,2114,false,2118);
        sample(r,300000,2119,false,-1);
        var pending=restart(r).pending();
        assertEquals(RUN,pending.run());
        var clip=pending.clip();
        assertEquals(0,clip.summary().before());
        assertEquals(6,clip.at(45000).built());
        assertEquals(IDLE,clip.at(45000).targets());
        assertEquals(2119,clip.at(MAX_MS).built());
        assertEquals(MAX_MS,clip.summary().duration());
        assertTrue(HubReactorReplayService.recent(clip.summary(),OPEN+300001));
        assertFalse(HubReactorReplayService.recent(clip.summary(),OPEN+1_200_000));
    }

    @Test void rebindInSameWindowUsesNewKeyAndOriginalShiftBoundary() {
        var r=new HubReactorReplayRecorder();
        sample(r,0,0,false,0);
        sample(r,500,6,false,-1);
        var missing=new HubReactorBuildView(0,Phase.NO_SITE,false,OPEN+1000,1000,1000,0,new BitSet(),IDLE,
                new Supplies(10,0),new Supplies(10,0));
        r.sample(RUN,HubReactorShift.at(OPEN+1000),missing);
        assertEquals(OPEN,r.pending().clip().summary().start());
        r.saved(r.pending());
        r=restart(r);
        sample(r,6000,0,false,22);
        sample(r,7000,10,false,33);
        sample(r,300000,17,false,-1);
        assertEquals(OPEN+6000,r.pending().clip().summary().start());
        assertEquals(294000,r.pending().clip().summary().duration());
        assertEquals(17,r.pending().clip().summary().after());
    }

    @Test void demoEndsAfterIdleAndOnlyPublishesActualGrowth() {
        var r=new HubReactorReplayRecorder();
        sample(r,710000,5,true,20);
        sample(r,714000,5,true,-1);
        assertNull(r.pending());
        sample(r,720000,5,true,20);
        sample(r,720400,12,true,-1);
        sample(r,724000,12,true,-1);
        var s=r.pending().clip().summary();
        assertTrue(s.demo());
        assertEquals(4000,s.duration());
        assertEquals(7,s.after()-s.before());
    }

    @Test void networkResponsePreservesOnlyRequestedShift() {
        var token=UUID.randomUUID();
        var tape=new HubReactorReplay(OPEN,MAX_MS,List.of(frame(0,0,false,5),frame(1000,15,false,-1)));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (long key:new long[]{Long.MIN_VALUE,-OPEN,0,OPEN,Long.MAX_VALUE}) {
                b.clear();
                var q=new Query(token,7,key);
                q.encode(b);
                assertEquals(q,Query.decode(b));
            }
            b.clear();
            new Reply(token,3,List.of(tape.summary()),new byte[0],false).encode(b);
            assertEquals(tape.summary(),Reply.decode(b).shifts().get(0));
            b.clear();
            new Reply(token,4,List.of(),tape.encode(),false).encode(b);
            var r=Reply.decode(b);
            assertEquals(token,r.window());
            assertEquals(4,r.serial());
            assertEquals(tape.frames(),decode(r.tape()).frames());
            b.clear();
            new Reply(token,4,List.of(),tape.encode(),false).encode(b);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->Reply.decode(b));
        } finally { b.release(); }
    }

    @Test void fullFiveMinutesFitInOnePacket() {
        var frames=new ArrayList<HubReactorBuildView>();
        for (int i=0;i<=1500;i++) frames.add(frame(200*i,8*i,false,i==1500?-1:8*i));
        var clip=new HubReactorReplay(OPEN,MAX_MS,frames);
        byte[] raw=clip.encode();
        assertTrue(raw.length<100_000);
        assertEquals(frames,decode(raw).frames());
    }

    @Test void completeAuroraReplayRetainsEveryCellAndLayoutIncludingTheLastIndex() {
        var hull=HubReactorShell.AURORA_INDUSTRIAL;
        var frames=new ArrayList<HubReactorBuildView>();
        var mask=new BitSet();
        int total=hull.parts.size();
        for (int i=0;i<=1500;i++) {
            int count=i*total/1500;
            mask.set(0,count);
            frames.add(new HubReactorBuildView(hull.layout,i==1500?Phase.ASSEMBLED:Phase.BUILDING,
                    false,OPEN+200L*i,10000,10000,total,mask,
                    i==1500?IDLE:List.of(count,-1,-1,-1),new Supplies(10,0),new Supplies(5,0)));
        }
        var clip=new HubReactorReplay(OPEN,MAX_MS,frames);
        var raw=clip.encode();
        assertTrue(raw.length<=MAX_BYTES);
        var restored=decode(raw);
        assertEquals(frames,restored.frames());
        assertEquals(total,restored.at(MAX_MS).built());
        assertEquals(60,restored.at(MAX_MS).height());
    }
}
