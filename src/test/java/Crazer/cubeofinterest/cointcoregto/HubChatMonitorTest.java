package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class HubChatMonitorTest {
    private final List<HubChatRelay.Direct> mail = new ArrayList<>();
    private final List<String> logs = new ArrayList<>();
    private final HubChatMonitor hub = monitor("hub"), normal = monitor("normal"), expert = monitor("expert");

    private HubChatMonitor monitor(String id) {
        var settings = new HubConfig.Settings("hub", id, "normal", id, "", 30,
                "expert", "normal", false, List.of(), false);
        return new HubChatMonitor(settings, mail::add);
    }

    private void refresh(long now) {
        hub.refresh();
        assertEquals(2, mail.size());
        assertTrue(normal.receive(mail.get(0), now));
        assertTrue(expert.receive(mail.get(1), now));
        mail.clear();
    }

    @Test void onlySeparateStaffChannelsCanBeConfigured() {
        String global = "123456789012345678", online = "234567890123456789";
        assertFalse(HubDiscordFeed.separateLogChannel(null, global, online));
        for (String id : List.of("", "CHANNEL_ID", global, online, "0" + global))
            assertFalse(HubDiscordFeed.separateLogChannel(id, global, online));
        assertFalse(HubDiscordFeed.separateLogChannel(global, "0" + global, null));
        assertFalse(HubDiscordFeed.separateLogChannel("99999999999999999999", global, online));
        assertTrue(HubDiscordFeed.separateLogChannel(online, global, null));
        assertTrue(HubDiscordFeed.separateLogChannel("345678901234567890", global, online));
    }

    @Test void optInExpiresAndIsRecheckedAtTheHub() {
        normal.local("no channel");
        hub.refresh();
        assertTrue(mail.isEmpty());
        hub.configure(true, false, () -> true, logs::add);
        refresh(System.nanoTime() - TimeUnit.SECONDS.toNanos(20));
        normal.local("expired");
        assertTrue(mail.isEmpty());
        refresh(System.nanoTime());
        expert.message("normal", "A", "B", "disabled");
        normal.local("test");
        assertEquals(1, mail.size());
        hub.configure(true, true, () -> false, logs::add);
        assertTrue(hub.receive(mail.remove(0), System.nanoTime()));
        refresh(System.nanoTime());
        expert.local("unavailable");
        assertTrue(logs.isEmpty());
        assertTrue(mail.isEmpty());
    }

    @Test void logCopiesOnlyReachTheHubAndReceiptsNeverBecomeLogs() {
        hub.configure(true, true, () -> true, logs::add);
        refresh(System.nanoTime());
        normal.local("§a[L] §fAlice: привет");
        expert.message("normal", "Alice", "Bob", "проверка");
        assertEquals(2, mail.size());
        for (var copy : mail) {
            assertEquals("hub", copy.to());
            assertEquals(HubChatMonitor.INBOX, copy.target());
            assertTrue(expert.receive(copy, System.nanoTime()));
            assertTrue(hub.receive(copy, System.nanoTime()));
        }
        hub.local("[L] Guest: test");
        hub.message("hub", "Guest", "Guest2", "ok");
        var pm = new HubChatRelay.Direct(UUID.randomUUID(), "normal", "hub", UUID.randomUUID(),
                UUID.randomUUID(), "Alice", "test", HubChatRelay.Kind.TEXT);
        assertFalse(hub.receive(pm, System.nanoTime()));
        assertFalse(normal.receive(pm.receipt(true), System.nanoTime()));
        assertFalse(normal.receive(pm.receipt(false), System.nanoTime()));
        assertEquals(List.of("[Normal] [L] Alice: привет", "[Normal] → [Expert] [PM] Alice -> Bob: проверка",
                "[Хаб] [L] Guest: test", "[Хаб] [PM] Guest -> Guest2: ok"), logs);
    }
}
