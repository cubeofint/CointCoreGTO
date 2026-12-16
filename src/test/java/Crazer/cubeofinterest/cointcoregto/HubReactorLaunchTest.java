package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorLaunch.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorLaunchTest {
    @Test void finalReceiptWaitsEvenAcrossServerRestartsUntilTheHubReleasesIt() {
        UUID run = UUID.randomUUID();
        var plan = new HubReactorPlan(Site.gui(run, true, false), "n", "e");
        for (String node : List.of("n", "e"))
            for (Material m : Material.values()) plan.credit(node, m, plan.goal(m));
        plan.launch = fromReceipt(0, 1_800_000_000_000L, -3L, "§1Orion", 1);
        assertTrue(plan.waitingForSite());
        assertTrue(plan.launching());
        assertFalse(plan.showScheduled());
        assertFalse(plan.canAdvance(HubReactorChain.GATE));
        assertEquals(-COUNTDOWN, plan.launch.position(Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, () -> Broadcast.of(data(true,true),false,plan.launch));
        var other = fromReceipt(0, 1_800_000_000_000L + 86_400_000, 99L, "Orion", 1);
        assertEquals(plan.launch, other);

        long now = System.nanoTime();
        plan.launch = fromReceipt(450000 + SYNC_LEAD, 450000, now, "Orion", 1);
        assertFalse(plan.waitingForSite());
        assertTrue(plan.showScheduled());
        assertEquals(-SYNC_LEAD, plan.launch.position(now));
        assertFalse(plan.canAdvance(HubReactorChain.GATE));
        plan.launch = fromReceipt(450000 + SYNC_LEAD, 450000 + SYNC_LEAD + DURATION, now, "Orion", 1);
        assertFalse(plan.launching());
        assertTrue(plan.canAdvance(HubReactorChain.GATE));
    }

    @Test void aPausedDemoWaitingForConstructionCanBeResetAfterDismantling() {
        var plan = new HubReactorPlan(Site.gui(UUID.randomUUID(), true, true), "n", "e");
        for (String node : List.of("n", "e"))
            for (Material m : Material.values()) plan.credit(node, m, plan.goal(m));
        plan.launch = fromReceipt(0, 500000, 123, "A", 0);
        assertTrue(plan.canResetDemo());
        plan.launch = fromReceipt(500000 + SYNC_LEAD, 500000, System.nanoTime(), "A", 0);
        assertFalse(plan.canResetDemo());
    }

    @Test void databaseControlsStartAcrossDifferentNodeClocksAndRestarts() {
        var before = at(500000,320000,8000000000L,"§1Orion\n",1);
        assertEquals("Orion",before.player());
        assertEquals(-COUNTDOWN,before.position(8000000000L));
        assertEquals("03:00",timer(-COUNTDOWN));
        assertEquals("00:01",timer(-1));
        assertEquals("00:00",timer(0));
        long later = 8000000000L + 192345000000L;
        var restart = at(500000,512345,-9000000L,"Orion",1);
        assertEquals(12345,before.position(later));
        assertEquals(before.position(later),restart.position(-9000000L));
        assertEquals(DURATION,at(10,800000,0,"Orion",1).position(0));
        assertEquals(DURATION,restart.position(12000000000L));
    }

    @Test void advancingIsGatedOnlyForAPendingLiveShow() {
        var plan = new HubReactorPlan(Site.gui(UUID.randomUUID(),true,false),"n","e");
        assertFalse(plan.reactorBuilt());
        for (String node : List.of("n","e"))
            for (Material m : Material.values()) plan.credit(node,m,plan.goal(m));
        assertTrue(plan.reactorBuilt());
        assertTrue(plan.canAdvance(HubReactorChain.GATE)); // Legacy completed collection
        plan.launch = at(COUNTDOWN,0,System.nanoTime(),"A",0);
        assertFalse(plan.canAdvance(HubReactorChain.GATE));
        plan.launch = at(0,1000,System.nanoTime(),"A",0);
        assertFalse(plan.canAdvance(HubReactorChain.GATE));
        plan.launch = at(0,DURATION,System.nanoTime(),"A",0);
        assertTrue(plan.canAdvance(HubReactorChain.GATE));
        assertTrue(plan.successor(UUID.randomUUID(),"gate").reactorBuilt());
    }

    private Directory data(boolean open, boolean complete) {
        var rows = new ArrayList<Row>();
        for (var m : Material.values()) rows.add(new Row(m.goal(true),complete?m.goal(true):0,0));
        var window = UUID.randomUUID();
        return new Directory(new Frame(window,0,open,-1,true,false,true,rows,"",""),true,List.of(),window);
    }

    @Test void windowAndTimeTravelTogetherAndOldCompletionsAreReplayOnly() {
        var d = data(true,true);
        assertEquals(DURATION,Broadcast.of(d,true,null).position());
        assertTrue(Broadcast.of(d,false,null).player().isBlank());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int side : new int[]{0,1,2}) for (int position : new int[]{-COUNTDOWN,-1,0,15001,DURATION}) {
                var packet = new Broadcast(d,true,position,"Игрок",side);
                packet.encode(buffer);
                assertEquals(packet,Broadcast.decode(buffer));
                assertEquals(0,buffer.readableBytes());
            }
        } finally { buffer.release(); }
    }

    @Test void noEarlyPlaybackOrForcedPlaybackOnRefresh() {
        assertThrows(DecoderException.class,()->Broadcast.of(data(true,false),true,null));
        assertThrows(DecoderException.class,()->Broadcast.of(data(false,true),true,null));
        assertThrows(DecoderException.class,()->new Broadcast(data(true,true),false,DURATION+1,"",1));
        assertThrows(DecoderException.class,()->new Broadcast(data(true,true),true,-COUNTDOWN-1,"",0));
        assertThrows(DecoderException.class,()->new Broadcast(data(true,true),true,0,"",3));
    }
}
