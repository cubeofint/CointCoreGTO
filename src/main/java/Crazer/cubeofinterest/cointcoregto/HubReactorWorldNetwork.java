package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorAdmin;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorWorld;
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

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Optional hub extension. Older clients see the vanilla structure and retain the existing project UI. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorWorldNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_site_v2"),()->"2",
            HubReactorWorldNetwork::compatible,HubReactorWorldNetwork::compatible);

    private static boolean compatible(String v) { return "2".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection c) { return c!=null && CHANNEL.isRemotePresent(c); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubReactorWorldNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Reply.class,Reply::encode,Reply::decode,HubReactorWorldNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,State.class,State::encode,State::decode,HubReactorWorldNetwork::update,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static final class Wire {
        private static void write(FriendlyByteBuf b, BlockPos p, int turns) {
            // Do not truncate administrator input using packed BlockPos coordinates.
            b.writeInt(p.getX()).writeInt(p.getY()).writeInt(p.getZ()).writeByte(turns);
        }
        private static BlockPos read(FriendlyByteBuf b) { return new BlockPos(b.readInt(),b.readInt(),b.readInt()); }
        private static UUID token(FriendlyByteBuf b) { return b.readBoolean()?b.readUUID():null; }
        private static int layout(FriendlyByteBuf b) {
            int layout=b.readInt();
            if (HubReactorShell.saved(layout)==null) throw new DecoderException("Unknown hub reactor layout");
            return layout;
        }
        private static void finish(FriendlyByteBuf b,int turns) {
            if (b.isReadable() || turns>3) throw new DecoderException("Invalid hub site packet");
        }
    }

    public enum Action { STATUS, CHECK, BIND, PAUSE, RESUME, REMOVE }

    public record Request(Action action, BlockPos center, int turns, UUID token) {
        void encode(FriendlyByteBuf b) {
            b.writeEnum(action);
            Wire.write(b,center,turns);
            b.writeBoolean(token!=null);
            if (token!=null) b.writeUUID(token);
        }
        static Request decode(FriendlyByteBuf b) {
            var req=new Request(b.readEnum(Action.class),Wire.read(b),b.readUnsignedByte(),Wire.token(b));
            Wire.finish(b,req.turns);
            return req;
        }
    }

    public record Reply(boolean bound, boolean paused, BlockPos center, int turns, UUID token, String message,
                        int layout) implements HubReactorShell.Sized {
        /** The existing layout id selects the exact immutable palette and geometry used by the hub. */
        public java.util.List<HubReactorBlueprint.Part> previewParts() {
            return HubReactorShell.saved(layout).parts;
        }

        public Reply(boolean bound, boolean paused, BlockPos center, int turns, UUID token, String message) {
            this(bound,paused,center,turns,token,message,bound?HubReactorShell.CLASSIC.layout:HubReactorShell.AURORA.layout);
        }
        void encode(FriendlyByteBuf b) {
            b.writeBoolean(bound).writeBoolean(paused);
            Wire.write(b,center,turns);
            b.writeBoolean(token!=null);
            if (token!=null) b.writeUUID(token);
            b.writeUtf(message,320).writeInt(layout);
        }
        static Reply decode(FriendlyByteBuf b) {
            var reply=new Reply(b.readBoolean(),b.readBoolean(),Wire.read(b),b.readUnsignedByte(),
                    Wire.token(b),b.readUtf(320),Wire.layout(b));
            Wire.finish(b,reply.turns);
            return reply;
        }
    }

    public record State(boolean active, BlockPos center, int turns, int normal, int expert,
                        boolean built, int launch, boolean paused, boolean occupied, int layout) implements HubReactorShell.Sized {
        public State(boolean active, BlockPos center, int turns, int normal, int expert,
                     boolean built, int launch, boolean paused, boolean occupied) {
            this(active,center,turns,normal,expert,built,launch,paused,occupied,HubReactorShell.CLASSIC.layout);
        }
        static final State HIDDEN=new State(false,BlockPos.ZERO,0,0,0,false,-1,false,false);
        void encode(FriendlyByteBuf b) {
            b.writeBoolean(active);
            Wire.write(b,center,turns);
            b.writeShort(normal).writeShort(expert).writeBoolean(built).writeInt(launch).writeBoolean(paused).writeBoolean(occupied)
                    .writeInt(layout);
        }
        static State decode(FriendlyByteBuf b) {
            var state=new State(b.readBoolean(),Wire.read(b),b.readUnsignedByte(),b.readUnsignedShort(),
                    b.readUnsignedShort(),b.readBoolean(),b.readInt(),b.readBoolean(),b.readBoolean(),Wire.layout(b));
            Wire.finish(b,state.turns);
            if (state.normal>10000 || state.expert>10000 || state.launch < -1 || state.launch>HubReactorLaunch.DURATION)
                throw new DecoderException("Invalid hub reactor progress");
            return state;
        }
    }

    public static void request(Request req) { CHANNEL.sendToServer(req); }
    static void send(ServerPlayer player, Object data) {
        if (supported(player.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->player),data);
    }

    private static void handle(Request request, Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->{
            var service=HubReactor.get(player.server);
            if (service!=null && service.installation!=null && player.connection.connection==ctx.getNetworkManager()
                    && player.server.getPlayerList().getPlayer(player.getUUID())==player
                    && HubReactorCommands.admin(player.createCommandSourceStack()))
                service.installation.handle(service,player,request);
        });
        ctx.setPacketHandled(true);
    }

    private static void display(Reply reply,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorAdmin.siteReply(connection,reply)));
        ctx.setPacketHandled(true);
    }

    private static void update(State state,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorWorld.receive(connection,state)));
        ctx.setPacketHandled(true);
    }
}
