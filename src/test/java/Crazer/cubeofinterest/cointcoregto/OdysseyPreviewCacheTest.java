package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class OdysseyPreviewCacheTest {
    @Test void refreshesOnlyOldMachineListsAndKeepsWhitePanels(@TempDir Path game) throws IOException {
        var dir = Files.createDirectories(game.resolve("gtocore/cache/multiblock"));
        String old = "cointcoregto\0project_press\0factory_blocks\0sturdy";
        var press = Files.writeString(dir.resolve("project_press"), old);
        var extra = Files.write(dir.resolve("project_press_parts"), new byte[]{0});
        var updated = Files.writeString(dir.resolve("project_zenith"), "cointcoregto\0project_zenith\0odyssey_casing");
        var unrelated = Files.writeString(dir.resolve("project_custom_01"), "cointcoregto\0project_custom_01\0sturdy");
        var unknown = Files.writeString(dir.resolve("project_compactor"), "unrecognised");
        OdysseyPreviewCache.refresh(game);
        assertFalse(Files.exists(press));
        assertFalse(Files.exists(extra));
        assertTrue(Files.exists(updated) && Files.exists(unknown) && Files.exists(unrelated));
        try (var backups = Files.newDirectoryStream(dir, "project_press.pre-odyssey-*")) {
            assertEquals(old, Files.readString(backups.iterator().next()));
        }
        Files.writeString(press, "cointcoregto\0project_press\0odyssey_casing");
        Files.write(extra, new byte[]{0});
        OdysseyPreviewCache.refresh(game);
        assertTrue(Files.exists(press) && Files.exists(extra));
    }

    @Test void refreshesUpperTiersAndPreviouslyWhiteZenithBaseOnlyOnce(@TempDir Path game) throws IOException {
        var dir = Files.createDirectories(game.resolve("gtocore/cache/multiblock"));
        var max = Files.writeString(dir.resolve("project_architect"), "cointcoregto\0project_architect\0steel_panel");
        String pages = "cointcoregto\0project_zenith\0odyssey_casing\0project_zenith_max\0";
        var lift = Files.writeString(dir.resolve("project_zenith"), pages + "steel_plating");
        OdysseyPreviewCache.refresh(game);
        assertFalse(Files.exists(max));
        assertFalse(Files.exists(lift));
        Files.writeString(max, "cointcoregto\0project_architect\0odyssey_casing");
        Files.writeString(lift, pages + "odyssey_frame");
        OdysseyPreviewCache.refresh(game);
        assertTrue(Files.exists(max) && Files.exists(lift));
    }
}
