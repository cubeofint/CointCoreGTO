package Crazer.cubeofinterest.cointcoregto;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubGuide.*;
import static org.junit.jupiter.api.Assertions.*;

class HubGuideTest {
    @Test void chapterIdsAndSlotsAreUnique() {
        var ids = new HashSet<Long>();
        ids.add(CHAPTER);
        for (var page : ALL) {
            assertEquals(page==REPAIR?10:page.ordinal()-(page.ordinal()>3?1:0),page.slot);
            assertTrue(ids.add(page.questId()));
            assertTrue(page.icon.contains(":"));
            assertFalse(page.objective.isBlank());
            for(int i=0;i<page.tasks();i++) assertTrue(ids.add(page.taskId(i)));
        }
        assertEquals(11,ALL.size());
        assertEquals(31,ids.size());
        assertEquals(REPAIR,ALL.get(3));
        assertEquals(3,UMBRA.slot);
        assertEquals(11,progress(255|REPAIR.bit(),9,true,false).count());
    }

    @Test void noEarlyLaunchOrCreditFromStaleClientFlags() {
        for (int n=0;n<=9;n++) {
            var state=progress(1023,n,false,false);
            assertFalse(state.done(LAUNCH));
            assertEquals(n==9,state.done(BUILD));
            for(int j=0;j<9;j++) assertEquals(j<n,state.credited(BUILD,j));
            assertEquals(n==9,progress(0,n,true,false).done(LAUNCH));
        }
        assertEquals(10,progress(255,9,true,false).count());
        assertEquals(Progress.EMPTY,progress(0,0,false,false));
        assertTrue(progress(1,2,false,true).demo());
        assertThrows(IllegalArgumentException.class,()->new Progress(2048,0,false));
        assertThrows(IllegalArgumentException.class,()->new Progress(1,10,false));
    }
}
