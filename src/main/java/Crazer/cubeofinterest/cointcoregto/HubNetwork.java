package Crazer.cubeofinterest.cointcoregto;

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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel TRANSFERS = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_transfer"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final Set<Connection> PENDING = ConcurrentHashMap.newKeySet();

    private HubNetwork() {}

    public enum Phase { ONLINE, RESTARTING, OFFLINE }

    public record Entry(String id, String name, int players, Phase phase, boolean current, boolean home, boolean route) {
        public boolean available() {
            return route && !current && phase == Phase.ONLINE;
        }
    }

    private static boolean accepts(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Available.class, Available::encode, Available::decode,
                    (packet, context) -> client(context, ClientHub::available), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1, Menu.class, Menu::encode, Menu::decode,
                    (menu, context) -> client(context, connection -> ClientHub.open(connection, menu.entries())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2, Request.class, Request::encode, Request::decode, HubNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            TRANSFERS.registerMessage(0, Transfer.class, Transfer::encode, Transfer::decode,
                    (transfer, context) -> client(context,
                            connection -> ClientHub.transfer(connection, transfer.name(), transfer.address())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static void client(Supplier<NetworkEvent.Context> supplier, Consumer<Connection> action) {
        NetworkEvent.Context context = supplier.get();
        Connection connection = context.getNetworkManager();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> action.accept(connection)));
        context.setPacketHandled(true);
    }

    static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void availability(ServerPlayer player) {
        if (supports(player)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Available());
    }

    static void open(ServerPlayer player, List<Entry> entries) {
        if (supports(player)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Menu(entries));
    }

    static boolean supportsTransfer(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && TRANSFERS.isRemotePresent(player.connection.connection);
    }

    static void transfer(ServerPlayer player, String name, String address) {
        TRANSFERS.send(PacketDistributor.PLAYER.with(() -> player), new Transfer(name, address));
    }

    public static void request(String id) {
        CHANNEL.sendToServer(new Request(id));
    }

    private static void handle(Request request, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        ServerPlayer player = context.getSender();
        Connection connection = context.getNetworkManager();
        if (player == null || !PENDING.add(connection)) return;
        context.enqueueWork(() -> {
            if (!supports(player) || player.connection.connection != connection || !HubService.enabled(player.server)) return;
            if (request.id().isEmpty()) HubService.open(player);
            else HubService.go(player, request.id());
        }).whenComplete((unused, failure) -> PENDING.remove(connection));
    }

    private record Request(String id) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(id, 64);
        }

        static Request decode(FriendlyByteBuf buffer) {
            String id = buffer.readUtf(64);
            if (!id.isEmpty() && !HubConfig.validId(id)) throw new DecoderException("Invalid Hub node ID");
            return new Request(id);
        }
    }

    private record Available() {
        void encode(FriendlyByteBuf buffer) {}
        static Available decode(FriendlyByteBuf buffer) { return new Available(); }
    }

    private record Transfer(String name, String address) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(name, 64);
            buffer.writeUtf(address, 255);
        }

        static Transfer decode(FriendlyByteBuf buffer) {
            return new Transfer(buffer.readUtf(64), buffer.readUtf(255));
        }
    }

    private record Menu(List<Entry> entries) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(entries.size());
            for (Entry entry : entries) {
                buffer.writeUtf(entry.id(), 64);
                buffer.writeUtf(entry.name(), 64);
                buffer.writeVarInt(entry.players());
                buffer.writeEnum(entry.phase());
                buffer.writeBoolean(entry.current());
                buffer.writeBoolean(entry.home());
                buffer.writeBoolean(entry.route());
            }
        }

        static Menu decode(FriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > HubStore.MAX_NODES) throw new DecoderException("Invalid Hub node count");
            List<Entry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String id = buffer.readUtf(64);
                if (!HubConfig.validId(id)) throw new DecoderException("Invalid Hub node ID");
                entries.add(new Entry(id, buffer.readUtf(64), buffer.readVarInt(), buffer.readEnum(Phase.class),
                        buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));
            }
            return new Menu(List.copyOf(entries));
        }
    }
}
