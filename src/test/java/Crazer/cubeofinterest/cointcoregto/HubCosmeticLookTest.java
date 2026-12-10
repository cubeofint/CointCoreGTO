package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubCosmeticLookTest {
    @Test
    void preservesPaletteAndTrailWithoutSendingInventoryData() {
        CompoundTag look = HubCosmeticLook.decode("""
                {back:{id:"coint_cosmetics:winter_wings",Count:42b,tag:{CosmeticVariant:"red_white",coint_trail:0b,Other:"ignore"}},
                 head:{id:"minecraft:diamond_helmet",Count:1b},pet:{id:"coint_cosmetics:winter_fox",Count:1b}}
                """);
        assertEquals(2, look.size());
        CompoundTag wings = look.getCompound("back");
        assertEquals("coint_cosmetics:winter_wings", wings.getString("id"));
        assertEquals((byte) 1, wings.getByte("Count"));
        CompoundTag options = wings.getCompound("tag");
        assertEquals("red_white", options.getString("CosmeticVariant"));
        assertTrue(options.contains("coint_trail"));
        assertFalse(options.getBoolean("coint_trail"));
        assertFalse(options.contains("Other"));
    }

    @Test
    void acceptsAnEmptyOutfitAndIgnoresInvalidPayloads() {
        assertTrue(HubCosmeticLook.decode(HubCosmeticLook.EMPTY).isEmpty());
        assertTrue(HubCosmeticLook.decode("{").isEmpty());
        assertTrue(HubCosmeticLook.decode("x".repeat(HubCosmeticLook.MAX_LENGTH + 1)).isEmpty());
        assertTrue(HubCosmeticLook.decode("{head:{id:\"coint_cosmetics:visor\",Count:0b}}").isEmpty());
    }
}
