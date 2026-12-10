package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import org.junit.jupiter.api.Test;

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
}
