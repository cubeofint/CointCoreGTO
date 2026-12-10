package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHubLoginTest {
    @Test
    void recordsTheExpectedConnectionBeforeNettyAttachesAChannel() {
        SharedConstants.tryDetectVersion();
        ServerData target = new ServerData("Hub", "127.0.0.1:25575", false);
        ClientHubLogin.expect(target);

        Connection other = new Connection(PacketFlow.CLIENTBOUND);
        ClientHubLogin.attach(other, new ServerData(target.name, target.ip, false));
        assertFalse(ClientHubLogin.fromTravel(other));

        Connection travel = new Connection(PacketFlow.CLIENTBOUND);
        assertNull(travel.channel());
        ClientHubLogin.attach(travel, target);
        assertTrue(ClientHubLogin.fromTravel(travel));
        assertFalse(ClientHubLogin.fromTravel(travel));
    }

    @Test
    void keepsTransfersOnTheSelectedRoute() {
        SharedConstants.tryDetectVersion();
        String direct = "direct.example.com:25575";
        String mirror = "mirror.example.com:25575";
        System.setProperty("cointcoregto.hub.address", direct);
        System.setProperty("cointcoregto.hub.mirror", mirror);
        try {
            var mirroredHub = new ServerData("Hub", mirror, false);
            var mirroredNormal = new ServerData("Normal", "mirror.example.com:25573", false);
            var directHub = new ServerData("Hub", direct, false);

            assertEquals("mirror.example.com:25574", ClientHubLogin.transferAddress("direct.example.com:25574", mirroredHub));
            assertEquals(mirror, ClientHubLogin.transferAddress(direct, mirroredNormal));
            assertEquals("direct.example.com:25574", ClientHubLogin.transferAddress("direct.example.com:25574", directHub));
            assertEquals("other.example.com:25575", ClientHubLogin.transferAddress("other.example.com:25575", mirroredHub));

            Connection lobby = new Connection(PacketFlow.CLIENTBOUND);
            ClientHubLogin.attach(lobby, mirroredHub);
            assertTrue(ClientHubLogin.fromTravel(lobby));
            ClientHubLogin.attach(lobby, mirroredNormal);
            assertFalse(ClientHubLogin.fromTravel(lobby));
        } finally {
            System.clearProperty("cointcoregto.hub.address");
            System.clearProperty("cointcoregto.hub.mirror");
        }
    }
}
