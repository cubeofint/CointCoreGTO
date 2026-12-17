package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubHorizonStory.*;
import static org.junit.jupiter.api.Assertions.*;

class HubHorizonStoryTest {
    @Test void onlyAcknowledgedInvitationIsConsumedAndOtherPlayerDataSurvives() {
        var data=new CompoundTag();
        var saved=new CompoundTag();
        saved.putBoolean("CointHorizonBriefing",true);
        saved.putInt("IndependentTag",481);
        data.put(Player.PERSISTED_NBT_TAG,saved);
        UUID first=UUID.randomUUID(), next=UUID.randomUUID();
        assertFalse(seen(data));
        assertFalse(acknowledge(data,null,first));
        assertFalse(acknowledge(data,next,first));
        assertFalse(seen(data));
        assertTrue(acknowledge(data,next,next));
        assertFalse(acknowledge(data,next,next));
        assertTrue(seen(data.copy()));
        assertEquals(481,data.getCompound(Player.PERSISTED_NBT_TAG).getInt("IndependentTag"));
        assertFalse(seen(new CompoundTag()));
    }

    @Test void skippingAlsoReplacesLegacyBriefing() {
        var data=new CompoundTag();
        UUID ticket=UUID.randomUUID();
        assertTrue(acknowledge(data,ticket,ticket));
        assertTrue(data.getCompound(Player.PERSISTED_NBT_TAG).getBoolean("CointHorizonBriefing"));
    }

    @Test void heartbeatAndTourInvitationsRoundTripWithoutTrailingData() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        for (int i=0;i<=9;i++) for (var ticket:new UUID[]{null,UUID.randomUUID()}) {
            var f=new Feed(i,ticket);
            buf.clear();
            f.encode(buf);
            assertEquals(f,Feed.decode(buf));
            assertEquals(0,buf.readableBytes());
        }
        assertThrows(DecoderException.class,()->new Feed(10,null));
        assertThrows(DecoderException.class,()->new Feed(-1,null));
        buf.clear();
        buf.writeByte(9).writeBoolean(false).writeLong(1);
        assertThrows(DecoderException.class,()->Feed.decode(buf));
        buf.release();
    }
}
