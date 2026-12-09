package Crazer.cubeofinterest.cointcoregto.cards;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.cards.client.ClientCards;
import net.minecraft.network.Connection;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CardNetwork {
    private static final String VERSION = "1";
    private static final Set<Connection> PENDING = ConcurrentHashMap.newKeySet();
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":cards"), () -> VERSION,
            CardNetwork::accepts, CardNetwork::accepts);

    private CardNetwork() {}

    private static boolean accepts(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, PacketCardAction.class, PacketCardAction::encode, PacketCardAction::decode,
                    (action, ctx) -> onServer(ctx, player -> CardTables.act(player, action.session(), action.action(),
                            action.index(), action.suit(), action.revision())), Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1, PacketTableAction.class, PacketTableAction::encode, PacketTableAction::decode,
                    (action, ctx) -> onServer(ctx, player -> TableGames.act(player, action)), Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(2, PacketCardState.class, PacketCardState::encode, PacketCardState::decode,
                    (state, ctx) -> onClient(ctx, connection -> ClientCards.receive(connection, state)), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(3, PacketTableState.class, PacketTableState::encode, PacketTableState::decode,
                    (state, ctx) -> onClient(ctx, connection -> ClientCards.receive(connection, state)), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static void onServer(Supplier<NetworkEvent.Context> supplier, Consumer<ServerPlayer> action) {
        NetworkEvent.Context context = supplier.get();
        Connection connection = context.getNetworkManager();
        if (PENDING.add(connection)) {
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (supports(player) && player.connection.connection == connection) action.accept(player);
            }).whenComplete((unused, failure) -> PENDING.remove(connection));
        }
        context.setPacketHandled(true);
    }

    private static void onClient(Supplier<NetworkEvent.Context> supplier, Consumer<Connection> action) {
        NetworkEvent.Context context = supplier.get();
        Connection connection = context.getNetworkManager();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> action.accept(connection)));
        context.setPacketHandled(true);
    }

    static boolean supports(ServerPlayer player) {
        return player != null && player.connection != null && supports(player.connection.connection);
    }

    public static boolean supports(Connection connection) {
        return connection != null && connection.isConnected() && CHANNEL.isRemotePresent(connection);
    }

    static void send(ServerPlayer player, Object state) {
        if (supports(player)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state);
    }

    public static void send(PacketCardAction action) {
        CHANNEL.sendToServer(action);
    }

    public static void send(PacketTableAction action) {
        CHANNEL.sendToServer(action);
    }
}
