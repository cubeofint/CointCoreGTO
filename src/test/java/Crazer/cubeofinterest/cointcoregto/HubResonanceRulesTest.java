package Crazer.cubeofinterest.cointcoregto;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRules.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubResonanceRulesTest {
    private static final long FIRST_EVENT = Instant.parse("2026-12-16T09:30:00Z").toEpochMilli();

    @Test void scheduledOnlyInFullAndEndIsExclusive() {
        long t=FIRST_EVENT;
        var w=DEFAULT.window(t-5*MINUTE,false,0,0,0);
        assertTrue(w.charging(t-5*MINUTE));
        assertFalse(w.open(t-1));
        assertTrue(w.open(t));
        assertFalse(w.open(t+30*MINUTE));
        assertEquals(t+360*MINUTE,DEFAULT.window(w.end(),false,0,0,0).start());
        assertEquals(t+360*MINUTE,DEFAULT.window(t,false,0,0,w.end()).start());
        assertEquals(Window.NONE,DEFAULT.window(t,true,0,0,0));
        assertTrue(DEFAULT.window(t,true,t,t+MINUTE,0).open(t));
        assertEquals(Window.NONE,DEFAULT.window(t+MINUTE,true,t,t+MINUTE,0));
    }

    @Test void moscowMidnightAndSettingsRoundTrip() {
        var rules=parse("23:55","20","1 1,2 1,5 2 2.5 3 4");
        long midnight=Instant.parse("2026-12-16T21:00:00Z").toEpochMilli();
        assertTrue(rules.window(midnight,false,0,0,0).open(midnight));
        assertEquals(rules,parse(rules.times(),"20",rules.factors()));
        assertThrows(IllegalArgumentException.class,()->parse("23:55 00:25","20",rules.factors()));
        assertThrows(IllegalArgumentException.class,()->parse("24:00","10",rules.factors()));
        assertThrows(IllegalArgumentException.class,()->parse("14:30","10","1 1 4 2 3 4 5"));
    }

    @Test void activePlayersAndFractionsNeverOverflowPhase() {
        assertEquals(5,DEFAULT.next(4));
        assertEquals(0,DEFAULT.next(50));
        assertEquals(new Yield(1,2),DEFAULT.yieldFor(5,0,100));
        assertEquals(new Yield(2,0),DEFAULT.yieldFor(5,8,100));
        assertEquals(new Yield(1,0),DEFAULT.yieldFor(50,9,1));
        assertEquals(new Yield(0,0),DEFAULT.yieldFor(50,9,0));
    }

    @Test void allNineGoalsHaveSeparateKeysAndCannotBePaidByFreight() {
        var rules=HubReactorRules.defaults(false).aurora(false).withResonance(false,0);
        assertEquals(rules,HubReactorRules.parse(rules.serialize()));
        assertEquals(rules,rules.withResonance(false,0));
        var p=new HubReactorPlan(Site.gui(UUID.randomUUID(),false,false),"normal","expert",rules,null);
        for (int k=0;k<9;k++) {
            assertEquals(k,p.phase());
            int i=p.resonanceIndex();
            var m=p.rows.get(i);
            assertEquals(GOALS.get(k),m.normal());
            assertEquals(0,p.acceptable(0,i));
            for (boolean network:new boolean[]{false,true})
                assertEquals(0,p.accept(new Delivery(UUID.randomUUID(),p.run,UUID.randomUUID(),"normal",
                    m.id(),1,Author.UNKNOWN,m.ledgerKey(),"",network,network?8:-1)));
            p.creditResonance(i,m.normal());
            assertEquals(p.total(0,i),p.total(1,i));
            assertThrows(IllegalArgumentException.class,()->p.creditResonance(i,1));
            assertEquals(k,p.phase());
            for(int j=0;j<p.rows.size();j++) {
                var row=p.rows.get(j);
                if (row.resonance() || row.phase().ordinal()!=k) continue;
                p.credit("normal",j,row.normal());
                p.credit("expert",j,row.expert());
            }
        }
        assertTrue(p.complete());
        assertEquals(-1,p.resonanceIndex());
    }

    @Test void lateBindingPreservesOldIndicesAndCompletedPhases() {
        var before=HubReactorRules.defaults(true).aurora(true);
        var after=before.withResonance(true,4);
        var rows=after.bill(HubReactorChain.REACTOR);
        assertEquals(before.bill(HubReactorChain.REACTOR),rows.subList(0,rows.size()-5));
        assertTrue(rows.stream().filter(HubReactorMaterial::resonance).allMatch(m->m.phaseIndex()>=4 && m.normal()==3));
    }

    @Test void personalCrystalsDoNotDiluteExistingFactoryScores() {
        var stage=HubReactorChain.REACTOR;
        var before=HubReactorRules.defaults(false).aurora(false);
        var after=before.withResonance(false,0);
        int i=before.bill(stage).size();
        for (int j=0;j<i;j++) assertEquals(before.points(stage,j),after.points(stage,j));
        assertEquals(0,after.points(stage,i));
        var scores=new HubReactorScores(after,stage);
        var player=UUID.randomUUID();
        scores.crystals(player,i,9);
        var mine=scores.finish().page(player,HubReactorScores.Tab.MINE,HubReactorScores.BOTH,0,id->"");
        assertEquals(9,mine.materials().get(i).total(HubReactorScores.BOTH));
        assertEquals(0,mine.scores().total(HubReactorScores.BOTH));
        assertEquals(0,mine.deliveries());
    }
}
