package Crazer.cubeofinterest.cointcoregto.worldtravel;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubService;
import Crazer.cubeofinterest.cointcoregto.worldtravel.client.WorldTravelClient;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WorldTravelNetwork {
    private static final String VERSION = "1";
    private static final int DETAIL_LENGTH = 768;
    private static final Set<Connection> PENDING = ConcurrentHashMap.newKeySet();
    private static final Map<Connection, Long> LAST_OPEN = new WeakHashMap<>();
    private static final Map<Connection, Long> LAST_TRAVEL = new WeakHashMap<>();
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CointCoreGTO.MODID, "world_travel"), () -> VERSION,
            WorldTravelNetwork::acceptsVersion, WorldTravelNetwork::acceptsVersion);
    private static GameRoutes gameRoutes;

    private WorldTravelNetwork() {}

    @FunctionalInterface
    interface GameRoutes {
        void handle(ServerPlayer player, String id, ResourceLocation dimension);
    }

    static void setGameRoutes(GameRoutes routes) {
        gameRoutes = routes;
    }

    public enum Status { OPEN, LOCKED, UNAVAILABLE }

    public record Entry(String id, String name, int tier, ResourceLocation dimension, Status status, String detail) {}

    private static boolean acceptsVersion(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Request.class, Request::encode, Request::decode, Request::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1, Menu.class, Menu::encode, Menu::decode, Menu::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public static boolean supports(Connection connection) {
        return connection != null && connection.isConnected() && CHANNEL.isRemotePresent(connection);
    }

    public static void requestOpen() {
        CHANNEL.sendToServer(new Request(null, null));
    }

    public static void requestTravel(Entry entry) {
        CHANNEL.sendToServer(new Request(entry.id, entry.dimension));
    }

    static void show(ServerPlayer player, List<Entry> entries) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Menu(entries));
    }

    private static ResourceLocation readDimension(FriendlyByteBuf buffer) {
        ResourceLocation dimension = ResourceLocation.tryParse(buffer.readUtf(WorldTravelSavedData.DIMENSION_LENGTH));
        if (dimension == null) throw new DecoderException("Invalid world travel dimension");
        return dimension;
    }

    private record Request(String id, ResourceLocation dimension) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(id != null);
            if (id == null) return;
            buffer.writeUtf(id, WorldTravelSavedData.ID_LENGTH);
            buffer.writeUtf(dimension.toString(), WorldTravelSavedData.DIMENSION_LENGTH);
        }

        static Request decode(FriendlyByteBuf buffer) {
            if (!buffer.readBoolean()) return new Request(null, null);
            return new Request(buffer.readUtf(WorldTravelSavedData.ID_LENGTH), readDimension(buffer));
        }

        void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            if (PENDING.add(connection)) {
                context.enqueueWork(() -> execute(context.getSender(), connection))
                        .whenComplete((unused, failure) -> PENDING.remove(connection));
            }
            context.setPacketHandled(true);
        }

        private void execute(ServerPlayer player, Connection connection) {
            if (player == null || !supports(connection) || player.connection.connection != connection) return;
            Map<Connection, Long> lastRequests = id == null ? LAST_OPEN : LAST_TRAVEL;
            long now = System.nanoTime();
            Long last = lastRequests.get(connection);
            if (last != null && now - last < TimeUnit.MILLISECONDS.toNanos(300)) return;
            lastRequests.put(connection, now);
            if (HubService.isLobby(player.server)) {
                if (id == null) HubService.open(player);
            } else if (gameRoutes != null) {
                gameRoutes.handle(player, id, dimension);
            }
        }
    }

    private record Menu(List<Entry> entries) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(entries.size());
            for (Entry entry : entries) {
                buffer.writeUtf(entry.id, WorldTravelSavedData.ID_LENGTH);
                buffer.writeUtf(entry.name, WorldTravelSavedData.NAME_LENGTH);
                buffer.writeVarInt(entry.tier);
                buffer.writeUtf(entry.dimension.toString(), WorldTravelSavedData.DIMENSION_LENGTH);
                buffer.writeEnum(entry.status);
                String detail = entry.detail;
                if (detail.length() > DETAIL_LENGTH) detail = detail.substring(0, DETAIL_LENGTH - 1) + "…";
                buffer.writeUtf(detail, DETAIL_LENGTH);
            }
        }

        static Menu decode(FriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > WorldTravelSavedData.MAX_DESTINATIONS) throw new DecoderException("Invalid travel menu size");
            List<Entry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                entries.add(new Entry(buffer.readUtf(WorldTravelSavedData.ID_LENGTH), buffer.readUtf(WorldTravelSavedData.NAME_LENGTH),
                        buffer.readVarInt(), readDimension(buffer), buffer.readEnum(Status.class), buffer.readUtf(DETAIL_LENGTH)));
            }
            return new Menu(List.copyOf(entries));
        }

        void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> WorldTravelClient.receive(connection, entries)));
            context.setPacketHandled(true);
        }
    }
}
