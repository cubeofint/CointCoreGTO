package Crazer.cubeofinterest.cointcoregto.industry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaletteBookTest {
    private static final String PRESS = "project_press";
    private static final String ID = "factory_blocks:sturdy";
    private static final Map<Character,String> STOCK = Map.of('D', ID);

    @Test void classicCanBeSelectedAndResetToOdysseyWithoutLosingCompatibility() {
        var classic = Map.of('D', ProjectWorksLayout.press().panels().get('D'));
        var skin = OdysseyPalette.replacement(PRESS, 'D');
        assertEquals(STOCK, classic);
        assertEquals("cointcoregto:odyssey_casing", skin);
        var defaults = Map.of('D', skin);
        assertSame(PaletteBook.EMPTY, PaletteBook.EMPTY.apply(0, PRESS, defaults, defaults));
        var selected = PaletteBook.EMPTY.apply(0, PRESS, defaults, classic);
        assertEquals(List.of(ID), selected.machines().get(PRESS).get('D'));
        var reset = selected.apply(1, PRESS, defaults, defaults);
        assertEquals(List.of(skin, ID), reset.machines().get(PRESS).get('D'));
        assertSame(reset, reset.apply(2, PRESS, defaults, defaults));
    }

    @Test void previousChoicesAreLocalAndPersistAfterReset(@TempDir Path dir) throws IOException {
        var path = dir.resolve("config/cointcoregto/project_materials.json");
        var book = PaletteBook.read(path);
        assertEquals(PaletteBook.EMPTY, book);
        assertSame(book, book.apply(0, PRESS, STOCK, STOCK));
        book = book.apply(0, PRESS, STOCK, Map.of('D', "minecraft:diamond_block"));
        book = book.apply(1, PRESS, STOCK, Map.of('D', "minecraft:glass"));
        book = book.apply(2, "project_laser", STOCK, Map.of('D', "minecraft:copper_block"));
        book = book.apply(3, PRESS, STOCK, STOCK);
        book.write(path);
        assertEquals(book, PaletteBook.read(path));
        assertEquals(List.of(ID, "minecraft:glass", "minecraft:diamond_block"), book.machines().get(PRESS).get('D'));
        assertEquals(List.of("minecraft:copper_block"), book.machines().get("project_laser").get('D'));
        book = book.apply(4, PRESS, STOCK, Map.of('D', "minecraft:diamond_block"));
        book.write(path);
        assertEquals(List.of("minecraft:diamond_block", "minecraft:glass"), PaletteBook.read(path).machines().get(PRESS).get('D'));
    }

    @Test void rejectUnknownSlotsEmptyRowsAndStaleEditors() {
        var book = PaletteBook.EMPTY.apply(0, PRESS, STOCK, Map.of('D', "minecraft:glass"));
        assertThrows(IllegalArgumentException.class, () -> book.apply(0, PRESS, STOCK, STOCK));
        assertThrows(IllegalArgumentException.class, () -> book.apply(1, PRESS, STOCK, Map.of('D', ID, 'X', ID)));
        assertThrows(IllegalArgumentException.class, () -> book.apply(1, PRESS, STOCK, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> book.apply(1, PRESS, STOCK, Map.of('D', "A BAD ID")));
        assertThrows(RuntimeException.class, () -> PaletteBook.decode("{"));
        assertThrows(RuntimeException.class, () -> PaletteBook.decode("null"));
        assertThrows(RuntimeException.class, () -> PaletteBook.decode("{\"revision\":2,\"machines\":{\"project_press\":{\"A\":[]}}}"));
        assertEquals(1, book.revision());
    }

    @Test void fullHistoryNeverEvictsMaterialsAndCanRevertToStock() {
        var book = PaletteBook.EMPTY;
        for (int i=0; i<63; i++) book = book.apply(i, PRESS, STOCK, Map.of('D', "m:panel_"+i));
        var last = book;
        assertThrows(IllegalArgumentException.class, () -> last.apply(63, PRESS, STOCK, Map.of('D', "m:extra")));
        book = book.apply(63, PRESS, STOCK, STOCK);
        assertEquals(64, book.machines().get(PRESS).get('D').size());
        book = book.apply(64, PRESS, STOCK, Map.of('D', "m:panel_0"));
        assertEquals(63, book.machines().get(PRESS).get('D').size());
    }

    @Test void towerMaterialsHaveSeparateSymbolsAndNeverMoveCores() {
        var base = ZenithLayout.build();
        var full = ZenithLayout.upgraded(base, i -> "module:" + i, true, true);
        var seen = new HashSet<Character>();
        for (int stage=1; stage<=8; stage++) {
            var tower = ZenithLayout.module(full, stage);
            for (char code : tower.materials()) {
                assertTrue(seen.add(code));
                assertFalse(base.materials().contains(code));
                if (Character.isDigit(code)) assertEquals((char)('0'+stage), code);
                else assertEquals(stage, code / 128);
            }
            for (var part : ZenithLayout.MODULES) if (part.stage()==stage) {
                char code = tower.aisles()[part.z()+24][part.y()].charAt(part.x()+24);
                assertEquals(ZenithLayout.stageCode(stage, part.code()), code);
                assertEquals(full.aisles()[part.z()+24][part.y()].charAt(part.x()+24), code);
                assertEquals(part.code(), (char)(code % 128));
            }
        }
    }
}
