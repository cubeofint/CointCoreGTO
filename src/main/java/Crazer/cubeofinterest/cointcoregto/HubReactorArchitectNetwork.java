package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorSelection;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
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

/** Only the server reads the original blocks. Clients exchange bounded coordinates and catalogue metadata. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorArchitectNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_architect"),()->"1",
            HubReactorArchitectNetwork::accepts,HubReactorArchitectNetwork::accepts);

    private static boolean accepts(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection c) { return c!=null && CHANNEL.isRemotePresent(c); }
    public static final int CAPACITY=24;

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubReactorArchitectNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Panel.class,Panel::encode,Panel::decode,HubReactorArchitectNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Selection.class,Selection::encode,Selection::decode,HubReactorArchitectNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static final class Wire {
        private static void pos(FriendlyByteBuf b,BlockPos p) { b.writeInt(p.getX()).writeInt(p.getY()).writeInt(p.getZ()); }
        private static BlockPos pos(FriendlyByteBuf b) { return new BlockPos(b.readInt(),b.readInt(),b.readInt()); }
        private static BlockPos point(FriendlyByteBuf b) { return b.readBoolean()?pos(b):null; }
        private static void point(FriendlyByteBuf b,BlockPos p) { b.writeBoolean(p!=null);if (p!=null) pos(b,p); }
        private static UUID uuid(FriendlyByteBuf b) { return b.readBoolean()?b.readUUID():null; }
        private static void uuid(FriendlyByteBuf b,UUID id) { b.writeBoolean(id!=null);if(id!=null)b.writeUUID(id); }
        private static int rotation(FriendlyByteBuf b) {
            int n=b.readUnsignedByte();
            if (n>3) throw new DecoderException("Invalid rotation");
            return n;
        }
        private static void end(FriendlyByteBuf b) {
            if (b.isReadable()) throw new DecoderException("Trailing architect data");
        }
    }

    public enum Action { OPEN, SAVE, CHECK, BIND, PAUSE, RESUME, REMOVE, DELETE, CLEAR, TOOL, EDIT, FIRST, SECOND, TARGET }

    public record Request(Action action,UUID id,String name,HubReactorChain project,BlockPos center,int turns,UUID token) {
        public static Request simple(Action action,BlockPos p) {
            return new Request(action,null,"",HubReactorChain.GATE,p,0,null);
        }
        void encode(FriendlyByteBuf b) {
            b.writeEnum(action);Wire.uuid(b,id);b.writeUtf(name,40);b.writeEnum(project);Wire.pos(b,center);b.writeByte(turns);Wire.uuid(b,token);
        }
        static Request decode(FriendlyByteBuf b) {
            var r=new Request(b.readEnum(Action.class),Wire.uuid(b),b.readUtf(40),b.readEnum(HubReactorChain.class),
                    Wire.pos(b),Wire.rotation(b),Wire.uuid(b));
            Wire.end(b);
            return r;
        }
    }

    public record Card(UUID id,String name,HubReactorChain project,int width,int height,int depth,int blocks,
                       boolean mounted,boolean paused,boolean removing,BlockPos center,int turns,String status) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(id).writeUtf(name,40).writeEnum(project);
            b.writeByte(width).writeByte(height).writeByte(depth);b.writeVarInt(blocks);
            b.writeBoolean(mounted).writeBoolean(paused).writeBoolean(removing);
            Wire.pos(b,center);b.writeByte(turns);b.writeUtf(status,180);
        }
        static Card decode(FriendlyByteBuf b) {
            return new Card(b.readUUID(),b.readUtf(40),b.readEnum(HubReactorChain.class),b.readUnsignedByte(),
                    b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt(),b.readBoolean(),b.readBoolean(),
                    b.readBoolean(),Wire.pos(b),Wire.rotation(b),b.readUtf(180));
        }
    }

    public record Panel(BlockPos first,BlockPos second,BlockPos target,List<Card> cards,UUID selected,UUID token,
                        String message,boolean capture) {
        void encode(FriendlyByteBuf b) {
            Wire.point(b,first);Wire.point(b,second);Wire.point(b,target);b.writeVarInt(cards.size());
            for (var card:cards) card.encode(b);
            Wire.uuid(b,selected);Wire.uuid(b,token);b.writeUtf(message,320).writeBoolean(capture);
        }
        static Panel decode(FriendlyByteBuf b) {
            var a=Wire.point(b);var z=Wire.point(b);var base=Wire.point(b);
            int n=b.readVarInt();
            if(n<0 || n>CAPACITY) throw new DecoderException("Bad library size");
            var list=new ArrayList<Card>(n);
            for (int i=0;i<n;i++) list.add(Card.decode(b));
            var p=new Panel(a,z,base,List.copyOf(list),Wire.uuid(b),Wire.uuid(b),b.readUtf(320),b.readBoolean());
            Wire.end(b);
            return p;
        }
    }

    public record Selection(BlockPos first,BlockPos second,boolean close) {
        void encode(FriendlyByteBuf b) { Wire.point(b,first);Wire.point(b,second);b.writeBoolean(close); }
        static Selection decode(FriendlyByteBuf b) {
            var s=new Selection(Wire.point(b),Wire.point(b),b.readBoolean());Wire.end(b);return s;
        }
    }

    public static void request(Request req) { CHANNEL.sendToServer(req); }
    static void send(ServerPlayer player,Object packet) {
        if (supported(player.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
    private static void handle(Request request,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && service.architect!=null && player.connection.connection==ctx.getNetworkManager()
                    && player.server.getPlayerList().getPlayer(player.getUUID())==player
                    && HubReactorCommands.admin(player.createCommandSourceStack()))
                service.architect.handle(player,request);
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Object packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorSelection.receive(connection,packet)));
        ctx.setPacketHandled(true);
    }
}
