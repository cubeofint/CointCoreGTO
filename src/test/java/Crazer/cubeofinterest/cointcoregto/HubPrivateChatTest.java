package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HubPrivateChatTest {
    private static HubRoster.Node node(String id, UUID user, String name) {
        return new HubRoster.Node(id, id, id.equals("hub"), 50, List.of(
                new HubRoster.Row(user, name, "[Rank] " + name, 0, 25)));
    }

    @Test void contactsAreCurrentRemoteTabPlayersWithAccountNames() {
        var settings = new HubConfig.Settings("hub", "normal", "normal", "Normal", "", 30,
                "expert", "normal", false, List.of(), false);
        var moved = UUID.randomUUID();
        var guest = UUID.randomUUID();
        var roster = HubRoster.merge(List.of(node("normal", UUID.randomUUID(), "Local"),
                node("expert", moved, "dont.Angel"), node("hub", moved, "dont.Angel"),
                node("other", UUID.randomUUID(), "Foreign")));
        assertEquals(List.of(new HubPrivateChat.Contact("expert", moved, "dont.Angel")),
                HubPrivateChat.peers(roster, settings));
        var after = HubRoster.merge(List.of(node("hub", guest, "Guest")));
        assertEquals(List.of(new HubPrivateChat.Contact("hub", guest, "Guest")),
                HubPrivateChat.peers(after, settings));
    }

    @Test void receiptsUseTheReverseRouteAndNeverRepeatTheText() {
        var text = new HubChatRelay.Direct(UUID.randomUUID(), "normal", "expert",
                UUID.randomUUID(), UUID.randomUUID(), "Player", "message", HubChatRelay.Kind.TEXT);
        for (boolean delivered : List.of(true, false)) {
            var receipt = text.receipt(delivered);
            assertEquals(text.id(), receipt.id());
            assertEquals(text.to(), receipt.from());
            assertEquals(text.from(), receipt.to());
            assertEquals(text.sender(), receipt.target());
            assertEquals(text.target(), receipt.sender());
            assertEquals(delivered ? HubChatRelay.Kind.DELIVERED : HubChatRelay.Kind.UNAVAILABLE, receipt.kind());
            assertTrue(receipt.name().isEmpty() && receipt.body().isEmpty());
        }
    }
}
