package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;

class HubResonanceTrialTest {
    @Test void expiresAndCannotOverlapThePublicGate() {
        var test=new HubResonanceTrial(125,30);
        assertTrue(test.valid(125,true,false));
        assertFalse(test.valid(126,false,false));
        assertFalse(test.valid(126,true,true));
        assertEquals(1,test.left(1_800_124));
        assertFalse(test.valid(1_800_125,true,false));
        assertThrows(IllegalArgumentException.class,()->new HubResonanceTrial(0,0));
        assertThrows(IllegalArgumentException.class,()->new HubResonanceTrial(0,121));
    }

    @Test void privateScoreAndForgeUseOnlyThisSession() {
        var a=new HubResonanceTrial(0,1);
        var b=new HubResonanceTrial(0,1);
        assertEquals(0,a.mine(HubResonanceRules.DEFAULT,new Score(2,2)));
        assertNull(a.sphere());
        assertEquals(Profile.START,a.forge(a.token));
        for (int i=0;i<2;i++) assertTrue(a.mine(HubResonanceRules.DEFAULT,new Score(5,5))>0);
        assertTrue(a.tool().canForge());
        assertNull(a.forge(b.token));
        assertFalse(a.tool().forged());
        var forged=a.forge(a.token);
        assertTrue(forged.forged());
        assertEquals(0,forged.shards());
        assertEquals(forged,a.forge(a.token));
        assertEquals(forged.xp()+1,a.sphere().xp());
        assertEquals(Profile.START,b.tool());
        assertEquals(0,b.crystals());
        a.reset();
        assertEquals(Profile.START,a.tool());
        assertEquals(0,a.crystals());
    }

    @Test void operatorCanRehearseEveryLevelIncludingMax() {
        var test=new HubResonanceTrial(0,30);
        for(int n=1;n<=10;n++) {
            test.level(n);
            assertEquals(n,test.tool().level());
            assertEquals(LEVELS.get(n-1).intValue(),test.tool().xp());
        }
        assertNull(test.sphere());
        assertThrows(IllegalArgumentException.class,()->test.level(0));
        assertThrows(IllegalArgumentException.class,()->test.level(11));
    }
}
