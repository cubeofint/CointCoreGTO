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
            for (int position : new int[]{-COUNTDOWN,-1,0,15001,DURATION}) {
                var packet = new Broadcast(d,true,position,"Игрок",1);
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
        assertThrows(DecoderException.class,()->new Broadcast(data(true,true),true,0,"",2));
    }
}
