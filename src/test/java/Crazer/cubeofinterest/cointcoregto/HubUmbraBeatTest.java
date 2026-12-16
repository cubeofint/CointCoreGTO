package Crazer.cubeofinterest.cointcoregto;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HubUmbraBeatTest {
    private static HubUmbraBeat.Detector pulse(double bpm,int offset) {
        var detector=new HubUmbraBeat.Detector();
        int rate=16000;
        short[] samples=new short[rate*32];
        var random=new Random(1);
        for (int i=0;i<samples.length;i++) samples[i]=(short)random.nextInt(-200,201);
        for (int j=0;;j++) {
            int k=(int)Math.round((offset+60000*j/bpm)*rate/1000);
            if (k>=samples.length) break;
            for (int i=0;i<1600 && i+k<samples.length;i++) {
                samples[i+k]+=(short)((j%2==0?26000:14000)*Math.exp(-i/330.)*Math.sin(i*.039));
            }
        }
        detector.accept(samples,samples.length,rate,1);
        return detector;
    }

    @Test void tracksTempoFirstAccentAndManualOverrides() {
        for (double bpm:new double[]{84,105.5,120,128,171}) {
            var detector=pulse(bpm,235);
            var result=detector.analyze(32000,0,null);
            assertEquals(bpm,result.bpm(),.08);
            assertEquals(235,result.offsetMs(),12);
            assertEquals(445,detector.analyze(32000,0,445).offsetMs());
            assertEquals(111,detector.analyze(32000,111,200).bpm());
        }
    }

    @Test void silentTrackRequiresManualGrid() {
        var empty=new HubUmbraBeat.Detector();
        assertThrows(IllegalArgumentException.class,()->empty.analyze(32000,0,null));
        assertEquals(980,empty.analyze(32000,120,-20).offsetMs());
        assertThrows(IllegalArgumentException.class,()->empty.analyze(32000,999,0));
    }

    @Test void sharedClockAndLoopBoundary() {
        var grid=new HubUmbraBeat(32500,120,150);
        assertEquals(java.util.List.of(2150,3150,4150,5150,6150),grid.next(0));
        assertEquals(java.util.List.of(1750,2750,3750,4750,5750),grid.next(400));
        for (double bpm:new double[]{60,73,118.8,145,192,226}) {
            var track=new HubUmbraBeat(10591,bpm,9000);
            for (int i=0;i<22000;i+=101) {
                var schedule=track.next(i);
                assertEquals(5,schedule.size());
                assertTrue(schedule.get(0)>=1250);
                assertEquals(schedule,track.next(i+10591));
                var round=new HubResonanceRhythm.Round(510,130,new Random(3),schedule);
                for (int j=0;j<5;j++) {
                    if (j>0) assertTrue(schedule.get(j)-schedule.get(j-1)>=810);
                    assertEquals(HubResonanceRhythm.EXACT,round.strike(640+schedule.get(j)));
                }
                assertEquals(5,round.score().perfect());
                assertTrue(schedule.get(4)>HubResonanceRules.MIN_INTERVAL);
            }
        }
    }

    @Test void invalidAudioNeverBecomesASong() {
        assertThrows(java.io.IOException.class,()->HubUmbraAudio.audioOnly(new byte[]{73,68,51,3,0,0,1,1,1,1}));
        assertThrows(Exception.class,()->HubUmbraAudio.decode(new byte[50],(a,b,c,d)->{}));
    }
}
