package Crazer.cubeofinterest.cointcoregto.invview;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class InvViewNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CointCoreGTO.MODID, "inv_view"),
            () -> PROTOCOL,
            InvViewNetwork::compatible,
            InvViewNetwork::compatible
    );
    private static boolean registered;

    private InvViewNetwork() {
    }

    private static boolean compatible(String version) {
        return PROTOCOL.equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

    static boolean supports(ServerPlayer viewer) {
        return viewer.connection != null && (viewer.connection.connection.isMemoryConnection()
                || CHANNEL.isRemotePresent(viewer.connection.connection));
    }

    public static void register() {
        if (registered) {
            return;
        }
        CHANNEL.messageBuilder(InvViewSwitchPacket.class, 0)
                .encoder(InvViewSwitchPacket::encode)
                .decoder(InvViewSwitchPacket::decode)
                .consumerMainThread(InvViewSwitchPacket::handle)
                .add();
        registered = true;
    }
}
