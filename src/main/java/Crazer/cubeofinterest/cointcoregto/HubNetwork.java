package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHub;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubDeckLight;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubPower;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubTab;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubCosmetics;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork;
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
import java.util.UUID;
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
    private static final SimpleChannel DIRECTORY = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_directory"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel COSMETICS = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_cosmetics"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel ROSTER = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_roster"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel LIFT = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_lift"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel GUIDE = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_lift_guide"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel DECK_LIGHT = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_deck_light"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final SimpleChannel POWER = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":orbit_power"), () -> VERSION,
            HubNetwork::accepts, HubNetwork::accepts);
    private static final Set<Connection> PENDING = ConcurrentHashMap.newKeySet();
    public static final int HISTORY_PAGE_SIZE = 12;

    private HubNetwork() {}

    public enum Phase { ONLINE, RESTARTING, OFFLINE }

    public record Entry(String id, String name, int players, Phase phase, boolean current, boolean home, boolean route,
                        int slots, int tps10, boolean otherProfile) {
        public boolean available() {
            return route && !current && phase == Phase.ONLINE;
        }
    }

    public enum HistoryKind { CREATED, JOINED, LEFT, OWNER, SETTINGS }
    public record HistoryEvent(long row, long time, HistoryKind kind, String detail) {}
    public record HistoryPage(String team, boolean more, List<HistoryEvent> events, boolean unavailable) {}

    private static boolean accepts(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            POWER.registerMessage(0, HubOrbitPower.class, HubOrbitPower::encode, HubOrbitPower::decode,
                    (state, context) -> client(context, c -> ClientHubPower.receive(c, state)),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DECK_LIGHT.registerMessage(0, DeckPulse.class, (pulse, buf) -> {}, buf -> new DeckPulse(),
                    (pulse, context) -> client(context, ClientHubDeckLight::receive),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            LIFT.registerMessage(0, LiftFrame.class, LiftFrame::encode, LiftFrame::decode,
                    (frame, context) -> client(context, c -> ClientHubOrbitLift.receive(c, frame.pad(), frame.elapsed(), frame.preview())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            GUIDE.registerMessage(0, LiftGuide.class, LiftGuide::encode, LiftGuide::decode, HubNetwork::guide,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(0, Available.class, Available::encode, Available::decode,
                    (packet, context) -> client(context, ClientHub::available), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1, Menu.class, Menu::encode, Menu::decode,
                    (menu, context) -> client(context, connection -> ClientHub.open(connection, menu.entries(),
                            !isLobby(connection) && WorldTravelNetwork.supports(connection))),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2, Request.class, Request::encode, Request::decode, HubNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            TRANSFERS.registerMessage(0, Transfer.class, Transfer::encode, Transfer::decode,
                    (transfer, context) -> client(context,
                            connection -> ClientHub.transfer(connection, transfer.name(), transfer.address())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DIRECTORY.registerMessage(0, DirectoryRequest.class, DirectoryRequest::encode, DirectoryRequest::decode,
                    (packet, context) -> server(context, player -> HubService.menuRequest(player, packet.id(), packet.profile())),
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            DIRECTORY.registerMessage(1, Directory.class, Directory::encode, Directory::decode,
                    (packet, context) -> client(context, connection -> ClientHub.open(connection, packet.entries(), packet.travel())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DIRECTORY.registerMessage(2, HistoryRequest.class, HistoryRequest::encode, HistoryRequest::decode,
                    (packet, context) -> server(context, player -> HubService.history(player, packet.profile(), packet.before(), packet.request())),
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            DIRECTORY.registerMessage(3, HistoryResult.class, HistoryResult::encode, HistoryResult::decode,
                    (packet, context) -> client(context, connection -> ClientHub.history(connection, packet.request(), packet.page())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DIRECTORY.registerMessage(4, ProfileSelection.class, ProfileSelection::encode, ProfileSelection::decode,
                    HubNetwork::rememberProfile,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            ROSTER.registerMessage(0, HubRoster.class, HubRoster::encode, HubRoster::decode,
                    (packet, context) -> client(context, connection -> ClientHubTab.receive(connection, packet)),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            COSMETICS.registerMessage(0, CosmeticLook.class, CosmeticLook::encode, CosmeticLook::decode,
                    (look, context) -> client(context, connection -> ClientHubCosmetics.receive(connection, look.player(), look.worn())),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static void client(Supplier<NetworkEvent.Context> supplier, Consumer<Connection> action) {
        NetworkEvent.Context context = supplier.get();
        Connection connection = context.getNetworkManager();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> action.accept(connection)));
        context.setPacketHandled(true);
    }

    private record LiftFrame(HubOrbitLift pad, int elapsed, boolean preview) {
        void encode(FriendlyByteBuf buf) {
            buf.writeEnum(pad).writeByte(elapsed).writeBoolean(preview);
        }
        static LiftFrame decode(FriendlyByteBuf buf) {
            return new LiftFrame(buf.readEnum(HubOrbitLift.class), buf.readByte(), buf.readBoolean());
        }
    }

    private record DeckPulse() {}

    private record LiftGuide(HubOrbitLift pad, HubOrbitLift.Guide action) {
        void encode(FriendlyByteBuf buf) { buf.writeEnum(pad).writeEnum(action); }
        static LiftGuide decode(FriendlyByteBuf buf) {
            return new LiftGuide(buf.readEnum(HubOrbitLift.class),buf.readEnum(HubOrbitLift.Guide.class));
        }
    }

    private static void guide(LiftGuide msg, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var player = ctx.getSender();
        ctx.setPacketHandled(true);
        if (player == null) return;
        ctx.enqueueWork(() -> {
            if (player.connection.connection == ctx.getNetworkManager() && ctx.getNetworkManager().isConnected()
                    && (!player.server.isDedicatedServer() || HubService.isLobby(player.server)))
                HubOrbitLift.guide(player,msg.pad(),msg.action());
        });
    }

    public static boolean guide(Connection connection, HubOrbitLift pad, HubOrbitLift.Guide action) {
        if (connection == null || !connection.isConnected()
                || !(connection.isMemoryConnection() || GUIDE.isRemotePresent(connection))) return false;
        GUIDE.sendToServer(new LiftGuide(pad,action));
        return true;
    }

    static void power(ServerPlayer player, HubOrbitPower state) {
        if (player.connection == null) return;
        var connection = player.connection.connection;
        if (connection.isConnected() && POWER.isRemotePresent(connection))
            POWER.send(PacketDistributor.PLAYER.with(() -> player), state);
    }

    static void deckPulse(ServerPlayer player) {
        if (player.connection == null || !HubOrbitLift.station(player.level())) return;
        var connection = player.connection.connection;
        if (connection.isConnected() && (connection.isMemoryConnection() || DECK_LIGHT.isRemotePresent(connection)))
            DECK_LIGHT.send(PacketDistributor.PLAYER.with(() -> player), new DeckPulse());
    }

    static void lift(ServerPlayer player, HubOrbitLift pad, int elapsed, boolean preview) {
        if (player.connection == null) return;
        var connection = player.connection.connection;
        if (connection.isConnected() && (connection.isMemoryConnection() || LIFT.isRemotePresent(connection)))
            LIFT.send(PacketDistributor.PLAYER.with(() -> player), new LiftFrame(pad, elapsed, preview));
    }

    static void roster(ServerPlayer player, HubRoster roster) {
        if (supports(player) && ROSTER.isRemotePresent(player.connection.connection))
            ROSTER.send(PacketDistributor.PLAYER.with(() -> player), roster);
    }

    static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void availability(ServerPlayer player) {
        if (supports(player)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Available());
    }

    public static boolean hasDirectory(Connection connection) {
        return connection != null && connection.isConnected() && DIRECTORY.isRemotePresent(connection);
    }

    public static boolean isLobby(Connection connection) {
        if (connection == null || !connection.isConnected()) return false;
        var data = net.minecraftforge.network.NetworkHooks.getConnectionData(connection);
        return data != null && data.getChannels().containsKey(HubProtocol.MARKER);
    }

    static void open(ServerPlayer player, List<Entry> entries, boolean travel) {
        if (hasDirectory(player.connection.connection)) {
            DIRECTORY.send(PacketDistributor.PLAYER.with(() -> player), new Directory(entries, travel));
        } else if (supports(player)) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Menu(entries));
        }
    }

    static boolean supportsTransfer(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && TRANSFERS.isRemotePresent(player.connection.connection);
    }

    static void transfer(ServerPlayer player, String name, String address) {
        TRANSFERS.send(PacketDistributor.PLAYER.with(() -> player), new Transfer(name, address));
    }

    static void sendCosmetics(ServerPlayer viewer, UUID player, String worn) {
        if (viewer.connection != null && viewer.connection.connection.isConnected()
                && COSMETICS.isRemotePresent(viewer.connection.connection)) {
            COSMETICS.send(PacketDistributor.PLAYER.with(() -> viewer), new CosmeticLook(player, worn));
        }
    }

    private record CosmeticLook(UUID player, String worn) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(player);
            buffer.writeUtf(worn, HubCosmeticLook.MAX_LENGTH);
        }

        static CosmeticLook decode(FriendlyByteBuf buffer) {
            return new CosmeticLook(buffer.readUUID(), buffer.readUtf(HubCosmeticLook.MAX_LENGTH));
        }
    }

    public static void request(String id) {
        CHANNEL.sendToServer(new Request(id));
    }

    public static void directory(String id, String profile) {
        DIRECTORY.sendToServer(new DirectoryRequest(id, profile));
    }

    public static void selectProfile(String profile) {
        DIRECTORY.sendToServer(new ProfileSelection(profile));
    }

    public static void requestHistory(String profile, long before, int request) {
        DIRECTORY.sendToServer(new HistoryRequest(profile, before, request));
    }

    static void history(ServerPlayer player, int request, HistoryPage page) {
        if (hasDirectory(player.connection.connection))
            DIRECTORY.send(PacketDistributor.PLAYER.with(() -> player), new HistoryResult(request, page));
    }

    private static void handle(Request request, Supplier<NetworkEvent.Context> supplier) {
        server(supplier, player -> {
            if (request.id().isEmpty()) HubService.open(player);
            else HubService.go(player, request.id());
        });
    }

    private static void rememberProfile(ProfileSelection profile, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        ServerPlayer player = context.getSender();
        Connection connection = context.getNetworkManager();
        if (player == null) return;
        context.enqueueWork(() -> {
            if (supports(player) && player.connection.connection == connection) HubService.profileSelected(player, profile.profile());
        });
    }

    private static void server(Supplier<NetworkEvent.Context> supplier, Consumer<ServerPlayer> action) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        ServerPlayer player = context.getSender();
        Connection connection = context.getNetworkManager();
        if (player == null || !PENDING.add(connection)) return;
        context.enqueueWork(() -> {
            if (!supports(player) || player.connection.connection != connection || !HubService.enabled(player.server)) return;
            action.accept(player);
        }).whenComplete((unused, failure) -> PENDING.remove(connection));
    }

    private record Request(String id) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(id, 64);
        }

        static Request decode(FriendlyByteBuf buffer) {
            return new Request(readId(buffer));
        }
    }

    private static String readId(FriendlyByteBuf buffer) {
        String id = buffer.readUtf(64);
        if (!id.isEmpty() && !HubConfig.validId(id)) throw new DecoderException("Invalid Hub node ID");
        return id;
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
            writeEntries(buffer, entries, false);
        }

        static Menu decode(FriendlyByteBuf buffer) {
            return new Menu(readEntries(buffer, false));
        }
    }

    private record DirectoryRequest(String id, String profile) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(id, 64);
            buffer.writeUtf(profile, 64);
        }

        static DirectoryRequest decode(FriendlyByteBuf buffer) {
            return new DirectoryRequest(readId(buffer), readId(buffer));
        }
    }

    private record ProfileSelection(String profile) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(profile, 64);
        }

        static ProfileSelection decode(FriendlyByteBuf buffer) {
            return new ProfileSelection(readId(buffer));
        }
    }

    private record Directory(List<Entry> entries, boolean travel) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(travel);
            writeEntries(buffer, entries, true);
        }

        static Directory decode(FriendlyByteBuf buffer) {
            boolean travel = buffer.readBoolean();
            return new Directory(readEntries(buffer, true), travel);
        }
    }

    private static void writeEntries(FriendlyByteBuf buffer, List<Entry> entries, boolean extended) {
        buffer.writeVarInt(entries.size());
        for (Entry entry : entries) {
            buffer.writeUtf(entry.id(), 64);
            buffer.writeUtf(entry.name(), 64);
            buffer.writeVarInt(entry.players());
            buffer.writeEnum(entry.phase());
            buffer.writeBoolean(entry.current());
            buffer.writeBoolean(entry.home());
            buffer.writeBoolean(entry.route());
            if (extended) {
                buffer.writeVarInt(entry.slots());
                buffer.writeVarInt(entry.tps10());
                buffer.writeBoolean(entry.otherProfile());
            }
        }
    }

    private static List<Entry> readEntries(FriendlyByteBuf buffer, boolean extended) {
        int count = buffer.readVarInt();
        if (count < 0 || count > HubStore.MAX_NODES) throw new DecoderException("Invalid Hub node count");
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String id = buffer.readUtf(64);
            if (!HubConfig.validId(id)) throw new DecoderException("Invalid Hub node ID");
            entries.add(new Entry(id, buffer.readUtf(64), buffer.readVarInt(), buffer.readEnum(Phase.class),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    extended ? buffer.readVarInt() : 0, extended ? buffer.readVarInt() : 0, extended && buffer.readBoolean()));
        }
        return List.copyOf(entries);
    }

    private record HistoryRequest(String profile, long before, int request) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(profile, 64);
            buffer.writeVarLong(before);
            buffer.writeVarInt(request);
        }

        static HistoryRequest decode(FriendlyByteBuf buffer) {
            String profile = readId(buffer);
            long before = buffer.readVarLong();
            if (before < 0) throw new DecoderException("Invalid history cursor");
            return new HistoryRequest(profile, before, buffer.readVarInt());
        }
    }

    private record HistoryResult(int request, HistoryPage page) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(request);
            buffer.writeUtf(page.team(), 96);
            buffer.writeBoolean(page.more());
            buffer.writeBoolean(page.unavailable());
            buffer.writeVarInt(page.events().size());
            for (HistoryEvent event : page.events()) {
                buffer.writeVarLong(event.row());
                buffer.writeVarLong(event.time());
                buffer.writeEnum(event.kind());
                buffer.writeUtf(event.detail(), 96);
            }
        }

        static HistoryResult decode(FriendlyByteBuf buffer) {
            int request = buffer.readVarInt();
            String team = buffer.readUtf(96);
            boolean more = buffer.readBoolean();
            boolean unavailable = buffer.readBoolean();
            int count = buffer.readVarInt();
            if (count < 0 || count > HISTORY_PAGE_SIZE) throw new DecoderException("Invalid history size");
            List<HistoryEvent> events = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                events.add(new HistoryEvent(buffer.readVarLong(), buffer.readVarLong(),
                        buffer.readEnum(HistoryKind.class), buffer.readUtf(96)));
            }
            return new HistoryResult(request, new HistoryPage(team, more, List.copyOf(events), unavailable));
        }
    }
}
