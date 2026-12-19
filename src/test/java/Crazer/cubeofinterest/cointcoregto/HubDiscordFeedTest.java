package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HubDiscordFeedTest {
    @Test void lifecycleNoticesIdentifyEachGameServerWithoutUsingAPlayerWebhook() {
        var settings = new HubConfig.Settings("hub", "normal", "normal", "Normal", "", 30,
                "expert", "normal", false, List.of(), false);
        for (String id : List.of("normal", "expert")) {
            String prefix = HubChat.label(settings, id);
            String tag = id.equals("normal") ? "[Normal] " : "[Expert] ";
            var start = HubDiscordFeed.announcement(prefix, HubDiscordFeed.serverStatus(true));
            var stop = HubDiscordFeed.announcement(prefix, HubDiscordFeed.serverStatus(false));
            assertEquals(tag + "**Сервер включился!**", start.plain());
            assertEquals(tag + "**Сервер выключился.**", stop.plain());
            for (var message : List.of(start, stop)) {
                assertEquals(HubChatRelay.Channel.ANNOUNCE, message.channel());
                assertNull(HubDiscordFeed.outbound(message));
            }
        }
    }

    @Test void eraAnnouncementsKeepTheirNodeAndBypassThePlayerWebhook() {
        var settings = new HubConfig.Settings("hub", "normal", "normal", "Normal", "", 30,
                "expert", "normal", false, List.of(), false);
        String text = "§6Поздравляем §ePlayer_1 §6с переходом в эпоху §bКаменный век§6!";
        for (String id : List.of("normal", "expert")) {
            var message = HubDiscordFeed.eraAnnouncement(HubChat.label(settings, id), text);
            assertEquals(HubChatRelay.Channel.ERA, message.channel());
            String tag = id.equals("normal") ? "[Normal] " : "[Expert] ";
            String expected = tag + "Поздравляем Player_1 с переходом в эпоху Каменный век!";
            assertEquals(expected, message.plain().replaceAll("§.", ""));
            assertEquals("[G] " + expected, message.gameLine().replaceAll("§.", ""));
            assertTrue(message.gameLine().endsWith(text));
            assertNull(message.json());
            assertNull(HubDiscordFeed.outbound(message));
        }
        var safe = HubDiscordFeed.announcement("[Normal] ", "§aSteam!\n@everyone");
        assertEquals("[Normal] Steam! @\u200Beveryone", safe.plain());
    }

    @Test void bothGameNodesAndLobbyConsumeEraAnnouncements() {
        assertEquals(HubChatRelay.Channel.ANNOUNCE, HubChatRelay.Channel.incoming("ANNOUNCE", true));
        assertNull(HubChatRelay.Channel.incoming("ANNOUNCE", false));
        for (boolean lobby : List.of(false, true)) {
            assertEquals(HubChatRelay.Channel.ERA, HubChatRelay.Channel.incoming("ERA", lobby));
            assertEquals(HubChatRelay.Channel.GLOBAL, HubChatRelay.Channel.incoming("GLOBAL", lobby));
            assertEquals(HubChatRelay.Channel.TRADE, HubChatRelay.Channel.incoming("TRADE", lobby));
            assertNull(HubChatRelay.Channel.incoming("LOG_PM", lobby));
            assertNull(HubChatRelay.Channel.incoming("UNKNOWN", lobby));
        }
    }

    @Test void onlyGlobalPlayerMessagesGoOut() {
        for (String node : List.of("§bNormal", "§dExpert", "§aХаб")) {
            UUID user = UUID.randomUUID();
            String plain = "§8[" + node + "§8] §r§6[G] §e[IV] §fPlayer_1§7: §fтест: привет";
            var global = new HubChatRelay.Message(HubChatRelay.Channel.GLOBAL, user, plain, "itemNBT");
            var post = HubDiscordFeed.outbound(global);
            assertEquals("[" + node.substring(2) + "] [G] [IV] Player_1", post.username());
            assertEquals("Player_1", post.playerName());
            assertEquals("тест: привет", post.body());
            assertNull(HubDiscordFeed.outbound(new HubChatRelay.Message(HubChatRelay.Channel.TRADE, user, plain, null)));
        }
        var incoming = HubDiscordFeed.inbound("User", "ok\n§4[G] @everyone", "Player_1");
        assertEquals(HubChatRelay.Channel.GLOBAL, incoming.channel());
        assertTrue(incoming.plain().contains("Player_1"));
        assertFalse(incoming.plain().contains("§4"));
        assertFalse(incoming.plain().contains("\n"));
        assertFalse(incoming.plain().contains("@everyone"));
        assertNull(incoming.json());
        assertNull(HubDiscordFeed.outbound(incoming));
    }

    @Test void transferIsCountedOnceAndOldSnapshotIsNotShown() {
        var row = new HubRoster.Row(UUID.randomUUID(), "Player", "decorated label", 0, 0);
        var hub = new HubRoster.Node("lobby", "Lobby", true, 30, List.of(row));
        var n = new HubRoster.Node("n", "A", false, 75, List.of());
        var e = new HubRoster.Node("x", "B", false, 60, List.of(row));
        var snapshot = new HubDiscordFeed.Snapshot(HubRoster.merge(List.of(e, hub, n)), 10);
        var status = HubDiscordFeed.online(snapshot, 12, "n", "x", "lobby");
        assertEquals("Онлайн [1/165]", status.presence());
        assertTrue(status.message().contains("**Normal** · 0/75"));
        assertTrue(status.message().contains("**Expert** · 1/60"));
        assertTrue(status.message().contains("**Хаб** · 0/30"));
        assertEquals(1, status.message().split("Player", -1).length - 1);
        assertEquals(HubDiscordFeed.WAITING, HubDiscordFeed.online(snapshot, 10 + HubStore.LEASE_MS, "n", "x", "lobby"));
        snapshot = new HubDiscordFeed.Snapshot(HubRoster.merge(List.of(hub)), 100);
        assertTrue(HubDiscordFeed.online(snapshot, 105, "n", "x", "lobby").message().contains("**Expert** · нет связи"));
    }

    @Test void largeRosterFitsOneMessage() {
        var rows = IntStream.range(0, 200).mapToObj(i ->
                new HubRoster.Row(UUID.randomUUID(), "Engineer_" + i, "", 0, 0)).toList();
        var hub = new HubRoster.Node("lobby", "Lobby", true, 250, rows);
        var snapshot = new HubDiscordFeed.Snapshot(HubRoster.merge(List.of(hub)), 1);
        var status = HubDiscordFeed.online(snapshot, 5, "n", "x", "lobby");
        assertTrue(status.message().length() < 2000);
        assertTrue(status.message().contains("…и ещё"));
        assertTrue(status.message().contains("200/250"));
    }
}
