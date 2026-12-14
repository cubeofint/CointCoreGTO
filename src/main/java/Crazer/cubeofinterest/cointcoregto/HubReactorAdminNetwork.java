package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorAdmin;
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
import java.util.UUID;
import java.util.Optional;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorAdminNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_admin_v2"),()->"1",
            HubReactorAdminNetwork::compatible,HubReactorAdminNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubReactorAdminNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(2,Control.class,Control::encode,Control::decode,HubReactorAdminNetwork::control,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Reply.class,Reply::encode,Reply::decode,HubReactorAdminNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    /** Null draft means load. The caller cannot select a hub, an author, a stage or a receipt. */
    public record Request(boolean demo, long revision, HubReactorRules draft) {
        public Request {
            if (revision<0) throw new DecoderException("Bad project revision");
        }
        void encode(FriendlyByteBuf b) {
            b.writeBoolean(demo);
            b.writeVarLong(revision);
            b.writeUtf(draft==null?"":draft.serialize(),HubReactorRules.MAX_BYTES);
        }
        static Request decode(FriendlyByteBuf b) {
            boolean demo=b.readBoolean();
            long revision=b.readVarLong();
            String data=b.readUtf(HubReactorRules.MAX_BYTES);
            if (b.isReadable()) throw new DecoderException("Unexpected project data");
            return new Request(demo,revision,data.isEmpty()?null:HubReactorRules.parse(data));
        }
    }

    public record Control(UUID token,int index) {
        void encode(FriendlyByteBuf b) { b.writeUUID(token); b.writeByte(index); }
        static Control decode(FriendlyByteBuf b) { return new Control(b.readUUID(),b.readUnsignedByte()); }
    }
    public record Options(UUID token,String status,List<String> labels) {
        public Options { labels=List.copyOf(labels); }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(token);
            b.writeUtf(status,128);
            b.writeByte(labels.size());
            for (var label:labels) b.writeUtf(label,96);
        }
        static Options decode(FriendlyByteBuf b) {
            UUID id=b.readUUID();
            String text=b.readUtf(128);
            int size=b.readUnsignedByte();
            if (size>3) throw new DecoderException("Bad project action list");
            var list=new java.util.ArrayList<String>();
            for (int i=0;i<size;i++) list.add(b.readUtf(96));
            return new Options(id,text,list);
        }
    }

    public enum Kind { ALLOW, DENY, OPEN, SAVED, ERROR }
    public record Reply(Kind kind, boolean demo, long revision, int completed, HubReactorRules rules, String error,Options options) {
        public Reply(Kind kind,boolean demo,long revision,int completed,HubReactorRules rules,String error) {
            this(kind,demo,revision,completed,rules,error,null);
        }
        static Reply message(Kind kind,String text) { return new Reply(kind,false,0,0,null,text); }
        void encode(FriendlyByteBuf b) {
            b.writeEnum(kind);
            b.writeBoolean(demo);
            b.writeVarLong(revision);
            b.writeByte(completed);
            b.writeUtf(rules==null?"":rules.serialize(),HubReactorRules.MAX_BYTES);
            b.writeUtf(error,320);
            b.writeBoolean(options!=null);
            if (options!=null) options.encode(b);
        }
        static Reply decode(FriendlyByteBuf b) {
            var kind=b.readEnum(Kind.class);
            boolean demo=b.readBoolean();
            long revision=b.readVarLong();
            int done=b.readUnsignedByte();
            String text=b.readUtf(HubReactorRules.MAX_BYTES);
            if (revision<0 || done>HubReactorChain.ALL.size() ||
                    (kind==Kind.OPEN || kind==Kind.SAVED)==text.isEmpty()) throw new DecoderException("Bad editor reply");
            return new Reply(kind,demo,revision,done,text.isEmpty()?null:HubReactorRules.parse(text),b.readUtf(320),
                    b.readBoolean()?Options.decode(b):null);
        }
    }
    static void send(ServerPlayer player,Reply reply) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),reply);
    }
    public static void request(Request req) { CHANNEL.sendToServer(req); }
    public static void request(Control req) { CHANNEL.sendToServer(req); }
    private static void control(Control control,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager())
                service.admin.control(service,player,control);
        });
        ctx.setPacketHandled(true);
    }

    private static void handle(Request request, Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && player.connection.connection==ctx.getNetworkManager())
                service.admin.handle(service,player,request);
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Reply reply,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorAdmin.receive(connection,reply)));
        ctx.setPacketHandled(true);
    }
}
