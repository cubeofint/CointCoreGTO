package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogistics;
import Crazer.cubeofinterest.cointcoregto.client.ClientHub;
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

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildStore.*;

/** Optional read-only channel. Older peers keep the original dispatch screen and packet layout. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorBuildNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_build_view_v2"),()->"2",
            HubReactorBuildNetwork::compatible,HubReactorBuildNetwork::compatible);
    // The sky can be viewed without a dispatch window. Never send unsolicited data on the GUI channel.
    private static final SimpleChannel SKY=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_sky"),()->"1",
            HubReactorBuildNetwork::skyCompatible,HubReactorBuildNetwork::skyCompatible);
    private static boolean skyCompatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }

    private static boolean compatible(String v) { return "2".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Watch.class,Watch::encode,Watch::decode,HubReactorBuildNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Update.class,Update::encode,Update::decode,HubReactorBuildNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            SKY.registerMessage(0,Sky.class,Sky::encode,Sky::decode,HubReactorBuildNetwork::displaySky,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    record Watch(UUID window) {
        void encode(FriendlyByteBuf b) { b.writeUUID(window); }
        static Watch decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=16) throw new DecoderException("Invalid construction request");
            return new Watch(b.readUUID());
        }
    }

    record Update(UUID window,boolean onHub,Sample sample) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window).writeBoolean(onHub).writeBoolean(sample!=null);
            if (sample!=null) b.writeVarInt((int)sample.ageMs()).writeByteArray(HubReactorBuildStore.encode(sample.view()));
        }
        static Update decode(FriendlyByteBuf b) {
            try {
                UUID window=b.readUUID();
                boolean onHub=b.readBoolean();
                Sample sample=null;
                if (b.readBoolean()) {
                    int age=b.readVarInt();
                    if (age<0 || age>=TTL_MS) throw new DecoderException("Invalid site age");
                    sample=new Sample(HubReactorBuildStore.decode(b.readByteArray(MAX_BYTES)),age);
                }
                if (b.isReadable()) throw new DecoderException("Trailing site data");
                return new Update(window,onHub,sample);
            } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
                throw new DecoderException("Invalid site data",error);
            }
        }
    }

    record Sky(HubReactorBuildView view) {
        void encode(FriendlyByteBuf b) {
            if (view!=null) b.writeBytes(HubReactorBuildStore.encode(view));
        }

        static Sky decode(FriendlyByteBuf b) {
            int length=b.readableBytes();
            if (length==0) return new Sky(null);
            if (length>MAX_BYTES) throw new DecoderException("Oversized orbital view");
            byte[] data=new byte[length];
            b.readBytes(data);
            try { return new Sky(HubReactorBuildStore.decode(data)); }
            catch (IllegalArgumentException | IndexOutOfBoundsException error) {
                throw new DecoderException("Invalid orbital view",error);
            }
        }
    }

    static boolean supportsSky(ServerPlayer p) {
        var connection=p.connection.connection;
        return connection.isConnected() && SKY.isRemotePresent(connection);
    }

    static void sendSky(ServerPlayer p,HubReactorBuildView view) {
        SKY.send(PacketDistributor.PLAYER.with(()->p),new Sky(view));
    }

    private static void displaySky(Sky data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHub.receiveOrbit(connection,data.view())));
        ctx.setPacketHandled(true);
    }

    public static void request(UUID window) { CHANNEL.sendToServer(new Watch(window)); }
    static void send(ServerPlayer p,UUID window,boolean onHub,Sample sample) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Update(window,onHub,sample));
    }

    private static void handle(Watch request,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager() && supported(ctx.getNetworkManager())
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID())==player)
                service.dispatch.subscribe(player,request.window(),true);
        });
        ctx.setPacketHandled(true);
    }

    private static void display(Update data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        var sample=data.sample();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubLogistics.receiveBuild(connection,data.window(),sample==null?null:sample.view(),
                        data.onHub(),sample==null?0:sample.ageMs())));
        ctx.setPacketHandled(true);
    }
}
