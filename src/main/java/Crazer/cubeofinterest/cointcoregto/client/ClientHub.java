package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.Entry;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Flights;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientHub {
    private static Connection enabled;
    private static ClientHubSky ground = ClientHubSky.NONE;
    private static HubReactorBuildView orbit;
    private static long receivedOrbit;
    private static Flights traffic = Flights.EMPTY;
    private static long receivedTraffic;
    private static Screen menuOrigin;

    private ClientHub() {}

    public static void available(Connection connection) {
        if (connection() != connection) return;
        enabled = connection;
        String profile = ClientHubLogin.profileNode();
        ground = HubNetwork.isLobby(connection) ? ClientHubSky.NONE : ClientHubSky.node(profile);
        if (!profile.isEmpty() && HubNetwork.hasDirectory(connection)) HubNetwork.selectProfile(profile);
    }

    public static boolean available() {
        return enabled != null && enabled.isConnected() && enabled == connection();
    }

    static void updateGround(Connection connection, HubRoster roster) {
        var player = Minecraft.getInstance().player;
        if (connection == enabled && player != null && !HubNetwork.isLobby(connection))
            ground = ClientHubSky.resolve(roster, player.getUUID(), ground);
    }

    static ClientHubSky ground() {
        return available() ? ground : ClientHubSky.NONE;
    }

    public static void receiveTraffic(Connection connection, Flights flights) {
        if (connection != connection() || !connection.isConnected() || HubNetwork.isLobby(connection)) return;
        long now = System.nanoTime();
        traffic = flights.sync(traffic, (now - receivedTraffic) / 1_000_000);
        receivedTraffic = now;
    }

    static int flight(boolean expert) {
        return traffic.time(expert, (System.nanoTime() - receivedTraffic) / 1_000_000);
    }

    public static void receiveOrbit(Connection connection, HubReactorBuildView view) {
        if (connection != connection() || !connection.isConnected() || HubNetwork.isLobby(connection)) return;
        orbit = view;
        receivedOrbit = System.nanoTime();
    }

    static HubReactorBuildView orbit() { return orbit; }
    static boolean recentOrbit() { return System.nanoTime() - receivedOrbit < 3_000_000_000L; }

    public static void open(Connection connection, List<Entry> entries, boolean travel) {
        Minecraft client = Minecraft.getInstance();
        if (connection() != connection || !connection.isConnected() || client.player == null) return;
        if (client.screen instanceof HubScreen menu && menu.receives(connection)) {
            menu.update(entries, travel);
        } else if (client.screen == null || client.screen == menuOrigin) {
            client.setScreen(new HubScreen(connection, entries, travel));
        }
        menuOrigin = null;
    }

    public static void request() {
        if (!available()) return;
        menuOrigin = Minecraft.getInstance().screen;
        select("");
    }

    public static boolean onLobby() {
        return available() && HubNetwork.isLobby(connection());
    }

    static void select(String id) {
        if (HubNetwork.hasDirectory(connection())) HubNetwork.directory(id, ClientHubLogin.profileNode());
        else HubNetwork.request(id);
    }

    public static void history(Connection connection, int request, HubNetwork.HistoryPage page) {
        if (connection() == connection && Minecraft.getInstance().screen instanceof HubHistoryScreen screen) {
            screen.receive(connection, request, page);
        }
    }

    public static void transfer(Connection connection, String name, String address) {
        Minecraft client = Minecraft.getInstance();
        if (connection() != connection || !connection.isConnected() || client.level == null
                || !ServerAddress.isValidAddress(address)) return;
        String destination = ClientHubLogin.transferAddress(address, client.getCurrentServer());
        ServerData target = new ServerData(name, destination, false);
        client.level.disconnect();
        ClientHubLogin.expect(target);
        ConnectScreen.startConnecting(new TitleScreen(), client, ServerAddress.parseString(destination), target, false);
    }

    public static Connection connection() {
        var listener = Minecraft.getInstance().getConnection();
        return listener == null ? null : listener.getConnection();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        enabled = null;
        ground = ClientHubSky.NONE;
        orbit = null;
        traffic = Flights.EMPTY;
        menuOrigin = null;
    }
}
