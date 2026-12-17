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

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorDispatchNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_dispatch_v2"),()->"1",
            HubReactorDispatchNetwork::compatible,HubReactorDispatchNetwork::compatible);
    private static final SimpleChannel SKY=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":orbital_freight_v2"),()->"1",
            HubReactorDispatchNetwork::compatible,HubReactorDispatchNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Watch.class,Watch::encode,Watch::decode,HubReactorDispatchNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Update.class,Update::encode,Update::decode,HubReactorDispatchNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            SKY.registerMessage(0,Traffic.class,Traffic::encode,Traffic::decode,HubReactorDispatchNetwork::displayTraffic,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    record Traffic(Flights flights) {
        void encode(FriendlyByteBuf b) {
            b.writeShort(flights.normal()).writeShort(flights.expert());
        }

        static Traffic decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=4) throw new DecoderException("Invalid orbital freight length");
            try { return new Traffic(new Flights(b.readShort(),b.readShort())); }
            catch (IllegalArgumentException error) { throw new DecoderException("Invalid orbital freight",error); }
        }
    }

    static boolean supportsTraffic(ServerPlayer player) {
        var connection=player.connection.connection;
        return connection.isConnected() && SKY.isRemotePresent(connection);
    }

    static void sendTraffic(ServerPlayer player,Flights flights) {
        SKY.send(PacketDistributor.PLAYER.with(()->player),new Traffic(flights));
    }

    private static void displayTraffic(Traffic data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHub.receiveTraffic(connection,data.flights())));
        ctx.setPacketHandled(true);
    }

    record Watch(UUID window) {
        void encode(FriendlyByteBuf b) { b.writeUUID(window); }
        static Watch decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=16) throw new DecoderException("Invalid dispatch request");
            return new Watch(b.readUUID());
        }
    }

    record Update(UUID window,Panel panel) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window).writeBoolean(panel.online());
            for (Lane l:new Lane[]{panel.normal(),panel.expert()}) {
                b.writeBoolean(l.dock());
                b.writeVarLong(l.first()).writeVarLong(l.last()).writeVarInt(l.elapsed())
                        .writeVarLong(l.waiting()).writeBoolean(l.preview());
            }
            b.writeVarInt(panel.cargo().size());
            for (Cargo c:panel.cargo()) writeCargo(b,c);
        }

        static void writeCargo(FriendlyByteBuf b,Cargo c) {
            b.writeVarLong(c.id()).writeByte(c.side());
            b.writeEnum(c.project());
            b.writeUtf(c.player(),32).writeUtf(c.team(),64).writeUtf(c.resource(),128)
                    .writeVarInt(c.amount()).writeVarLong(c.time());
        }

        static Cargo readCargo(FriendlyByteBuf b) {
            return new Cargo(b.readVarLong(),b.readUnsignedByte(),b.readEnum(HubReactorChain.class),
                    b.readUtf(32),b.readUtf(64),b.readUtf(128),b.readVarInt(),b.readVarLong());
        }

        static Update decode(FriendlyByteBuf b) {
            UUID window=b.readUUID();
            boolean online=b.readBoolean();
            try {
                var lanes=new Lane[2];
                for (int i=0;i<2;i++) lanes[i]=new Lane(b.readBoolean(),b.readVarLong(),b.readVarLong(),
                        b.readVarInt(),b.readVarLong(),b.readBoolean());
                int count=b.readVarInt();
                if (count<0 || count>MAX_ROWS) throw new DecoderException("Invalid freight count");
                var rows=new ArrayList<Cargo>(count);
                for (int i=0;i<count;i++) rows.add(readCargo(b));
                if (b.isReadable()) throw new DecoderException("Trailing dispatch data");
                return new Update(window,new Panel(online,lanes[0],lanes[1],rows));
            } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
                throw new DecoderException("Invalid freight panel",error);
            }
        }
    }

    public static void request(UUID window) { CHANNEL.sendToServer(new Watch(window)); }
    static void send(ServerPlayer p,UUID window,Panel panel) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Update(window,panel));
    }

    private static void handle(Watch request,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager() && supported(ctx.getNetworkManager())
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID())==player)
                service.dispatch.subscribe(player,request.window());
        });
        ctx.setPacketHandled(true);
    }

    private static void display(Update data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubLogistics.receive(connection,data.window(),data.panel())));
        ctx.setPacketHandled(true);
    }
}
