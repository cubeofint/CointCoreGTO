package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorScores.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorScoresTest {
    private final UUID me = UUID.randomUUID(), other = UUID.randomUUID(), team = UUID.randomUUID();
    private final Author first = new Author("Nia", team, "Astra");
    private final HubReactorScores scores = new HubReactorScores(false);

    private Page page(Tab tab, int scope, int index) {
        return scores.page(me, tab, scope, index, id -> "old");
    }

    @Test void exactProjectSharesEvenForOneAtATime() {
        for (boolean demo : new boolean[]{true,false}) {
            int sum = 0;
            for (Material m : Material.values()) {
                assertEquals(10_000, m.points(demo,1) * m.goal(demo));
                sum += m.points(demo,m.goal(demo));
            }
            assertEquals(50_000,sum);
        }
    }

    @Test void accountsCombineWhileIdenticalPartiesAndRosterChangesRemainIndependent() {
        scores.add(me,first,1,Material.MOTOR,1,5);
        scores.add(me,first,0,Material.CIRCUIT,3,4);
        scores.add(other,new Author("Other",team,"Astra"),0,Material.IRON,10,3);
        scores.add(me,new Author("Before",UUID.randomUUID(),"Former"),0,Material.STEEL,2,2);
        scores.add(me,Author.UNKNOWN,0,Material.IRON,4,1);
        scores.add(other,first,1,Material.MOTOR,0,0);
        scores.finish();
        var personal = page(Tab.MINE,BOTH,0);
        assertEquals(new Counts(148,200),personal.scores());
        assertEquals(new Counts(4,0),personal.materials().get(0));
        assertEquals(4,personal.deliveries());
        assertEquals(1,personal.place());
        assertEquals(2,page(Tab.PLAYERS,BOTH,0).count());
        assertEquals(1,page(Tab.PLAYERS,1,0).count());
        assertEquals(148,page(Tab.PLAYERS,0,0).scores().total(0));
        var parties = page(Tab.TEAMS,BOTH,0);
        assertEquals(3,parties.count());
        assertEquals(200,parties.ranks().get(0).scores().expert());
        assertEquals(140,parties.ranks().get(1).scores().normal());
        assertEquals("Former",parties.ranks().get(2).name());
        assertTrue(parties.ranks().stream().allMatch(Rank::mine));
        assertEquals(1,page(Tab.TEAMS,1,0).count());
        assertEquals(2,page(Tab.TEAMS,0,0).count());
        assertTrue(page(Tab.HISTORY,BOTH,0).history().get(3).team().isEmpty());
        assertEquals(1,scores.page(other,Tab.HISTORY,BOTH,0,id -> "old").count());
    }

    @Test void tiesAcrossPagesStableAndLegacySoloNotAssigned() {
        for (int i=0;i<6;i++) scores.add(UUID.randomUUID(),new Author("P"+i,null,""),0,Material.IRON,5,i);
        scores.add(me,Author.UNKNOWN,0,Material.IRON,1,0);
        scores.finish();
        assertEquals("P0",page(Tab.PLAYERS,BOTH,0).ranks().get(0).name());
        Page last = page(Tab.PLAYERS,BOTH,1);
        assertEquals(2,last.pages());
        assertEquals(2,last.ranks().size());
        assertEquals(1,last.ranks().get(0).place());
        assertEquals(7,last.place());
        assertEquals("old",last.ranks().get(1).name());
        assertTrue(last.ranks().get(1).mine());
        assertEquals(0,page(Tab.PLAYERS,1,0).place());
        assertEquals(0,page(Tab.TEAMS,BOTH,0).count());
    }

    @Test void historyPagesAndRoundTripWithoutPlayerIds() {
        for (int i=9;i>0;i--) scores.add(me,first,0,Material.STEEL,3,i);
        scores.finish();
        assertEquals(4,page(Tab.HISTORY,BOTH,1).history().size());
        for (var tab : Tab.values()) {
            var response = new Report(new Query(team,tab,BOTH,0),page(tab,BOTH,0));
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                response.encode(buffer);
                assertEquals(response, Report.decode(buffer));
                assertFalse(buffer.isReadable());
            } finally { buffer.release(); }
        }
        assertThrows(DecoderException.class, () -> new Query(team,Tab.TEAMS,3,0));
        assertThrows(DecoderException.class, () -> new Query(team,Tab.MINE,BOTH,1));
        assertThrows(DecoderException.class, () -> new Query(team,Tab.HISTORY,1,0));
        assertThrows(DecoderException.class, () -> new Query(team,Tab.PLAYERS,0,Integer.MAX_VALUE));
    }
}
