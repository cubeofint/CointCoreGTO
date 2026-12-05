package Crazer.cubeofinterest.cointcoregto.building;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DecorativeIdsTest {
    @Test
    void supportsDecorativeMaterialFamiliesOnly() {
        for (String id : new String[]{"minecraft:stone", "minecraft:oak_planks", "minecraft:black_concrete",
                "minecraft:light_blue_stained_glass", "minecraft:stone_brick_stairs", "minecraft:air",
                "chisel:array/stone", "chisel:pillar/white_concrete", "chisel:braid/oak_planks",
                "gtceu:light_concrete", "gtceu:cracked_dark_concrete_bricks"}) {
            assertTrue(DecorativeIds.allowed(id), id);
        }
    }

    @Test
    void doesNotTrustNamespaceOrConcreteSubstring() {
        for (String id : new String[]{"minecraft:diamond_block", "minecraft:quartz_block", "minecraft:diamond_ore",
                "minecraft:chest", "minecraft:water", "minecraft:sand", "minecraft:gravel", "minecraft:anvil",
                "minecraft:concrete_powder", "minecraft:white_concrete_powder", "minecraft:redstone_lamp",
                "chisel:array/coal_block", "chisel:pillar/redstone_block", "chisel:bismuth/diamond_block",
                "chisel:array/glowstone", "chisel:array/ice", "chisel:unknown/stone", "chisel:array/stone/ore",
                "gtceu:concrete_machine", "gtceu:concrete_ore", "other:light_concrete", "other:stone",
                "stone", "minecraft:stone:0", "#minecraft:stone", "minecraft:stone{BlockEntityTag:{}}"}) {
            assertFalse(DecorativeIds.allowed(id), id);
        }
    }

    @Test
    void rejectsResourceTagsRegardlessOfDecorativeIdentity() {
        for (String tag : new String[]{"ores", "ores/diamond", "diamond_ores", "storage_blocks", "storage_blocks/iron",
                "raw_materials/copper", "gems/diamond", "ingots/gold"}) assertTrue(DecorativeIds.protectedTag(tag), tag);
        assertFalse(DecorativeIds.protectedTag("mineable/pickaxe"));
        assertFalse(DecorativeIds.protectedTag("concrete"));
        assertFalse(DecorativeIds.protectedTag("planks"));
    }
}
