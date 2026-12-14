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

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.*;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorGridNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_grid"), () -> "1",
            HubReactorGridNetwork::compatible, HubReactorGridNetwork::compatible);
    private HubReactorGridNetwork() {}
    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection connection) { return CHANNEL.isRemotePresent(connection); }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0,Vote.class,Vote::encode,Vote::decode,HubReactorGridNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Update.class,Update::encode,Update::decode,HubReactorGridNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Mining.class,Mining::encode,Mining::decode,HubReactorGridNetwork::prediction,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public record Vote(UUID window, long round, Bonus choice) {
        public Vote {
            if (round < 0) throw new DecoderException("Invalid poll");
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeVarLong(round);
            b.writeEnum(choice);
        }
        static Vote decode(FriendlyByteBuf b) {
            return new Vote(b.readUUID(),b.readVarLong(),b.readEnum(Bonus.class));
        }
    }

    public enum Kind { SYNC, OPEN, SAVED, REJECTED }
    public record Update(UUID window, Kind kind, Panel panel) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeEnum(kind);
            b.writeBoolean(panel != null);
            if (panel == null) return;
            b.writeVarLong(panel.round());
            b.writeEnum(panel.phase());
            b.writeVarInt(panel.remaining());
            b.writeVarInt(panel.counts().speed());
            b.writeVarInt(panel.counts().economy());
            b.writeVarInt(panel.counts().mining());
            b.writeBoolean(panel.mine() != null);
            if (panel.mine() != null) b.writeEnum(panel.mine());
            if (panel.rules()!=null) b.writeUtf(panel.rules().serialize(),HubReactorRules.MAX_BYTES);
        }
        static Update decode(FriendlyByteBuf b) {
            var window = b.readUUID();
            var kind = b.readEnum(Kind.class);
            if (!b.readBoolean()) return new Update(window, kind, null);
            return new Update(window,kind,new Panel(b.readVarLong(),b.readEnum(Phase.class),b.readVarInt(),
                    new Counts(b.readVarInt(),b.readVarInt(),b.readVarInt()),b.readBoolean() ? b.readEnum(Bonus.class) : null,
                    b.isReadable()?HubReactorRules.parse(b.readUtf(HubReactorRules.MAX_BYTES)):null));
        }
    }

    record Mining(int millis,int percent) {
        Mining(int millis) { this(millis,25); }
        Mining {
            if (millis < 0 || millis > 15000 || percent<0 || percent>200) throw new DecoderException("Invalid grid heartbeat");
        }
        void encode(FriendlyByteBuf b) { b.writeVarInt(millis); if (percent!=25) b.writeVarInt(percent); }
        static Mining decode(FriendlyByteBuf b) { return new Mining(b.readVarInt(),b.isReadable()?b.readVarInt():25); }
    }

    public static void vote(Vote vote) { CHANNEL.sendToServer(vote); }
    static void send(ServerPlayer p, Update data) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),data);
    }
    static void mining(ServerPlayer player, int millis,int percent) {
        if (supported(player.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),new Mining(millis,percent));
    }
    private static void handle(Vote vote, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            var service = HubReactor.get(player.server);
            if (service != null && player.connection.connection == ctx.getNetworkManager()
                    && supported(ctx.getNetworkManager()) && player.connection.connection.isConnected()
                    && player.server.getPlayerList().getPlayer(player.getUUID()) == player)
                service.views.vote(player,service,vote);
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Update data, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection,data)));
        ctx.setPacketHandled(true);
    }
    private static void prediction(Mining data, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.mining(connection,data.millis,data.percent)));
        ctx.setPacketHandled(true);
    }
}
