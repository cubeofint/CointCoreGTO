package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogistics;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.Summary;

/** Optional read-only channel. A client requests a directory page or a single tape, never a world edit. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorReplayNetwork {
    public static final int PAGE=16;
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_replay_v2"),()->"2",
            HubReactorReplayNetwork::compatible,HubReactorReplayNetwork::compatible);
    private static boolean compatible(String v) { return "2".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Query.class,Query::encode,Query::decode,HubReactorReplayNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Reply.class,Reply::encode,Reply::decode,HubReactorReplayNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Open.class,Open::encode,Open::decode,HubReactorReplayNetwork::open,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    record Query(UUID window,int serial,long start) {
        void encode(FriendlyByteBuf b) { b.writeUUID(window).writeInt(serial).writeLong(start); }
        static Query decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=28) throw new DecoderException("Invalid replay request");
            return new Query(b.readUUID(),b.readInt(),b.readLong());
        }
    }

    record Open(UUID window,long start) {
        void encode(FriendlyByteBuf b) { b.writeUUID(window).writeLong(start); }
        static Open decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=24) throw new DecoderException("Invalid replay link");
            return new Open(b.readUUID(),b.readLong());
        }
    }

    record Reply(UUID window,int serial,List<Summary> shifts,byte[] tape,boolean failed) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window).writeInt(serial).writeBoolean(failed).writeByte(shifts.size());
            for (var s:shifts) {
                b.writeLong(s.start()).writeInt(s.duration()).writeInt(s.layout()).writeBoolean(s.demo())
                        .writeInt(s.before()).writeInt(s.after()).writeInt(s.total());
            }
            b.writeByteArray(tape);
        }
        static Reply decode(FriendlyByteBuf b) {
            UUID window=b.readUUID();
            int serial=b.readInt();
            boolean failed=b.readBoolean();
            int n=b.readUnsignedByte();
            if (n>PAGE) throw new DecoderException("Invalid replay page");
            var list=new ArrayList<Summary>(n);
            for (int i=0;i<n;i++)
                list.add(new Summary(b.readLong(),b.readInt(),b.readInt(),b.readBoolean(),b.readInt(),b.readInt(),b.readInt()));
            byte[] data=b.readByteArray(HubReactorReplay.MAX_BYTES);
            if (b.isReadable() || data.length>0 && n!=0) throw new DecoderException("Invalid replay packet");
            return new Reply(window,serial,List.copyOf(list),data,failed);
        }
    }

    public static void keep(UUID window) { request(window,0,Long.MIN_VALUE); }
    public static void request(UUID window,int serial,long start) { CHANNEL.sendToServer(new Query(window,serial,start)); }
    static void send(ServerPlayer p,Reply data) { CHANNEL.send(PacketDistributor.PLAYER.with(()->p),data); }
    static void show(ServerPlayer p,UUID window,long start) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Open(window,start));
    }

    private static void handle(Query q,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager() && supported(ctx.getNetworkManager())
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID())==player)
                service.history.request(player,q);
        });
        ctx.setPacketHandled(true);
    }

    private static void open(Open data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubLogistics.openReplay(connection,data.window(),data.start())));
        ctx.setPacketHandled(true);
    }

    private static void display(Reply data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        HubReactorReplay replay=null;
        if (data.tape().length>0) {
            try { replay=HubReactorReplay.decode(data.tape()); }
            catch (IllegalArgumentException ex) { throw new DecoderException("Invalid shift",ex); }
        }
        var result=replay;
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubLogistics.receiveReplay(connection,data.window(),data.serial(),data.shifts(),result,data.failed())));
        ctx.setPacketHandled(true);
    }
}
