package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.State.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorChainTest {
    private final UUID root = UUID.randomUUID();

    private HubReactorPlan start(boolean demo, boolean paused) {
        return new HubReactorPlan(Site.gui(root, demo, paused), "normal", "expert");
    }

    private void supply(HubReactorPlan plan, String node) {
        for (var m : Material.values()) plan.credit(node, m, plan.goal(m));
    }

    @Test void orderAndKeysAreStable() {
        assertEquals(List.of("reactor","gate","station","shipyard","dyson","portal"),ALL.stream().map(p->p.key).toList());
        assertNull(REACTOR.previous());
        assertNull(PORTAL.next());
        assertEquals(READY, REACTOR.state(null,false,false));
        assertEquals(LOCKED, GATE.state(null,false,false));
        assertEquals(COLLECTING, REACTOR.state(REACTOR,false,false));
        assertEquals(PAUSED, REACTOR.state(REACTOR,false,true));
        assertEquals(COMPLETE, REACTOR.state(GATE,false,false));
        assertEquals(READY, GATE.state(REACTOR,true,false));
        assertEquals(LOCKED, STATION.state(REACTOR,true,false));
    }

    @Test void requiresBothServersAndTheExactSuccessor() {
        var p=start(true,false);
        supply(p,"normal");
        assertFalse(p.canAdvance(GATE));
        supply(p,"expert");
        assertTrue(p.canAdvance(GATE));
        assertFalse(p.canAdvance(STATION));
        assertThrows(IllegalStateException.class, ()->p.successor(UUID.randomUUID(),STATION.key));
        assertThrows(IllegalStateException.class, ()->p.successor(root,GATE.key));
        var stopped=start(true,true);
        supply(stopped,"normal");
        supply(stopped,"expert");
        assertFalse(stopped.canAdvance(GATE));
        var blocks=new HubReactorPlan(new Site(root,0,50,0,true,false),"normal","expert");
        supply(blocks,"normal");
        supply(blocks,"expert");
        assertFalse(blocks.canAdvance(GATE));
    }

    @Test void resetOnlyForPausedGuiDemoWithProgressOutsideLaunch() {
        for (var p : List.of(start(false, true), start(true, false),
                new HubReactorPlan(new Site(root, 0, 50, 0, true, true), "normal", "expert"))) {
            supply(p,"normal");
            assertFalse(p.canResetDemo());
        }
        var p = start(true,true);
        assertFalse(p.canResetDemo());
        p.credit("expert",Material.IRON,1);
        assertTrue(p.canResetDemo());
        p = start(true,true);
        supply(p,"normal");
        supply(p,"expert");
        p.launch = new HubReactorLaunch(System.nanoTime(),"A",0);
        assertFalse(p.canResetDemo());
        p.launch = new HubReactorLaunch(System.nanoTime()-25_000_000_000L,"A",0);
        assertTrue(p.canResetDemo());
        var gate = p.successor(UUID.randomUUID(),GATE.key);
        assertEquals(0,gate.overall());
        assertTrue(gate.canResetDemo());
    }

    @Test void independentQuotasAndScoresForAllStagesAndSizes() {
        for (boolean demo : new boolean[]{true,false}) {
            var p=start(demo,false);
            var ids=new HashSet<UUID>();
            for(var stage:ALL) {
                if(stage!=REACTOR) p=p.successor(UUID.randomUUID(),stage.key);
                assertEquals(stage,p.project);
                assertEquals(root,p.run);
                assertTrue(ids.add(p.site.id()));
                assertEquals(0,p.overall());
                int n=0;
                for(var m:Material.values()){
                    int count=p.goal(m);
                    assertTrue(count>0);
                    assertEquals(10_000,stage.points(m,demo,1)*count);
                    n+=count;
                }
                assertTrue(n*2<=HubReactorScores.MAX_ENTRIES);
                supply(p,"normal");
                assertEquals(5000,p.overall());
                supply(p,"expert");
                assertTrue(p.complete());
                assertEquals(stage!=PORTAL,p.canAdvance(stage.next()));
                for(UUID id:ids)assertTrue(p.find(id).complete());
            }
        }
    }

    @Test void archivedTokensCannotBeUsedForHandIns() {
        var p=start(true,false);
        supply(p,"normal");
        supply(p,"expert");
        var gate=p.successor(UUID.randomUUID(),GATE.key);
        var w=new Window(gate.site.id());
        w.expires=400;
        var archive=UUID.randomUUID();
        w.archive.add(archive);
        assertSame(p,w.resolve(gate,archive));
        assertSame(gate,w.resolve(gate,w.token));
        assertNull(w.resolve(gate,UUID.randomUUID()));
        assertNull(w.resolve(p,w.token));
        assertFalse(w.consume(new Action(archive,0,0,1),2));
        assertEquals(0,w.sequence);
        assertTrue(w.consume(new Action(w.token,0,0,1),3));
    }

    @Test void directoryRoundTripPreservesScopeAndArchivedLimits() {
        var rows=new ArrayList<Row>();
        for(var mat:Material.values())rows.add(new Row(GATE.goal(mat,true),0,64));
        Frame frame=new Frame(root,1,true,1,true,false,true,rows,"","",GATE);
        assertThrows(DecoderException.class,()->new Directory(frame,true,List.of(),root));
        var directory=new Directory(frame,true,List.of(UUID.randomUUID()),root);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            directory.encode(b);
            var decoded=Directory.decode(b);
            assertEquals(directory,decoded);
            assertEquals(0,b.readableBytes());
            assertEquals(10000,decoded.detail(REACTOR).overall());
            assertEquals(0,decoded.detail(REACTOR).limit(0));
            assertEquals(5000,decoded.detail(GATE).overall());
            assertEquals(8,decoded.detail(GATE).limit(1));
            assertNull(decoded.detail(STATION));
        } finally {b.release();}
    }

    @Test void lastPageIsReachableEvenWithOneItemPerHandIn() {
        int max=HubReactorScores.MAX_ENTRIES;
        assertTrue(max>=2L * HubReactorMaterial.LIMIT * HubReactorRules.CAP);
        assertTrue((long)max+HubReactorScores.SIZE<=Integer.MAX_VALUE);
        int last=(max-1)/HubReactorScores.SIZE;
        var q = new Query(root, HubReactorScores.Tab.HISTORY, HubReactorScores.BOTH,last);
        var page = new HubReactorScores.Page(max,1,new HubReactorScores.Counts(50000,50000),
                max,List.of(),List.of(),List.of());
        assertEquals(last+1,new Report(q,page).page().pages());
        assertThrows(DecoderException.class,()->new Query(root,q.tab(),q.scope(),last+1));
    }
}
