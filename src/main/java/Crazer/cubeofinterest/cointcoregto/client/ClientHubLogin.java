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
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientHubLogin {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:Hub");
    private static final AtomicReference<ServerData> EXPECTED = new AtomicReference<>();
    private static final Map<Connection, Boolean> TRAVEL = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Properties settings = new Properties();

    private ClientHubLogin() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        settings = loadSettings();
        event.enqueueWork(HubProtocol::registerMarker);
        if (!lobbyAddress(false).isEmpty()) {
            LOGGER.info("GTO hub for profile {}: direct {}, mirror {}", profileNode(), lobbyAddress(false), lobbyAddress(true));
        }
    }

    static void expect(ServerData target) {
        EXPECTED.set(target);
    }

    public static boolean openLobby(boolean mirror, Screen parent) {
        String address = lobbyAddress(mirror);
        if (address.isEmpty()) return false;
        ServerData target = new ServerData("COINT GTO Hub", address, false);
        expect(target);
        ConnectScreen.startConnecting(parent, Minecraft.getInstance(), ServerAddress.parseString(address), target, false);
        return true;
    }

    static String profileNode() {
        String node = setting("profile");
        return node.matches("[a-zA-Z0-9._-]{1,64}") ? node : "";
    }

    public static String caseShopUrl(String base) {
        if (base == null || base.isBlank()) return base;
        String profile = profileNode();
        String mode = profile.matches("gto-expert(?:-.*)?") ? "expert"
                : profile.matches("gto-normal(?:-.*)?") ? "normal" : "";
        if (mode.isEmpty()) return base;
        try {
            java.net.URI website = java.net.URI.create(base);
            if (website.getHost() != null && website.getUserInfo() == null
                    && "https".equalsIgnoreCase(website.getScheme())) {
                return website.resolve("/shop/catalog/servers/4/cases?mode=" + mode).toString();
            }
        } catch (IllegalArgumentException ignored) {
            // Preserve Coint_UI's handling of custom links.
        }
        return base;
    }

    public static void attach(Connection connection, ServerData target) {
        if (target != null && (EXPECTED.compareAndSet(target, null) || configuredLobby(target.ip))) {
            // Forge can construct the login listener before Netty has attached a channel.
            TRAVEL.put(connection, true);
        }
    }

    public static String lobbyAddress(boolean mirror) {
        String address = setting(mirror ? "mirror" : "address");
        return ServerAddress.isValidAddress(address) ? address : "";
    }

    static String transferAddress(String address, ServerData source) {
        String mirror = lobbyAddress(true);
        String direct = lobbyAddress(false);
        if (mirror.isEmpty() || direct.isEmpty() || source == null || !ServerAddress.isValidAddress(source.ip)) return address;

        ServerAddress relay = ServerAddress.parseString(mirror);
        ServerAddress primary = ServerAddress.parseString(direct);
        ServerAddress target = ServerAddress.parseString(address);
        if (!relay.getHost().equalsIgnoreCase(ServerAddress.parseString(source.ip).getHost())
                || !primary.getHost().equalsIgnoreCase(target.getHost())) return address;
        if (target.getPort() == primary.getPort()) return mirror;

        return com.google.common.net.HostAndPort.fromParts(relay.getHost(), target.getPort()).toString();
    }

    private static String setting(String name) {
        return settings.getProperty(name, System.getProperty("cointcoregto.hub." + name, "")).strip();
    }

    private static Properties loadSettings() {
        var path = FMLPaths.CONFIGDIR.get().resolve("cointcoregto-hub-client.properties");
        var settings = new Properties();
        if (!Files.exists(path)) return settings;
        try (var input = Files.newBufferedReader(path)) {
            settings.load(input);
        } catch (IOException | IllegalArgumentException error) {
            LOGGER.warn("Could not read hub client settings from {}", path, error);
            settings.clear();
        }
        return settings;
    }

    private static boolean configuredLobby(String address) {
        if (!ServerAddress.isValidAddress(address)) return false;
        ServerAddress server = ServerAddress.parseString(address);
        return matchesLobby(server, lobbyAddress(false)) || matchesLobby(server, lobbyAddress(true));
    }

    private static boolean matchesLobby(ServerAddress server, String configured) {
        if (configured.isEmpty()) return false;
        ServerAddress lobby = ServerAddress.parseString(configured);
        return lobby.getPort() == server.getPort() && lobby.getHost().equalsIgnoreCase(server.getHost());
    }

    public static boolean fromTravel(Connection connection) {
        return Boolean.TRUE.equals(TRAVEL.remove(connection));
    }
}
