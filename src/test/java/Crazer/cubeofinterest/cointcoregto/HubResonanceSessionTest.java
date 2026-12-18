package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceSession.*;
import static org.junit.jupiter.api.Assertions.*;

class HubResonanceSessionTest {
    private final UUID a=new UUID(0,1),b=new UUID(0,2);
    private final HubResonanceSession s=new HubResonanceSession(UUID.randomUUID(),500);
    private final Player miner=s.join(a);

    private void exact(Player who,int n,int count,long now) {
        for(int i=0;i<n;i++) s.scored(who,0,EXACT,count,now);
    }

    @Test void newMarksOnlyInServerOrderEvenOnTimeout() {
        int first=EXACT | HIT<<2 | EXACT<<4;
        s.scored(miner,0,first,1,1);
        assertEquals(2,miner.combo);
        s.scored(miner,first,first,1,2);
        assertEquals(2,miner.combo);
        s.scored(miner,first,first | MISS<<6 | EXACT<<8,1,3);
        assertEquals(1,miner.combo);
        var r=s.results(a,false,false);
        assertEquals(2,r.best());
        assertEquals(5,r.attempts());
        assertEquals(4,r.hits());
        assertEquals(3,r.perfect());
        assertEquals(120,s.pulse(miner,3).charge());
    }

    @Test void independentCombosTriggerOneCommonBoostAndExpireTogether() {
        var other=s.join(b);
        exact(miner,15,2,100);
        assertEquals(500,s.pulse(other,100).charge());
        assertTrue(s.boost(miner,100).combo());
        assertEquals(Boost.NONE,s.boost(other,100));
        exact(other,14,2,200);
        assertFalse(s.shared(200));
        exact(other,1,2,201);
        assertTrue(s.boost(miner,201).doubleYield());
        assertEquals(1,s.pulse(other,201).bursts());
        s.scored(miner,0,MISS,2,205);
        assertTrue(s.boost(miner,205).doubleYield());
        assertFalse(s.boost(miner,205).combo());
        exact(other,4,2,30199);
        assertEquals(1,s.pulse(miner,30200).sharedMs());
        assertFalse(s.boost(other,30201).doubleYield());
        assertEquals(0,s.pulse(other,30201).charge());
        assertEquals(15,miner.best);
    }

    @Test void privateSurgeAndRecordDoNotLeakToOthers() {
        var other=s.join(b);
        exact(miner,25,10,1);
        assertFalse(s.shared(1));
        assertEquals(SURGE_MS,s.pulse(miner,1).personalMs());
        assertFalse(s.boost(other,1).doubleYield());
        exact(miner,25,10,2);
        assertEquals(WAVE,miner.combo);
        assertEquals(SURGE_MS-1,s.pulse(miner,2).personalMs());
        assertFalse(s.boost(miner,SURGE_MS+1).doubleYield());
        miner.breakChain();
        assertEquals(Boost.NONE,s.boost(miner,3));
        assertEquals(WAVE,s.join(a).best);
        assertEquals(0,s.join(a).combo);
    }

    @Test void concurrentSurgesDoNotMultiplyCarryOrExceedQuota() {
        exact(miner,25,1,100);
        assertTrue(s.shared(100));
        assertTrue(s.pulse(miner,100).personalMs()>0);
        var rules=HubResonanceRules.DEFAULT;
        var boosted=s.boost(miner,100);
        assertEquals(new HubResonanceRules.Yield(5,5),rules.yieldFor(1,9,90,100,boosted));
        assertEquals(new HubResonanceRules.Yield(1,0),rules.yieldFor(1,9,1,100,boosted));
        assertEquals(new HubResonanceRules.Yield(0,0),rules.yieldFor(50,9,0,200,boosted));
        assertEquals(new HubResonanceRules.Yield(2,3),rules.yieldFor(1,0,99,100,new Boost(true,false)));
        assertEquals(new HubResonanceRules.Yield(27,6),rules.yieldFor(50,0,99,200,boosted));
    }

    @Test void confirmedAmountsDetermineRankAndTiesLikeTheDatabase() {
        var other=s.join(b);
        assertNull(s.results(UUID.randomUUID(),false,false));
        assertEquals(0,s.results(a,false,false).rank());
        s.begin(other);
        s.begin(miner);
        s.balance(a,10,120);
        s.end(miner);
        assertEquals(1,s.pending);
        assertEquals(0,miner.pending);
        s.balance(b,10,110);
        s.end(other);
        assertEquals(0,s.pending);
        s.balance(a,10,120);
        s.balance(b,8,105);
        assertEquals(2,s.results(a,false,false).rank());
        miner.xp+=10;
        miner.sphere();
        var r=s.results(a,false,true);
        assertEquals(2,r.participants());
        assertEquals(20,r.total());
        assertEquals(10,r.crystals());
        assertEquals(11,r.xp());
        assertEquals(1,r.spheres());
        assertTrue(r.ended());
        s.balance(a,12,135);
        assertEquals(1,s.results(a,false,true).rank());
        assertEquals(22,s.results(b,false,true).total());
    }

    @Test void trialHasIndependentMeterAndResetClearsSession() {
        var trial=new HubResonanceTrial(0,30);
        var user=trial.session.join(a);
        for(int i=0;i<SURGE;i++) trial.session.scored(user,0,EXACT,1,90);
        assertTrue(trial.session.shared(100));
        assertEquals(3,trial.mine(HubResonanceRules.DEFAULT,new Score(5,5),trial.session.boost(user,100)));
        assertFalse(s.shared(100));
        assertEquals(0,miner.combo);
        trial.reset();
        assertFalse(trial.session.shared(101));
        assertFalse(trial.session.has(a));
        assertEquals(0,trial.crystals());
    }
}
