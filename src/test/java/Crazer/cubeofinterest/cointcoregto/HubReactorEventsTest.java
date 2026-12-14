package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorEvents.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Cue;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorEventsTest {
    private static Mark tone(int time,int part) {
        return new Mark(time,part,ZERO,Style.SOUND,"minecraft:block.beacon.activate",0,0,0,40,.75f);
    }
    private static final Clip OPEN=new Clip("Open",1000,true,List.of(),List.of(tone(1000,1),tone(0,0)));
    private static final Clip IDLE=new Clip("Idle",1500,true,List.of(),List.of(tone(0,2),tone(750,0)));
    private static final HubReactorMotion MODEL=new HubReactorMotion(
            List.of(new Part("Base",-1,ZERO,ZERO,List.of()),new Part("Rotor",0,ZERO,ZERO,List.of()),
                    new Part("Coil",0,ONE,ZERO,List.of())),List.of(),List.of(),List.of(OPEN,IDLE),0,80);
    private static final HubReactorMotion STEPS=MODEL.schedule(List.of(new Cue(50,0,0),new Cue(50,1,350),new Cue(100,0,0)));

    @Test void v3WithAndWithoutSequenceReadsEveryStyleAndRejectsBadFrames() {
        for(var scene:List.of(MODEL,STEPS)){
            Clip clip=launch(new Clip("Launch",3200,false,List.of()),1);
            clip=clip.event(null,new Mark(2400,2,ONE,Style.STREAM,"",0xffffff,3000,6,40,1));
            var m=scene.update(clip);
            byte[] data=HubReactorMotionCodec.encode(m);
            assertEquals(3,data[0]);
            assertEquals(m,HubReactorMotionCodec.decode(data));
            assertArrayEquals(data,HubReactorMotionCodec.encode(HubReactorMotionCodec.decode(data)));
            assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(Arrays.copyOf(data,data.length-1)));
            assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(Arrays.copyOf(data,data.length+1)));
        }
    }

    @Test void editsValidateDataAndPreserveAttachments(){
        var clip=OPEN.key(2,Track.POSITION,300,ONE,Ease.LINEAR);
        assertEquals(OPEN.events(),clip.events());
        var after=MODEL.update(clip).without(1);
        assertEquals(List.of(tone(0,0)),after.clip().events());
        assertEquals(List.of(tone(0,1),tone(750,0)),after.clips().get(1).events());
        assertTrue(MODEL.without(0).empty());
        assertEquals(tone(500,2),OPEN.event(tone(0,0),tone(500,2)).events().get(0));
        assertThrows(IllegalArgumentException.class,()->OPEN.event(null,tone(0,1)));
        assertThrows(IllegalArgumentException.class,()->OPEN.event(null,tone(1001,1)));
        assertThrows(IllegalArgumentException.class,()->MODEL.update(OPEN.event(null,tone(5,3))));
        assertThrows(IllegalArgumentException.class,()->new Clip("A",500,true,List.of(),Collections.nCopies(65,tone(0,0))));
        assertThrows(IllegalArgumentException.class,()->new Mark(0,0,ZERO,Style.STREAM,"",0,2000,Float.NaN,3,1));
        assertThrows(IllegalArgumentException.class,()->new Mark(0,0,ZERO,Style.SOUND,"bad sound",0,0,0,10,1));
        assertThrows(IllegalArgumentException.class,()->new Mark(0,0,ZERO,Style.SOUND,"test:ok",0,0,0,101,1));
    }

    @Test void transitionDelaysIncomingBeatAndOnlyTailLoops(){
        var times=new ArrayList<Long>();
        visit(STEPS,0,-1,3000,(e,t)->times.add(t));
        assertEquals(List.of(0L,1000L,1350L,2100L,2850L),times);
        times.clear();
        visit(STEPS,0,1350,2100,(e,t)->times.add(t));
        assertEquals(List.of(2100L),times);
        times.clear();
        visit(STEPS,2,-1,1000,(e,t)->times.add(t));
        assertEquals(List.of(0L,1000L,1000L),times);
        times.clear();
        visit(STEPS,-1,999999999L,1000000000L,(e,t)->times.add(t));
        assertEquals(List.of(1000000000L,1000000000L),times);
    }

    @Test void audioPrimesSilentlyAndSkipsClockJumpsAndRewinds(){
        var audio=new AudioClock();
        var times=new ArrayList<Long>();
        Visitor record=(e,t)->times.add(t);
        for(long t:new long[]{1360,1360,2100,2080,2110,2900,7500,7900})audio.advance(STEPS,0,t,record);
        assertEquals(List.of(2100L,2850L),times);
        audio.clear();audio.advance(STEPS,0,2100,record);
        assertEquals(2,times.size());
        audio.start(0);audio.advance(STEPS,0,30,record);
        assertEquals(0L,times.get(2));
    }

    @Test void heldEndDoesNotRetriggerAndVisualTailsCrossClipBoundaries(){
        var scene=MODEL.update(new Clip("End",1000,false,List.of(),List.of(tone(1000,1))));
        var times=new ArrayList<Long>();
        visit(scene,0,950,1100,(e,t)->times.add(t));
        visit(scene,0,1100,3000,(e,t)->times.add(t));
        assertEquals(List.of(1000L),times);
        var spark=new Mark(900,1,ONE,Style.SPARK,"",0xff8822,1500,2,30,1);
        var animated=STEPS.update(OPEN.event(null,spark));
        assertEquals(2400,end(animated,-1));
        assertEquals(2850,end(animated,0));
        var active=new ArrayList<Mark>();
        visit(animated,0,0,2200,(e,t)->{if(2200-t<e.duration())active.add(e);});
        assertEquals(List.of(spark),active);
    }
}
