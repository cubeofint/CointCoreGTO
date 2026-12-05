package Crazer.cubeofinterest.cointcoregto.cosmetic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CosmeticsTest {
    @TempDir Path directory;

    @Test
    void prefixIsLimitedByCodePointsAndCannotInjectFormatting() {
        CosmeticSelection emoji = CosmeticSelection.EMPTY.with("prefix", "🚀".repeat(8));
        assertEquals(8, emoji.prefix().codePointCount(0, emoji.prefix().length()));
        assertThrows(IllegalArgumentException.class, () -> CosmeticSelection.EMPTY.with("prefix", "🚀".repeat(9)));
        for (String invalid : new String[]{"§cAdmin", "a\nb", "a\tb", "\u202EAdmin", "\uD800", "a\u2028b"}) {
            assertThrows(IllegalArgumentException.class, () -> CosmeticSelection.EMPTY.with("prefix", invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> CosmeticSelection.EMPTY.with("chat_color", "ff0000"));
        assertThrows(IllegalArgumentException.class, () -> CosmeticSelection.EMPTY.with("unknown", "x"));
        assertEquals("a", CosmeticSelection.EMPTY.with("chat_color", "A").chatColor());
    }

    @Test
    void valuesSurviveRestartAndResetOnlyClearsTheSelectedField() throws Exception {
        Path file = directory.resolve("cosmetics.json");
        UUID player = UUID.randomUUID();
        CosmeticStore first = new CosmeticStore(file);
        first.set(player, "prefix", "Мастер");
        first.set(player, "chat_color", "e");
        CosmeticStore reload = new CosmeticStore(file);
        reload.load();
        assertEquals("Мастер", reload.selection(player).prefix());
        reload.set(player, "prefix", "reset");
        CosmeticStore afterReset = new CosmeticStore(file);
        afterReset.load();
        assertEquals("", afterReset.selection(player).prefix());
        assertEquals("e", afterReset.selection(player).chatColor());
    }

    @Test
    void malformedStoredPreferencesAreNotOverwritten() throws Exception {
        Path file = directory.resolve("cosmetics.json");
        String invalid = "{\"" + UUID.randomUUID() + "\":{\"prefix\":\"§cBAD\",\"prefixColor\":\"\",\"nameColor\":\"\",\"chatColor\":\"\"}}";
        Files.writeString(file, invalid);
        CosmeticStore store = new CosmeticStore(file);
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.set(UUID.randomUUID(), "prefix", "OK"));
        assertEquals(invalid, Files.readString(file));
    }

    @Test
    void failureToReplaceFileDoesNotChangeTheVisiblePreferences() throws Exception {
        Path file = directory.resolve("cosmetics.json");
        Path backup = directory.resolve("old.json");
        UUID player = UUID.randomUUID();
        CosmeticStore store = new CosmeticStore(file);
        store.set(player, "prefix", "Old");
        Files.move(file, backup);
        Files.createDirectory(file);
        Path blocker = file.resolve("blocker");
        Files.writeString(blocker, "block replacement");
        assertThrows(IOException.class, () -> store.set(player, "prefix", "New"));
        assertEquals("Old", store.selection(player).prefix());
        Files.delete(blocker);
        Files.delete(file);
        Files.move(backup, file);
        CosmeticStore reload = new CosmeticStore(file);
        reload.load();
        assertEquals("Old", reload.selection(player).prefix());
    }

    @Test
    void revocationRestoresTheRankStyleWithoutDeletingSavedPreferences() {
        CosmeticSelection selected = new CosmeticSelection("Custom", "d", "b", "e");
        String original = CosmeticFormat.identity("§6[HV] ", "§c[Админ] ", "Steve", "§a[Singularity] ",
                selected, CosmeticFormat.Rights.NONE);
        assertEquals("§6[HV] §c[Админ] §a[Singularity] §fSteve§r", original);
        String custom = CosmeticFormat.identity("§6[HV] ", "§c[Админ] ", "Steve", "§a[Singularity] ",
                selected, new CosmeticFormat.Rights(true, true, true, true));
        assertEquals("§6[HV] §c[Админ] §d[Custom]§r §bSteve§r", custom);
        assertFalse(custom.contains("Singularity"));
        assertEquals("Custom", selected.prefix());
    }

    @Test
    void colorChangesOnlyTheDonorLabelAndDoesNotDuplicateIt() {
        String name = CosmeticFormat.identity("§6[HV] §a[Thorium] ", "§c[Админ] ", "Steve", "§a[Thorium] ",
                CosmeticSelection.EMPTY.with("prefix_color", "b"), new CosmeticFormat.Rights(false, true, false, false));
        assertEquals("§6[HV] §c[Админ] §b[Thorium]§r §fSteve§r", name);
    }

    @Test
    void tabAppliesDonorAndNameColorsSeparatelyAndUsesRankLabelOnReset() {
        var selected = new CosmeticSelection("Мастер", "c", "d", "3");
        var rights = new CosmeticFormat.Rights(true, true, true, true);
        assertEquals("&c[Мастер]&r&d ", CosmeticFormat.tabPrefix("§b[Singularity]§r ", selected, rights));
        assertEquals("&c[Singularity]&r&d ", CosmeticFormat.tabPrefix("§b[Singularity]§r ", selected.with("prefix", "reset"), rights));
        assertEquals("&b[Singularity]&r ", CosmeticFormat.tabPrefix("§b[Singularity]§r ", selected, CosmeticFormat.Rights.NONE));
        assertEquals("", CosmeticFormat.tabPrefix("", selected, CosmeticFormat.Rights.NONE));
        assertEquals("&c[Singularity]&r&d ", CosmeticFormat.tabPrefix("§b[Singularity]§r ", selected.with("prefix", "A&B"), rights));
    }
}
