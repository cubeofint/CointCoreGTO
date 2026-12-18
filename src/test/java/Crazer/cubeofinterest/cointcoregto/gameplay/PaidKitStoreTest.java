package Crazer.cubeofinterest.cointcoregto.gameplay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PaidKitStoreTest {
    @TempDir Path root;

    @Test void migrateOncePreserveOriginalAndDoNotResurrectSpentCredits() throws IOException {
        var legacy = Files.createDirectories(root.resolve("kubejs/data"));
        var file = legacy.resolve("paid_kits.json");
        var old = "{\"Probe\":{\"Fusion\":2,\"ae\":0}}";
        Files.writeString(file, old);
        Files.writeString(legacy.resolve("paid_kits_known.json"), "{\"kits\":{\"known\":true}}");
        var first = new PaidKitStore(root, List.of("steamset"));
        assertEquals(Set.of("fusion", "ae", "known", "steamset"), first.kits());
        assertTrue(first.consume("PROBE", "fusion"));
        assertTrue(first.consume("probe", "Fusion"));
        var next = new PaidKitStore(root, List.of());
        assertEquals(0, next.balance("Probe", "fusion"));
        assertFalse(next.consume("Probe", "fusion"));
        assertEquals(old, Files.readString(file));
    }

    @Test void supportsArraySuggestionsAndOfflineCredits() throws IOException {
        Path dir = Files.createDirectories(root.resolve("kubejs/data"));
        Files.writeString(dir.resolve("paid_kits_known.json"), "{\"kits\":[\"new_kit\"]}");
        var kits = new PaidKitStore(root, List.of());
        assertEquals(3, kits.update("Guest", "extra", 3, true));
        assertEquals(4, kits.update("guest", "extra", 1, true));
        kits.remember("new_kit", false);
        kits.remember("another", true);
        var next = new PaidKitStore(root, List.of());
        assertEquals(Set.of("extra", "another"), next.kits());
        assertEquals(4, next.balance("Guest", "Extra"));
        assertThrows(IllegalArgumentException.class, () -> next.update("Guest", "broken kit", 1, true));
        assertThrows(IllegalArgumentException.class, () -> next.update("Guest", "extra", -1, false));
        assertThrows(ArithmeticException.class, () -> next.update("Guest", "extra", Integer.MAX_VALUE, true));
        assertEquals(4, next.balance("Guest", "extra"));
    }

    @Test void malformedDataCannotResetBalances() throws IOException {
        var legacy = Files.createDirectories(root.resolve("kubejs/data")).resolve("paid_kits.json");
        Files.writeString(legacy, "{\"player\":{\"bad\":-2}}");
        assertThrows(IllegalArgumentException.class, () -> new PaidKitStore(root, List.of()));
        var current = root.resolve("cointcore/paid-kits.json");
        assertFalse(Files.exists(current));
        Files.createDirectories(current.getParent());
        Files.writeString(current, "not json");
        assertThrows(RuntimeException.class, () -> new PaidKitStore(root, List.of()));
        assertEquals("not json", Files.readString(current));
    }

    @Test void failedWriteDoesNotConsumeInMemoryCredit() throws IOException {
        var store = new PaidKitStore(root, List.of());
        store.update("Guest", "ae", 1, true);
        var file = root.resolve("cointcore/paid-kits.json");
        Files.move(file, file.resolveSibling("original.json"));
        Files.createDirectory(file);
        assertThrows(IOException.class, () -> store.consume("Guest", "ae"));
        assertEquals(1, store.balance("Guest", "ae"));
    }
}
