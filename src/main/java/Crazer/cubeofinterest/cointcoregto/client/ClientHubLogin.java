package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubProtocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientHubLogin {
    private static final AtomicReference<ServerData> EXPECTED = new AtomicReference<>();
    private static final Map<Connection, Boolean> TRAVEL = Collections.synchronizedMap(new WeakHashMap<>());

    private ClientHubLogin() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(HubProtocol::registerMarker);
    }

    static void expect(ServerData target) {
        EXPECTED.set(target);
    }

    public static boolean openLobby(Screen parent) {
        String address = lobbyAddress();
        if (address.isEmpty() || !ServerAddress.isValidAddress(address)) return false;
        ServerData target = new ServerData("COINT GTO Hub", address, false);
        expect(target);
        ConnectScreen.startConnecting(parent, Minecraft.getInstance(), ServerAddress.parseString(address), target, false);
        return true;
    }

    static String profileNode() {
        String node = System.getProperty("cointcoregto.hub.profile", "");
        return node.matches("[a-zA-Z0-9._-]{1,64}") ? node : "";
    }

    public static void attach(Connection connection, ServerData target) {
        if (target != null && (EXPECTED.compareAndSet(target, null) || configuredLobby(target.ip))) {
            // Forge can construct the login listener before Netty has attached a channel.
            TRAVEL.put(connection, true);
        }
    }

    private static String lobbyAddress() {
        return System.getProperty("cointcoregto.hub.address", "").strip();
    }

    private static boolean configuredLobby(String address) {
        String configured = lobbyAddress();
        if (configured.isEmpty() || !ServerAddress.isValidAddress(configured) || !ServerAddress.isValidAddress(address)) return false;
        ServerAddress lobby = ServerAddress.parseString(configured);
        ServerAddress server = ServerAddress.parseString(address);
        return lobby.getPort() == server.getPort() && lobby.getHost().equalsIgnoreCase(server.getHost());
    }

    public static boolean fromTravel(Connection connection) {
        return Boolean.TRUE.equals(TRAVEL.remove(connection));
    }
}
