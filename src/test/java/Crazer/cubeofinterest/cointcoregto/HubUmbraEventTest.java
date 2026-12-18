package Crazer.cubeofinterest.cointcoregto;

import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.*;
import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.Score;

class HubUmbraEventTest {
    private final HubUmbraEvent a=new HubUmbraEvent(new Random(25));
    private final UUID first=UUID.randomUUID(), second=UUID.randomUUID();

    @Test void cadenceAndWarningsDoNotRepeatOrInvadeEvacuation() {
        Kind previous=NONE;
        long last=0;
        int seen=0;
        for(int t=0;t<1800000;t+=50) {
            a.tick(t,1800000-t,0,false,3);
            if(a.kind()==NONE)continue;
            if(t>=1740000) {
                assertTrue(a.live(EVAC,t));
                assertEquals(t-1740000,a.age(t));
            } else if(a.start()!=last) {
                assertTrue(a.warning(a.kind(),t));
                assertEquals(-15000,a.age(t));
                assertTrue(a.start()-last>=180000 && a.start()-last<=300050);
                assertNotEquals(previous,a.kind());
                assertTrue(a.start()+a.kind().duration<1740000);
                previous=a.kind();
                last=a.start();
                seen++;
            }
        }
        assertTrue(seen>=5);
    }

    @Test void heartWaitsForSurgeAndRunsOnce() {
        a.tick(0,1800000,2,false,1);
        assertEquals(NONE,a.kind());
        a.tick(1,1799999,3,true,1);
        assertEquals(NONE,a.kind());
        a.tick(200,1799800,3,false,1);
        assertEquals(HEART,a.kind());
        assertEquals(-WARNING,a.age(200));
        assertTrue(a.live(HEART,15200));
        a.tick(75200,1724800,5,false,1);
        assertEquals(NONE,a.kind());
        a.tick(76000,1724000,5,false,1);
        assertEquals(NONE,a.kind());
    }

    @Test void serverSlotsAlignLateStartersWithoutRepeatingNotes() {
        a.rehearse(HEART,0);
        long now=5000+INTRO;
        a.tick(now,250000,0,false,1);
        assertEquals(0,a.slot(now));
        assertEquals(-1,a.slot(now+351));
        assertEquals(1500,delayNotes(a.delay(now+310,0)).get(0)+310);
        a.tick(now+PHRASE_MS,250000,0,false,1);
        assertEquals(1,a.slot(now+PHRASE_MS));
        a.sing(0,first,new Score(5,5));
        a.tick(now+2*PHRASE_MS,250000,0,false,1);
        assertEquals(0,a.progress());
    }

    @Test void heartNormalizesByActualParticipantsAndIgnoresDuplicateScores() {
        a.rehearse(HEART,0);
        for(int i=0;i<PHRASES;i++){
            long now=5000+INTRO+i*PHRASE_MS;
            a.tick(now,300000,0,false,30);
            a.sing(i,first,new Score(5,5));
            a.sing(i,first,new Score(5,5));
            a.sing(i,second,new Score(0,0));
        }
        a.tick(5000+BREAK,300000,0,false,30);
        assertEquals(769,a.progress());
        assertFalse(a.done());
    }

    @Test void soloCanBreakShieldEvenWithTwoMissedPhrases() {
        a.rehearse(HEART,0);
        for(int i=0;i<PHRASES;i++){
            long now=5000+INTRO+i*PHRASE_MS;
            a.tick(now,300000,0,false,1);
            if(i>1)a.sing(i,first,new Score(5,5));
        }
        a.tick(5000+BREAK,300000,0,false,1);
        assertTrue(a.done());
    }

    @Test void lastMinuteAlwaysWinsAndDoesNotRetroactivelyStartHeart() {
        a.tick(0,130000,3,false,10);
        assertEquals(NONE,a.kind());
        a.tick(84000,46000,3,false,10);
        assertEquals(EVAC,a.kind());
        assertEquals(14000,a.age(84000));
    }

    @Test void rehearsalIsPrivateAndShortensOnlyItsOwnDeadline() {
        var test=new HubResonanceTrial(0,30);
        var other=new HubResonanceTrial(0,30);
        test.rehearse(EVAC,50000);
        assertEquals(60000,test.left(50000));
        assertEquals(1750000,other.left(50000));
        assertEquals(NONE,other.session.anomaly.kind());
        assertFalse(test.valid(110000,true,false));
        assertEquals(0,test.crystals());
    }

    @Test void pickupUsesTheVisualPositionAndIsCappedEvenAfterSpending() {
        var pouch=new Pouch();
        a.rehearse(STORM,0);
        for(int i=0;i<4;i++) {
            var d=drop(STORM,0,i);
            assertFalse(a.pick(pouch,4999,d.x(),d.y(),d.z()));
            assertFalse(a.pick(pouch,5000,d.x(),d.y()-2,d.z()));
            assertEquals(i<3,a.pick(pouch,5000,d.x(),d.y(),d.z()));
            assertFalse(a.pick(pouch,5000,d.x(),d.y(),d.z()));
            if(i==2) {
                assertFalse(a.view(5000,pouch).canCollect());
                assertEquals(3,pouch.spend());
                assertFalse(a.view(5000,pouch).canCollect());
            }
        }
        assertEquals(0,pouch.bank);
        a.rehearse(RAIN,50000);
        assertNull(drop(RAIN,3000,1));
        assertNull(drop(RAIN,10000,0));
        var rain=drop(RAIN,5000,0);
        assertTrue(a.pick(pouch,60000,rain.x(),rain.y()+1,rain.z()));
        assertEquals(1,a.view(60000,pouch).mask());
        assertTrue(a.view(60000,pouch).canCollect());
    }

    @Test void newAnomalyRequiresSpendingFullBankBeforeCollectingAgain() {
        var pouch=new Pouch();
        a.rehearse(STORM,0);
        for(int i=0;i<MAX_DROPS;i++) {
            var d=drop(STORM,0,i);
            assertTrue(a.pick(pouch,5000,d.x(),d.y(),d.z()));
        }
        a.rehearse(RAIN,50000);
        assertEquals(0,a.view(60000,pouch).collected());
        var rain=drop(RAIN,5000,0);
        assertFalse(a.view(60000,pouch).canCollect());
        assertFalse(a.pick(pouch,60000,rain.x(),rain.y(),rain.z()));
        assertEquals(3,pouch.spend());
        assertTrue(a.view(60000,pouch).canCollect());
        assertTrue(a.pick(pouch,60000,rain.x(),rain.y(),rain.z()));
    }

    @Test void oldReceiptsCannotCompleteANewAnomaly() {
        for(var kind:new Kind[]{GOLD,COLLAPSE}) {
            a.rehearse(kind,0);
            a.stabilize(kind,100);
            assertEquals(0,a.progress());
            for(int i=1;i<=3;i++){
                a.stabilize(kind,a.start());
                assertEquals(i==3,a.done());
            }
        }
    }

    @Test void collectedBonusIsNeverDoubledOrCarriedAcrossTheGoal() {
        var reward=new HubResonanceSession.Boost(false,true,3);
        assertEquals(new HubResonanceRules.Yield(5,4),HubResonanceRules.DEFAULT.yieldFor(1,4,50,0,reward));
        assertEquals(new HubResonanceRules.Yield(1,0),HubResonanceRules.DEFAULT.yieldFor(1,4,1,0,reward));
    }
}
