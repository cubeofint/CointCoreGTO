package Crazer.cubeofinterest.cointcoregto;

import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** One tour per player save. An interrupted or unreceived invitation is not a completed tour. */
public final class HubHorizonStory {
    private static final String FLAG="CointHorizonArrival";
    private static final Map<ServerPlayer,UUID> pending=new WeakHashMap<>();
    private HubHorizonStory() {}

    public record Feed(int stage,UUID ticket) {
        public Feed {
            if (stage<0 || stage>HubStationSystems.DAWN) throw new DecoderException("Unknown Horizon circuit");
        }
        void encode(FriendlyByteBuf b) {
            b.writeByte(stage).writeBoolean(ticket!=null);
            if (ticket!=null) b.writeUUID(ticket);
        }
        static Feed decode(FriendlyByteBuf b) {
            int n=b.readUnsignedByte();
            if (b.readableBytes()!=1 && b.readableBytes()!=17) throw new DecoderException("Invalid Horizon feed");
            UUID id=b.readBoolean()?b.readUUID():null;
            if (b.isReadable()) throw new DecoderException("Trailing Horizon data");
            return new Feed(n,id);
        }
    }

    static boolean seen(CompoundTag data) {
        return data.getCompound(Player.PERSISTED_NBT_TAG).getBoolean(FLAG);
    }

    static boolean acknowledge(CompoundTag data, UUID expected, UUID received) {
        if (expected==null || !expected.equals(received) || seen(data)) return false;
        var saved=data.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putBoolean(FLAG,true);
        saved.putBoolean("CointHorizonBriefing",true);
        data.put(Player.PERSISTED_NBT_TAG,saved);
        return true;
    }

    static void finish(ServerPlayer player,UUID ticket) {
        if (player!=null && HubOrbitLift.station(player.level()) && player.isAlive()
                && acknowledge(player.getPersistentData(),pending.get(player),ticket)) pending.remove(player);
    }

    static void forget(ServerPlayer player) { pending.remove(player); }

    static void pulse(ServerPlayer player) {
        boolean onDeck=HubOrbitLift.station(player.level());
        if (!onDeck) {
            forget(player);
            if (player.level().dimension()!=HubResonanceWorld.UMBRA) return;
        }
        if (!HubHorizonNetwork.storySupported(player)) {
            if (onDeck) HubProtection.welcome(player);
            return;
        }
        var reactor=HubReactor.get(player.server);
        if (player.server.isDedicatedServer() && (reactor==null || !reactor.fresh() || reactor.installation==null)) return;
        UUID id=null;
        if (onDeck && !seen(player.getPersistentData()) && !player.isSpectator() && !player.isPassenger()
                && !player.isSleeping()) id=pending.computeIfAbsent(player,k->UUID.randomUUID());
        if (player.tickCount!=40 && player.tickCount%80!=0) return;
        int n=reactor!=null && reactor.installation!=null ? reactor.installation.storyStage() : 0;
        HubHorizonNetwork.story(player,new Feed(n,id));
    }
}
