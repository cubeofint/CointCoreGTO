package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.invview.InvViewSnapshotScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubInvViewNetwork {
    static final int MAX_DATA = 36_000;
    static final int MAX_ENCODED = 48_000;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:hub_inv_view"), () -> "1",
            HubInvViewNetwork::compatible, HubInvViewNetwork::compatible);

    private HubInvViewNetwork() {}

    private static boolean compatible(String version) {
        return "1".equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

    private record Snapshot(String name, String node, byte[] payload) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name, 16);
            buf.writeUtf(node, 16);
            buf.writeByteArray(payload);
        }

        static Snapshot decode(FriendlyByteBuf buf) {
            return new Snapshot(buf.readUtf(16), buf.readUtf(16), buf.readByteArray(MAX_DATA));
        }
    }

    @SubscribeEvent
    public static void register(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> CHANNEL.messageBuilder(Snapshot.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Snapshot::encode)
                .decoder(Snapshot::decode)
                .consumerMainThread((packet, context) -> {
                    var connection = context.get().getNetworkManager();
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                            InvViewSnapshotScreen.open(connection, packet.name(), packet.node(), packet.payload()));
                })
                .add());
    }

    static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && (player.connection.connection.isMemoryConnection() || CHANNEL.isRemotePresent(player.connection.connection));
    }

    static void open(ServerPlayer viewer, String name, String node, byte[] payload) {
        if (payload.length > MAX_DATA) throw new IllegalArgumentException("Invalid snapshot size");
        if (supports(viewer)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new Snapshot(name, node, payload));
    }
}
