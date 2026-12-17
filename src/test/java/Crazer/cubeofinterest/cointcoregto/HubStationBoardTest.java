package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.HubStationBoard.*;
import static Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubStationBoardTest {
    private static final Pose OFFSET=new Pose(-15,12,24,110,-32);

    @Test void worldSavePreservesOffsetsAndRejectsRacingEditsToOneBoard() {
        var world=new HubStationBoardData();
        assertTrue(world.snapshot().isEmpty());
        assertTrue(world.update(NORMAL,Pose.DEFAULT,OFFSET));
        assertFalse(world.update(NORMAL,Pose.DEFAULT,Pose.DEFAULT));
        assertTrue(world.update(HELIOS,Pose.DEFAULT,OFFSET));
        var nbt=world.save(new CompoundTag());
        nbt.putIntArray("EXPERT",new int[]{0,0,0,-1,0});
        var restored=HubStationBoardData.load(nbt);
        assertEquals(world.snapshot(),restored.snapshot());
        assertTrue(restored.update(NORMAL,OFFSET,Pose.DEFAULT));
        assertEquals(Map.of(HELIOS,OFFSET),restored.snapshot());
        assertEquals(2,world.snapshot().size());
    }

    @Test void validatesScaleBoundsAndRotationBeforeSaving() {
        assertThrows(IllegalArgumentException.class,()->new Pose(0,0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Pose(0,0,0,301,0));
        assertThrows(IllegalArgumentException.class,()->new Pose(0,0,0,100,180));
        assertFalse(new HubStationBoardData().update(EXPERT,Pose.DEFAULT,new Pose(2900,0,0,120,0)));
        assertFalse(REACTOR.accepts(new Pose(241,0,0,100,0)));
        for (var id:values()) assertTrue(id.accepts(Pose.DEFAULT));
    }

    @Test void observatoryControlAndDataFollowItsScreen() {
        var shift=new Pose(320,12,-200,110,90);
        var world=new HubStationBoardData();
        assertTrue(world.update(OBSERVATORY,Pose.DEFAULT,shift));
        var c=OBSERVATORY.center;
        var moved=shift.move(c);
        assertTrue(world.near(OBSERVATORY,moved,2));
        assertFalse(atDesk(shift,c.x,c.y,c.z));
        assertTrue(atDesk(shift,moved.x,moved.y,moved.z));
    }

    @Test void packetsPreserveTenthsAndRejectTrailingData() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var r=new Request(4,Action.SAVE,HELIOS,Pose.DEFAULT,OFFSET);
            r.encode(b);
            assertEquals(r,Request.decode(b));
            var layout=new Layout(4,Result.SAVED,Map.of(HELIOS,OFFSET,ARRIVALS,OFFSET));
            layout.encode(b);
            assertEquals(layout,Layout.decode(b));
            r.encode(b);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->Request.decode(b));
        } finally { b.release(); }
    }
}
