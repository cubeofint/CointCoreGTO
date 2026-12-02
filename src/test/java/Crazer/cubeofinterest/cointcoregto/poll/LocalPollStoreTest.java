package Crazer.cubeofinterest.cointcoregto.poll;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class LocalPollStoreTest {
    @TempDir Path directory;
    private final AtomicLong now = new AtomicLong(1000);

    private PollDefinition definition(String id) {
        return new PollDefinition(id, "Обновить сборку?", "Описание\nсо второй строкой.", List.of("Да", "Нет", "Позже"));
    }

    private LocalPollStore store(Path file) {
        return new LocalPollStore(file, now::get);
    }

    @Test
    void firstVoteSurvivesRetriesAndRestart() throws Exception {
        Path file = directory.resolve("polls.json");
        UUID player = UUID.randomUUID();
        LocalPollStore first = store(file);
        assertEquals(PollStore.Start.STARTED, first.start(definition("upgrade"), "lv", 5000));
        assertTrue(first.vote("upgrade", player, 1));
        assertTrue(first.vote("upgrade", player, 0));
        LocalPollStore reloaded = store(file);
        assertArrayEquals(new long[]{0, 1, 0}, reloaded.results(null).counts());
        assertEquals(Set.of(player), reloaded.snapshot(Set.of(player, UUID.randomUUID())).voted());
        now.set(6000);
        assertNull(reloaded.snapshot(Set.of(player)).poll());
        assertTrue(reloaded.vote("upgrade", player, 2));
        assertFalse(reloaded.vote("upgrade", UUID.randomUUID(), 2));
        assertArrayEquals(new long[]{0, 1, 0}, reloaded.results(null).counts());
    }

    @Test
    void onlyOneActivePollAndIdsCannotBeReused() throws Exception {
        LocalPollStore store = store(directory.resolve("polls.json"));
        store.start(definition("first"), "all", 5000);
        assertEquals(PollStore.Start.ALREADY_OPEN, store.start(definition("second"), "mv", 5000));
        UUID player = UUID.randomUUID();
        assertTrue(store.vote("first", player, 0));
        assertTrue(store.stop());
        assertFalse(store.stop());
        assertEquals(PollStore.Start.ID_USED, store.start(definition("first"), "all", 5000));
        assertEquals(PollStore.Start.STARTED, store.start(definition("second"), "mv", 5000));
        assertEquals("second", store.results(null).poll().definition().id());
        assertArrayEquals(new long[]{1, 0, 0}, store.results("first").counts());
        assertFalse(store.vote("first", UUID.randomUUID(), 0));
        assertFalse(store.vote("second", UUID.randomUUID(), -1));
        assertFalse(store.vote("second", UUID.randomUUID(), 3));
        assertFalse(store.vote("unknown", UUID.randomUUID(), 0));
        assertNull(store.results("unknown"));
    }

    @Test
    void expiryRejectsVoteAtExactDeadline() throws Exception {
        LocalPollStore store = store(directory.resolve("polls.json"));
        store.start(definition("deadline"), "lv", 1000);
        now.set(1999);
        assertTrue(store.vote("deadline", UUID.randomUUID(), 0));
        now.set(2000);
        assertFalse(store.vote("deadline", UUID.randomUUID(), 0));
        assertArrayEquals(new long[]{1, 0, 0}, store.results(null).counts());
    }

    @Test
    void failedSaveDoesNotAcknowledgeOrChangeState() throws Exception {
        Path file = directory.resolve("polls.json");
        LocalPollStore store = store(file);
        store.start(definition("durable"), "lv", 5000);
        // Block the temporary file without relying on OS-specific permission checks.
        Path temp = file.resolveSibling("polls.json.tmp");
        Files.createDirectory(temp);
        UUID player = UUID.randomUUID();
        assertThrows(IOException.class, () -> store.vote("durable", player, 1));
        assertArrayEquals(new long[]{0, 0, 0}, store.results(null).counts());
        assertArrayEquals(new long[]{0, 0, 0}, store(file).results(null).counts());
        Files.delete(temp);
        assertTrue(store.vote("durable", player, 1));
        assertArrayEquals(new long[]{0, 1, 0}, store(file).results(null).counts());
    }

    @Test
    void corruptFileIsNotSilentlyReplaced() throws Exception {
        Path file = directory.resolve("polls.json");
        String invalid = "{\"latest\":\"missing\",\"polls\":{}}";
        Files.writeString(file, invalid);
        LocalPollStore store = store(file);
        assertThrows(IOException.class, () -> store.start(definition("new"), "lv", 5000));
        assertEquals(invalid, Files.readString(file));
        Files.writeString(file, "{}");
        assertThrows(IOException.class, () -> store.results(null));
        Files.writeString(file, "{broken");
        assertThrows(IOException.class, () -> store.results(null));
        assertEquals("{broken", Files.readString(file));
    }
}
