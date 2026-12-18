package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubRoster;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubChatNamesTest {
    private static HubRoster.Node node(String id, String name) {
        return new HubRoster.Node(id, id, id.equals("hub"), 50, List.of(
                new HubRoster.Row(UUID.randomUUID(), name, "§a[Rank] " + name, 0, 10)));
    }
    private final List<String> local = List.of("Crazer");
    private final List<HubRoster.Node> nodes = List.of(node("expert", "crazer"), node("normal", "dont.Angel"),
            node("hub", "Guest_1"));

    @Test void plainAndDirectMessagesUseAccountNamesFromTheLatestTab() {
        for (String input : List.of("", "привет ", "/msg d", "/tell ", "/w ", "/message ", "/pm Gue")) {
            assertEquals(List.of("Crazer", "dont.Angel", "Guest_1"),
                    List.copyOf(ClientHubChatNames.merge(local, input, nodes)));
        }
        assertFalse(ClientHubChatNames.merge(local, "", List.of(nodes.get(0))).contains("Guest_1"));
    }

    @Test void preservesChannelPrefixAndLocalCommandScope() {
        for (String prefix : List.of("!", "$")) {
            assertTrue(ClientHubChatNames.merge(local, prefix + "gu", nodes).contains(prefix + "Guest_1"));
            assertTrue(ClientHubChatNames.merge(local, prefix + "привет gu", nodes).contains("Guest_1"));
        }
        for (String input : List.of("/tp ", "/kick target", "/msg @", "/msg Bob message")) {
            assertSame(local, ClientHubChatNames.merge(local, input, nodes));
        }
    }
}
