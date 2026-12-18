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
    private static volatile Attempt pending;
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

    // The connector thread attaches the socket, Netty receives refusals, the client thread owns screens.
    static final class Attempt {
        final ServerData target;
        final AtomicReference<Connection> connection = new AtomicReference<>();
        volatile boolean declined;
        Screen parent;
        ConnectScreen screen;

        Attempt(ServerData target) {
            this.target = target;
        }
    }

    static Attempt expect(ServerData target) {
        return pending = new Attempt(target);
    }

    static void connect(Screen parent, ServerData target) {
        Minecraft client = Minecraft.getInstance();
        if (client.screen instanceof ConnectScreen) return;
        Attempt attempt = expect(target);
        attempt.parent = parent;
        LOGGER.info("GTO login route={}", route(target.ip));
        ConnectScreen.startConnecting(parent, client, ServerAddress.parseString(target.ip), target, false);
        if (client.screen instanceof ConnectScreen screen) attempt.screen = screen;
        else pending = null;
    }

    static Attempt current(Screen screen) {
        Attempt attempt = pending;
        return screen != null && attempt != null && attempt.screen == screen ? attempt : null;
    }

    static void closed(Screen screen) {
        if (current(screen) != null) pending = null;
    }

    public static void serverDeclined(Object listener) {
        Attempt attempt = pending;
        Connection link = attempt == null ? null : attempt.connection.get();
        if (link != null && link.getPacketListener() == listener) attempt.declined = true;
    }

    public static boolean openLobby(boolean mirror, Screen parent) {
        String address = lobbyAddress(mirror);
        if (address.isEmpty()) return false;
        ServerData target = new ServerData("COINT GTO Hub", address, false);
        connect(parent, target);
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
        Attempt attempt = pending;
        boolean expected = attempt != null && attempt.target == target && attempt.connection.compareAndSet(null, connection);
        if (target != null && (expected || configuredLobby(target.ip))) {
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
        if (mirror.isEmpty() || source == null || !ServerAddress.isValidAddress(source.ip)) return address;
        var current = ServerAddress.parseString(source.ip);
        if (!ServerAddress.parseString(mirror).getHost().equalsIgnoreCase(current.getHost())
                || matchesLobby(current, lobbyAddress(false))) return address;
        String alternate = mirrorFor(address);
        return alternate.isEmpty() ? address : alternate;
    }

    // Only the configured primary host has forwarded game ports. Never rewrite a foreign host
    // or repeat a connection to the relay, even if the two lobby ports differ.
    static String mirrorFor(String address) {
        String direct = lobbyAddress(false);
        String mirror = lobbyAddress(true);
        if (direct.isEmpty() || mirror.isEmpty() || !ServerAddress.isValidAddress(address)) return "";
        var target = ServerAddress.parseString(address);
        var primary = ServerAddress.parseString(direct);
        var relay = ServerAddress.parseString(mirror);
        if (!primary.getHost().equalsIgnoreCase(target.getHost()) || matchesLobby(target, mirror)) return "";
        if (target.getPort() == primary.getPort()) return mirror;
        if (relay.getHost().equalsIgnoreCase(target.getHost())) return "";
        return com.google.common.net.HostAndPort.fromParts(relay.getHost(), target.getPort()).toString();
    }

    static String route(String address) {
        var target = ServerAddress.parseString(address);
        String direct = lobbyAddress(false);
        String mirror = lobbyAddress(true);
        if (matchesLobby(target, direct)) return "direct-hub";
        if (matchesLobby(target, mirror)) return "mirror-hub";
        if (!direct.isEmpty() && ServerAddress.parseString(direct).getHost().equalsIgnoreCase(target.getHost())) return "direct-node";
        if (!mirror.isEmpty() && ServerAddress.parseString(mirror).getHost().equalsIgnoreCase(target.getHost())) return "mirror-node";
        return "other";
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
