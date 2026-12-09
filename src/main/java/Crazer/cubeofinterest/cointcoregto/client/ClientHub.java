package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientHub {
    private static Connection enabled;

    private ClientHub() {}

    public static void available(Connection connection) {
        if (connection() == connection) enabled = connection;
    }

    public static boolean available() {
        return enabled != null && enabled.isConnected() && enabled == connection();
    }

    public static void open(Connection connection, List<Entry> entries) {
        if (connection() == connection && connection.isConnected())
            Minecraft.getInstance().setScreen(new HubScreen(connection, entries));
    }

    public static void request() {
        if (available()) HubNetwork.request("");
    }

    static Connection connection() {
        var listener = Minecraft.getInstance().getConnection();
        return listener == null ? null : listener.getConnection();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        enabled = null;
    }
}
