package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor;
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

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.*;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorExpeditionNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_expedition"), () -> "1",
            HubReactorExpeditionNetwork::compatible, HubReactorExpeditionNetwork::compatible);
    private HubReactorExpeditionNetwork() {}
    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubReactorExpeditionNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Update.class,Update::encode,Update::decode,HubReactorExpeditionNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    /** Zero amount selects a route. A positive amount loads a slot of the winning manifest. */
    public record Request(UUID window, UUID mission, int sequence, int index, int amount) {
        public Request {
            if (sequence<0 || index<0 || index>=(amount==0 ? 3 : HubReactorMaterial.LIMIT) || amount<0 || amount>64)
                throw new DecoderException("Invalid expedition action");
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeUUID(mission);
            b.writeVarInt(sequence);
            b.writeVarInt(index);
            b.writeVarInt(amount);
        }
        static Request decode(FriendlyByteBuf b) {
            return new Request(b.readUUID(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarInt());
        }
    }

    public record Update(UUID window, boolean open, Panel panel, List<Integer> stock) {
        public Update(UUID window,boolean open,Panel panel) { this(window,open,panel,List.of()); }
        public Update {
            stock=List.copyOf(stock);
            if (!stock.isEmpty() && (panel==null || stock.size()!=panel.size() || stock.stream().anyMatch(n->n<0)))
                throw new DecoderException("Invalid cargo stock");
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeBoolean(open);
            b.writeBoolean(panel!=null);
            if (panel==null) return;
            b.writeUUID(panel.mission());
            b.writeVarLong(panel.round());
            b.writeEnum(panel.phase());
            b.writeVarInt(panel.left());
            if (panel.route()!=null) b.writeEnum(panel.route());
            b.writeBoolean(panel.mine()!=null);
            if (panel.mine()!=null) b.writeEnum(panel.mine());
            panel.votes().forEach(b::writeVarInt);
            if (panel.size()!=3 || !stock.isEmpty()) {
                b.writeVarInt(-1);
                b.writeByte(panel.size());
                b.writeBoolean(!stock.isEmpty());
                stock.forEach(b::writeVarInt);
            }
            panel.amounts().forEach(b::writeVarInt);
            if (panel.rules()!=null) b.writeUtf(panel.rules().serialize(),HubReactorRules.MAX_BYTES);
        }
        static Update decode(FriendlyByteBuf b) {
            var window=b.readUUID();
            boolean open=b.readBoolean();
            if (!b.readBoolean()) return new Update(window,open,null);
            UUID mission=b.readUUID();
            long round=b.readVarLong();
            Phase phase=b.readEnum(Phase.class);
            int left=b.readVarInt();
            Route route=phase==Phase.VOTE ? null : b.readEnum(Route.class);
            Route mine=b.readBoolean() ? b.readEnum(Route.class) : null;
            var votes=List.of(b.readVarInt(),b.readVarInt(),b.readVarInt());
            var amounts=new java.util.ArrayList<Integer>();
            var stock=new java.util.ArrayList<Integer>();
            int first=b.readVarInt(), size=3;
            if (first==-1) {
                size=b.readUnsignedByte();
                if (size<1 || size>HubReactorMaterial.LIMIT) throw new DecoderException("Invalid cargo size");
                if (b.readBoolean()) for (int i=0;i<size;i++) stock.add(b.readVarInt());
            } else amounts.add(first);
            while (amounts.size()<2*size) amounts.add(b.readVarInt());
            return new Update(window,open,new Panel(mission,round,phase,left,route,mine,votes,amounts,
                    b.isReadable()?HubReactorRules.parse(b.readUtf(HubReactorRules.MAX_BYTES)):null),stock);
        }
    }

    public static void request(Request req) { CHANNEL.sendToServer(req); }
    static void send(ServerPlayer p, Update data) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),data);
    }
    private static void handle(Request request, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            var service = HubReactor.get(player.server);
            if (service != null && player.connection.connection == ctx.getNetworkManager()
                    && supported(ctx.getNetworkManager()) && player.connection.connection.isConnected()
                    && player.server.getPlayerList().getPlayer(player.getUUID()) == player)
                service.views.expedition(player,service,request);
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Update data, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection,data)));
        ctx.setPacketHandled(true);
    }
}
