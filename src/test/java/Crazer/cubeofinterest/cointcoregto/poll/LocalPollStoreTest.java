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
        assertEquals(Set.of(player), reloaded.snapshot(Set.of(player, UUID.randomUUID())).get(0).voted());
        now.set(6000);
        assertTrue(reloaded.snapshot(Set.of(player)).isEmpty());
        assertTrue(reloaded.vote("upgrade", player, 2));
        assertFalse(reloaded.vote("upgrade", UUID.randomUUID(), 2));
        assertArrayEquals(new long[]{0, 1, 0}, reloaded.results(null).counts());
    }

    @Test
    void simultaneousPollsKeepIndependentVotesAndOrderAfterRestart() throws Exception {
        Path file = directory.resolve("polls.json");
        LocalPollStore store = store(file);
        assertEquals(PollStore.Start.STARTED, store.start(definition("first"), "all", 5000));
        assertEquals(PollStore.Start.STARTED, store.start(definition("second"), "mv", 5000));
        assertEquals(PollStore.Start.STARTED, store.start(definition("third"), "all", 5000));
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertTrue(store.vote("first", player, 0));
        assertTrue(store.vote("second", player, 1));
        assertTrue(store.vote("third", player, 2));
        assertTrue(store.vote("first", player, 2));
        assertTrue(store.vote("second", other, 2));
        LocalPollStore reloaded = store(file);
        List<PollStore.Snapshot> polls = reloaded.snapshot(Set.of(player));
        assertEquals(List.of("first", "second", "third"), polls.stream().map(p -> p.poll().definition().id()).toList());
        for (PollStore.Snapshot poll : polls) assertEquals(Set.of(player), poll.voted());
        assertEquals(Set.of(player, other), reloaded.snapshot(Set.of(player, other)).get(1).voted());
        assertArrayEquals(new long[]{1, 0, 0}, reloaded.results("first").counts());
        assertArrayEquals(new long[]{0, 1, 1}, reloaded.results("second").counts());
        assertArrayEquals(new long[]{0, 0, 1}, reloaded.results(null).counts());
        assertEquals("third", reloaded.results(null).poll().definition().id());
    }

    @Test
    void stoppingByIdLeavesOtherPollsOpenAndDefaultStopClosesNewestActive() throws Exception {
        LocalPollStore store = store(directory.resolve("polls.json"));
        store.start(definition("first"), "all", 5000);
        store.start(definition("second"), "mv", 5000);
        store.start(definition("third"), "all", 5000);
        UUID player = UUID.randomUUID();
        assertTrue(store.vote("first", player, 0));
        assertTrue(store.stop("second"));
        assertFalse(store.stop("second"));
        assertFalse(store.stop("missing"));
        assertEquals(List.of("first", "third"), store.snapshot(Set.of()).stream().map(p -> p.poll().definition().id()).toList());
        assertTrue(store.stop());
        assertEquals("first", store.snapshot(Set.of()).get(0).poll().definition().id());
        assertTrue(store.vote("first", UUID.randomUUID(), 1));
        assertFalse(store.vote("second", UUID.randomUUID(), 0));
        assertTrue(store.stop());
        assertFalse(store.stop());
        assertEquals(PollStore.Start.ID_USED, store.start(definition("first"), "all", 5000));
        assertEquals(PollStore.Start.ID_USED, store.start(definition("second"), "mv", 5000));
        assertEquals("third", store.results(null).poll().definition().id());
        assertArrayEquals(new long[]{1, 1, 0}, store.results("first").counts());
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
        store.start(definition("longer"), "all", 5000);
        now.set(1999);
        assertTrue(store.vote("deadline", UUID.randomUUID(), 0));
        now.set(2000);
        assertFalse(store.vote("deadline", UUID.randomUUID(), 0));
        assertTrue(store.vote("longer", UUID.randomUUID(), 2));
        assertEquals("longer", store.snapshot(Set.of()).get(0).poll().definition().id());
        assertArrayEquals(new long[]{1, 0, 0}, store.results("deadline").counts());
    }

    @Test
    void activeLimitIsReleasedByExpiryAndByStoppingOnePoll() throws Exception {
        LocalPollStore store = store(directory.resolve("polls.json"));
        for (int i = 0; i < PollStore.MAX_ACTIVE; i++)
            assertEquals(PollStore.Start.STARTED, store.start(definition("poll-" + i), "all", i == 0 ? 1000 : 5000));
        assertEquals(PollStore.Start.ACTIVE_LIMIT, store.start(definition("extra"), "all", 5000));
        assertEquals(PollStore.Start.ID_USED, store.start(definition("poll-0"), "all", 5000));
        now.set(2000);
        assertEquals(PollStore.Start.STARTED, store.start(definition("extra"), "all", 5000));
        assertEquals(PollStore.Start.ACTIVE_LIMIT, store.start(definition("another"), "all", 5000));
        assertTrue(store.stop("poll-1"));
        assertEquals(PollStore.Start.STARTED, store.start(definition("another"), "all", 5000));
        assertEquals(PollStore.MAX_ACTIVE, store.snapshot(Set.of()).size());
        assertNull(store.results("not-created"));
    }

    @Test
    void legacyStateMigratesWithoutLosingVotesOrInterruptingItsActivePoll() throws Exception {
        Path file = directory.resolve("polls.json");
        UUID player = UUID.randomUUID();
        String legacy = """
                {"version":1,"latest":"legacy","polls":{"legacy":{
                "definition":%s,"tier":"all","endsAt":6000,"votes":{"%s":1}}}}
                """.formatted(definition("legacy").toJson(), player);
        Files.writeString(file, legacy);
        LocalPollStore store = store(file);
        assertEquals(Set.of(player), store.snapshot(Set.of(player)).get(0).voted());
        assertEquals(legacy, Files.readString(file));
        assertEquals(PollStore.Start.STARTED, store.start(definition("new"), "all", 5000));
        assertEquals(2, com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("version").getAsInt());
        LocalPollStore reloaded = store(file);
        assertEquals(List.of("legacy", "new"), reloaded.snapshot(Set.of()).stream().map(p -> p.poll().definition().id()).toList());
        assertArrayEquals(new long[]{0, 1, 0}, reloaded.results("legacy").counts());
        assertTrue(reloaded.vote("legacy", player, 0));
        assertTrue(reloaded.vote("new", player, 2));
        assertArrayEquals(new long[]{0, 1, 0}, reloaded.results("legacy").counts());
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
