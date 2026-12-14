package Crazer.cubeofinterest.cointcoregto;

import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorSequence.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorSequenceTest {
    private static final HubReactorMotion SINGLE=new HubReactorMotion(
            List.of(new Part("Gate",-1,ZERO,ZERO,List.of(2))),List.of(),List.of(),
            List.of(new Clip("Idle",1200,true,List.of()),
                    new Clip("Open",2000,true,List.of()),
                    new Clip("Work",4000,true,List.of()),
                    new Clip("Stop",800,false,List.of())),2,80);
    private static final HubReactorMotion CHAIN=SINGLE.schedule(List.of(
            new Cue(25,0,350),new Cue(90,1,100),new Cue(90,2,500),new Cue(100,3,200)));

    @Test void previousFormatIsByteStableAndRunsOnlySelectedClip() {
        byte[] binary=HubReactorMotionCodec.encode(SINGLE);
        assertEquals(1,binary[0]);
        assertArrayEquals(binary,HubReactorMotionCodec.encode(HubReactorMotionCodec.decode(binary)));
        assertEquals(-1,phase(SINGLE,7999));
        assertEquals(0,phase(SINGLE,8000));
        assertEquals(4000,duration(SINGLE,0));
        assertEquals(2,sample(SINGLE,0,4001).clip());
        assertEquals(1,sample(SINGLE,0,4001).ms());
    }

    @Test void highestReachedGroupStartsExactlyOnThreshold() {
        assertEquals(-1,phase(CHAIN,2499));
        assertEquals(0,phase(CHAIN,2500));
        assertEquals(0,phase(CHAIN,8999));
        assertEquals(1,phase(CHAIN,9000));
        assertEquals(1,phase(CHAIN,9999));
        assertEquals(3,phase(CHAIN,10000));
        assertEquals(0,duration(CHAIN,-1));
        assertEquals(1200,duration(CHAIN,0));
        assertEquals(6500,duration(CHAIN,1));
        assertEquals(800,duration(CHAIN,3));
        assertEquals(0,sample(CHAIN,3,-80).ms());
        assertTrue(sample(CHAIN,3,800).ended());
        assertEquals(800,sample(CHAIN,3,Long.MAX_VALUE).ms());
    }

    @Test void intermediateLoopPlaysOnceThenBlendsAndRepeatsOnlyTail() {
        assertEquals(1999,sample(CHAIN,1,1999).ms());
        var start=sample(CHAIN,1,2000);
        assertEquals(1,start.from());
        assertEquals(0,start.mix());
        assertEquals(.5f,sample(CHAIN,1,2250).mix());
        assertEquals(2,sample(CHAIN,1,2250).clip());
        assertEquals(-1,sample(CHAIN,1,2500).from());
        assertEquals(0,sample(CHAIN,1,2500).ms());
        assertEquals(3999,sample(CHAIN,1,6499).ms());
        assertEquals(2500,sample(CHAIN,1,6500).cursor());
        var late=sample(CHAIN,1,2500L+4000L*1000000+321);
        assertEquals(321,late.ms());
        assertEquals(2821,late.cursor());
        assertFalse(late.ended());
    }

    @Test void editingKeepsScheduleAndDirectCutsRespectRowOrder(){
        var x=CHAIN.choose(0,50).update(new Clip("Edited",3000,false,List.of())).change(1,new Part("Other",-1,ZERO,ZERO,List.of())).without(1);
        assertEquals(CHAIN.cues(),x.cues());
        var cut=x.schedule(List.of(new Cue(0,2,0),new Cue(0,0,0)));
        assertEquals(0,phase(cut,0));
        assertEquals(2,sample(cut,0,0).clip());
        assertEquals(0,sample(cut,0,4000).clip());
        assertTrue(sample(cut,0,7000).ended());
        assertEquals(1,HubReactorMotionCodec.encode(cut.schedule(List.of()))[0]);
    }

    @Test void validatesStructuralLimitsAndCorruptData(){
        assertThrows(IllegalArgumentException.class,()->new Cue(-1,0,0));
        assertThrows(IllegalArgumentException.class,()->new Cue(101,1,0));
        assertThrows(IllegalArgumentException.class,()->new Cue(90,1,10001));
        assertThrows(IllegalArgumentException.class,()->CHAIN.schedule(List.of(new Cue(0,4,0))));
        assertThrows(IllegalArgumentException.class,()->CHAIN.schedule(List.of(new Cue(50,1,0),new Cue(49,2,0))));
        assertThrows(IllegalArgumentException.class,()->CHAIN.schedule(Collections.nCopies(33,new Cue(0,1,0))));
        assertThrows(IllegalArgumentException.class,()->sample(CHAIN,2,0));
        byte[] binary=HubReactorMotionCodec.encode(CHAIN);
        assertEquals(2,binary[0]);
        assertEquals(CHAIN,HubReactorMotionCodec.decode(binary));
        assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(Arrays.copyOf(binary,binary.length-1)));
        binary[binary.length-3]=10;
        assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(binary));
    }
}
