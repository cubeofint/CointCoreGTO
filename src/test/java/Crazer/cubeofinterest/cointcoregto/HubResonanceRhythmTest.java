package Crazer.cubeofinterest.cointcoregto;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;

class HubResonanceRhythmTest {
    @Test void boundariesAndMissedBeats() {
        var r=new Round(1000,45,new Random(7));
        assertEquals(1045,r.start);
        assertEquals(0,r.strike(1045));
        assertEquals(EXACT,r.strike(r.start+time(r.pattern,0)-PERFECT));
        assertEquals(0,r.strike(r.start+time(r.pattern,0)));
        assertEquals(HIT,r.strike(r.start+time(r.pattern,1)+WINDOW));
        assertEquals(MISS,r.strike(r.start+time(r.pattern,2)-WINDOW-1));
        assertEquals(0,r.strike(r.start+time(r.pattern,2)));
        assertEquals(EXACT,r.strike(r.start+time(r.pattern,4)));
        assertTrue(r.done());
        assertEquals(MISS,mark(r.marks,3));
        assertEquals(new Score(3,2),r.score());
        assertEquals(0,r.strike(r.start+time(r.pattern,4)));
    }
    @Test void spamAndSilenceNeverPay() {
        for (int step:new int[]{50,110,175,250,10_000}) {
            var r=new Round(10,800,new Random(2));
            assertEquals(360,r.start);
            for (long t=r.start;t<10_000;t+=step) r.strike(t);
            r.advance(10_000);
            assertTrue(r.done());
            assertFalse(r.score().success());
            assertEquals(0,r.score().shards());
        }
    }
    @Test void smithingAndMasteryArePersonalAndBounded() {
        var best=new Score(5,5);
        assertEquals(1,new Score(3,0).shards());
        assertEquals(2,new Score(3,3).shards());
        assertEquals(2,new Score(5,2).shards());
        assertEquals(3,best.shards());
        var p=Profile.START.earn(1,best);
        assertSame(p,p.forge());
        assertSame(p,p.earn(0,best));
        assertSame(p,p.earn(5,new Score(2,2)));
        p=p.earn(2,best).forge();
        assertSame(p,p.forge());
        assertEquals(new Profile(3,0,true),p);
        assertEquals(20,p.bonus());
        assertEquals(12,p.nextXp());
        assertEquals(40,p.earn(9,best).bonus());
        var max=p.earn(190,best);
        assertEquals(100,max.bonus());
        assertEquals(260,max.nextXp());
        var master=max.earn(1300,best);
        assertEquals(10,master.level());
        assertEquals(150,master.bonus());
        assertEquals(-1,master.nextXp());
        assertEquals(0,max.shards());
        var rules=HubResonanceRules.DEFAULT;
        assertEquals(new HubResonanceRules.Yield(5,0),rules.yieldFor(20,0,100,max.bonus()+best.bonus()));
        assertEquals(new HubResonanceRules.Yield(1,0),rules.yieldFor(50,9,1,max.bonus()+best.bonus()));
    }
}
