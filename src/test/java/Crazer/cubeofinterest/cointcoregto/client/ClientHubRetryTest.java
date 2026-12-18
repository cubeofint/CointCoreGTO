package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRetry.Failure.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientHubRetryTest {
    private static final String DIRECT = "primary.example.net:25575";
    private static final String MIRROR = "relay.example.net:25570";
    private static final String PRIMARY_KEY = "cointcoregto.hub.address";
    private static final String RELAY_KEY = "cointcoregto.hub.mirror";
    private String previousPrimary;
    private String previousRelay;

    @BeforeEach
    void configure() {
        SharedConstants.tryDetectVersion();
        previousPrimary = System.setProperty(PRIMARY_KEY, DIRECT);
        previousRelay = System.setProperty(RELAY_KEY, MIRROR);
    }

    @AfterEach
    void restore() {
        restore(PRIMARY_KEY, previousPrimary);
        restore(RELAY_KEY, previousRelay);
    }

    private void restore(String key, String value) {
        if (value == null) System.clearProperty(key);
        else System.setProperty(key, value);
    }

    @Test
    void fallbackIsOneWayAndKeepsTheDestination() {
        for (var failure : new ClientHubRetry.Failure[]{CONNECT, TIMEOUT, EOF, SOCKET}) {
            assertEquals(MIRROR, failure.retryAddress(DIRECT));
            assertEquals("", failure.retryAddress(MIRROR));
            for (int port : new int[]{25573, 25574}) {
                String relay = "relay.example.net:" + port;
                assertEquals(relay, failure.retryAddress("PRIMARY.EXAMPLE.NET:" + port));
                assertEquals("", failure.retryAddress(relay));
                assertEquals(MIRROR, ClientHubLogin.transferAddress(DIRECT, new ServerData("Node", relay, false)));
            }
        }
    }

    @Test
    void neverRoutesOtherHostsOrIdenticalEndpoints() {
        assertEquals("", CONNECT.retryAddress("other.example.net:25575"));
        System.setProperty(RELAY_KEY, "PRIMARY.EXAMPLE.NET:25575");
        assertEquals("", CONNECT.retryAddress(DIRECT));
        assertEquals("", CONNECT.retryAddress("primary.example.net:25573"));
        System.setProperty(RELAY_KEY, "");
        assertEquals("", CONNECT.retryAddress(DIRECT));
        System.setProperty(RELAY_KEY, "relay.example.net:99999");
        assertEquals("", CONNECT.retryAddress(DIRECT));
    }

    @Test
    void sameHostCanUseSeparateHubPortsWithoutLooping() {
        String relay = "primary.example.net:25576";
        System.setProperty(RELAY_KEY, relay);
        assertEquals(relay, EOF.retryAddress(DIRECT));
        assertEquals("", EOF.retryAddress(relay));
        assertEquals("", EOF.retryAddress("primary.example.net:25574"));
    }

    @Test
    void recognizesVanillaTransportFailuresInAnyLanguage() {
        assertEquals(TIMEOUT, reason(Component.translatable("disconnect.timeout")));
        assertEquals(EOF, reason(Component.translatable("disconnect.endOfStream")));
        assertEquals(EOF, reason(null));
        assertEquals(SOCKET, reason(Component.translatable("disconnect.genericReason",
                "Internal Exception: java.net.SocketException: Connection reset")));
        assertEquals(SOCKET, reason(Component.translatable("disconnect.genericReason",
                "Internal Exception: java.io.IOException: Соединение закрыто удалённым хостом")));
    }

    @Test
    void neverRetriesAuthBansMismatchOrAnExplicitRefusal() {
        for (var key : new String[]{"disconnect.loginFailedInfo", "disconnect.loginFailedInfo.invalidSession",
                "multiplayer.disconnect.banned", "multiplayer.disconnect.not_whitelisted",
                "disconnect.aborted", "multiplayer.disconnect.invalid_packet", "disconnect.genericReason"}) {
            assertEquals("", reason(Component.translatable(key, "timeout")).retryAddress(DIRECT));
        }
        assertEquals(OTHER, reason(Component.literal("Connection reset")));
        assertEquals(OTHER, reason(Component.translatable("disconnect.genericReason",
                "Internal Exception: io.netty.handler.codec.DecoderException: java.io.IOException: malformed packet")));
        assertEquals("", MOD_MISMATCH.retryAddress(DIRECT));
        var attempt = new ClientHubLogin.Attempt(new ServerData("Hub", DIRECT, false));
        assertEquals(CONNECT, of(attempt));
        attempt.declined = true;
        assertEquals(SERVER_REFUSAL, of(attempt));
        assertEquals("", of(attempt).retryAddress(DIRECT));
    }
}
