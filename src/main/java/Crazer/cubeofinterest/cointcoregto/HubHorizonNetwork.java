package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubHorizon;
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
import net.minecraft.network.FriendlyByteBuf;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubArrival;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubHorizon.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubHorizonNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":horizon_archive"),()->"1",
            HubHorizonNetwork::compatible,HubHorizonNetwork::compatible);

    private static final SimpleChannel STORY=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":horizon_story"),()->"1",
            HubHorizonNetwork::compatible,HubHorizonNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            var side=Optional.of(NetworkDirection.PLAY_TO_CLIENT);
            STORY.registerMessage(0,HubHorizonStory.Feed.class,HubHorizonStory.Feed::encode,
                    HubHorizonStory.Feed::decode,HubHorizonNetwork::invite,side);
            STORY.registerMessage(1,Receipt.class,Receipt::encode,Receipt::decode,HubHorizonNetwork::accept,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(0,Projection.class,Projection::encode,Projection::decode,HubHorizonNetwork::receive,side);
            CHANNEL.registerMessage(1,View.class,View::encode,View::decode,HubHorizonNetwork::receive,side);
        });
    }

    private record Receipt(UUID ticket) {
        void encode(FriendlyByteBuf b) { b.writeUUID(ticket); }
        static Receipt decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=16) throw new io.netty.handler.codec.DecoderException("Bad arrival receipt");
            return new Receipt(b.readUUID());
        }
    }

    static boolean storySupported(ServerPlayer player) {
        return player.connection!=null && player.connection.connection.isConnected()
                && STORY.isRemotePresent(player.connection.connection);
    }

    static void story(ServerPlayer player,HubHorizonStory.Feed feed) {
        STORY.send(PacketDistributor.PLAYER.with(()->player),feed);
    }

    private static void invite(HubHorizonStory.Feed feed,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubArrival.receive(ctx.getNetworkManager(),feed)));
        ctx.setPacketHandled(true);
    }

    public static void arrived(UUID id) { STORY.sendToServer(new Receipt(id)); }

    private static void accept(Receipt receipt,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        ctx.enqueueWork(()->HubHorizonStory.finish(player,receipt.ticket()));
        ctx.setPacketHandled(true);
    }

    private static void receive(Object packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubHorizon.receive(ctx.getNetworkManager(),packet)));
        ctx.setPacketHandled(true);
    }

    static boolean supported(ServerPlayer player) {
        return player.connection!=null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void send(ServerPlayer p,Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
}
