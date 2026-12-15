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
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatchNetwork.Update.*;

/** Optional dashboard. The requesting connection is the only source of player identity. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorZenithNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_zenith"),()->"1",
            HubReactorZenithNetwork::compatible,HubReactorZenithNetwork::compatible);
    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Query.class,Query::encode,Query::decode,HubReactorZenithNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Reply.class,Reply::encode,Reply::decode,HubReactorZenithNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    record Query(UUID window,int serial,long before) {
        void encode(FriendlyByteBuf b) { b.writeUUID(window).writeInt(serial).writeLong(before); }
        static Query decode(FriendlyByteBuf b) {
            if (b.readableBytes()!=28) throw new DecoderException("Invalid Zenith request");
            var query=new Query(b.readUUID(),b.readInt(),b.readLong());
            if (query.before<0) throw new DecoderException("Invalid Zenith cursor");
            return query;
        }
    }

    record Reply(UUID window,int serial,Panel panel) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window).writeInt(serial).writeBoolean(panel!=null);
            if (panel==null) return;
            b.writeByte(panel.side());
            b.writeUtf(panel.team(),64).writeVarLong(panel.now()).writeBoolean(panel.demo());
            b.writeBoolean(panel.teamsReady()).writeBoolean(panel.more()).writeByte(panel.mine().size());
            for (var c:panel.mine()) writeCargo(b,c);
            b.writeByte(panel.goals().size());
            for (var g:panel.goals()) {
                b.writeUtf(g.resource(),128).writeVarInt(g.personal()).writeVarInt(g.paid())
                        .writeVarInt(g.network()).writeVarInt(g.remaining()).writeBoolean(g.quota()!=null);
                if (g.quota()!=null) HubReactorNetwork.DailyWire.write(b,g.quota());
                b.writeVarLong(g.eta());
            }
            b.writeVarInt(panel.ports().total()).writeByte(panel.ports().devices().size());
            for (var p:panel.ports().devices()) {
                b.writeUtf(p.dimension(),128).writeInt(p.x()).writeInt(p.y()).writeInt(p.z());
                b.writeUtf(p.tier(),16).writeEnum(p.status()).writeUtf(p.reason(),180)
                        .writeVarInt(p.ticks()).writeByte(p.parcels().size());
                for (var parcel:p.parcels()) b.writeUtf(parcel.resource(),128).writeVarInt(parcel.left()).writeVarInt(parcel.rate());
            }
        }

        private static int count(FriendlyByteBuf b,int max) {
            int n=b.readUnsignedByte();
            if (n>max) throw new DecoderException("Invalid Zenith list size");
            return n;
        }

        private static Panel readPanel(FriendlyByteBuf b) {
            int side=b.readByte();
            String team=b.readUtf(64);
            long now=b.readVarLong();
            boolean demo=b.readBoolean(),ready=b.readBoolean(),more=b.readBoolean();
            var mine=new ArrayList<HubReactorDispatch.Cargo>();
            for (int n=count(b,PAGE);n>0;n--) mine.add(readCargo(b));
            var goals=new ArrayList<Goal>();
            for (int n=count(b,HubReactorMaterial.LIMIT);n>0;n--)
                goals.add(new Goal(b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                        b.readBoolean()?HubReactorNetwork.DailyWire.read(b):null,b.readVarLong()));
            int total=b.readVarInt();
            var ports=new ArrayList<Port>();
            for (int n=count(b,MAX_PORTS);n>0;n--) {
                String dim=b.readUtf(128);
                int x=b.readInt(),y=b.readInt(),z=b.readInt();
                String tier=b.readUtf(16);
                var status=b.readEnum(Status.class);
                String reason=b.readUtf(180);
                int ticks=b.readVarInt();
                var parcels=new ArrayList<Parcel>();
                for (int i=count(b,HubReactorMaterial.LIMIT);i>0;i--)
                    parcels.add(new Parcel(b.readUtf(128),b.readVarInt(),b.readVarInt()));
                ports.add(new Port(dim,x,y,z,tier,status,reason,ticks,parcels));
            }
            return new Panel(side,team,now,demo,ready,mine,more,goals,new Ports(ports,total));
        }

        static Reply decode(FriendlyByteBuf b) {
            try {
                var reply=new Reply(b.readUUID(),b.readInt(),b.readBoolean()?readPanel(b):null);
                if (b.isReadable()) throw new DecoderException("Trailing Zenith data");
                return reply;
            } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
                throw new DecoderException("Invalid Zenith panel",error);
            }
        }
    }

    public static void request(UUID window,int serial,long before) { CHANNEL.sendToServer(new Query(window,serial,before)); }
    static void send(ServerPlayer p,Query q,Panel panel) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Reply(q.window,q.serial,panel));
    }

    private static void handle(Query q,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager() && supported(ctx.getNetworkManager())
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID())==player)
                service.dispatch.zenith(player,q);
        });
        ctx.setPacketHandled(true);
    }

    private static void display(Reply data,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubLogistics.receiveZenith(connection,data.window(),data.serial(),data.panel())));
        ctx.setPacketHandled(true);
    }
}
