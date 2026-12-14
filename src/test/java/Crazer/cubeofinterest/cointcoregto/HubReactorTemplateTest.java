package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static Crazer.cubeofinterest.cointcoregto.HubReactorTemplate.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorTemplateTest {
    private static final BlockPos BASE = new BlockPos(-145, -57, 178);

    @Test void validatesInclusiveSelectionBeforeReadingChunks() {
        assertEquals(new Layout(1, 1, 1), Layout.between(BASE, BASE));
        assertEquals(new Layout(64, 32, 64), Layout.between(BASE.offset(63, -31, -63), BASE));
        assertEquals(MAX_VOLUME, new Layout(64, 32, 64).volume());
        assertThrows(IllegalArgumentException.class, () -> new Layout(64, 33, 64));
        assertThrows(IllegalArgumentException.class, () -> new Layout(0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> Layout.between(BASE, BASE.above(64)));
        assertThrows(IllegalArgumentException.class, () -> Layout.between(
                new BlockPos(Integer.MIN_VALUE, 0, 0), new BlockPos(Integer.MAX_VALUE, 0, 0)));
    }

    @Test void rotatesClockwiseAndKeepsTheEvenAxisCentred() {
        var shape = new Layout(4, 2, 3);
        assertEquals(BASE.offset(-2, 0, -1), shape.position(BASE, 0, 0));
        assertEquals(BASE.offset(1, 0, -2), shape.position(BASE, 1, 0));
        assertEquals(BASE.offset(1, 0, 1), shape.position(BASE, 2, 0));
        assertEquals(BASE.offset(-1, 0, 1), shape.position(BASE, 3, 0));
        assertEquals(BASE.offset(-1, 1, 1), shape.position(BASE, 1, 23));
        assertEquals(BASE.offset(1, 1, -2), shape.position(BASE, 3, 23));
        assertThrows(IllegalArgumentException.class, () -> shape.min(BASE, 4));
        assertThrows(IllegalArgumentException.class, () -> shape.max(BASE, -1));
        assertThrows(IllegalArgumentException.class, () -> shape.position(BASE, 5, 0));
    }

    @Test void rotationsAreBijectiveAcrossAllAxisParities() {
        for (int w : new int[]{1, 4, 5, 64}) for (int d : new int[]{1, 2, 3, 8}) {
            var shape = new Layout(w, 3, d);
            for (int turns = 0; turns < 4; turns++) {
                int dx = turns % 2 == 0 ? w : d, dz = turns % 2 == 0 ? d : w;
                var min = shape.min(BASE, turns);
                assertEquals(BASE.offset(-dx / 2, 0, -dz / 2), min);
                assertEquals(min.offset(dx - 1, 2, dz - 1), shape.max(BASE, turns));
                var occupied = new HashSet<BlockPos>();
                for (int cell = 0; cell < shape.volume(); cell++) {
                    var p = shape.position(BASE, turns, cell);
                    assertEquals(BASE.getY() + cell / (w * d), p.getY());
                    assertTrue(occupied.add(p));
                }
                for (var p : BlockPos.betweenClosed(min, shape.max(BASE, turns))) assertTrue(occupied.contains(p));
            }
        }
    }

    @Test void sparseHalvesAndCentreUseTheirOwnBottomUpProgress() {
        var shape = new Layout(5, 3, 1);
        int[] cells = {0, 2, 4, 6, 7, 11};
        int[] thresholds = shape.thresholds(cells);
        assertArrayEquals(new int[]{3334, 5000, 10000, 6667, 10000, 10000}, thresholds);
        for (int i = 0; i < cells.length; i++) {
            assertFalse(shape.earned(cells[i], thresholds[i], 0, 0));
            assertTrue(shape.earned(cells[i], thresholds[i], 10000, 10000));
        }
        assertFalse(shape.earned(0, thresholds[0], 3333, 10000));
        assertTrue(shape.earned(0, thresholds[0], 3334, 0));
        assertTrue(shape.earned(2, thresholds[1], 0, 10000));
        assertFalse(shape.earned(2, thresholds[1], 9999, 0));
        assertFalse(shape.earned(4, thresholds[2], 10000, 0));
        assertTrue(shape.earned(4, thresholds[2], 0, 10000));
        assertFalse(shape.earned(7, thresholds[4], 10000, 9999));
        assertArrayEquals(new int[]{5000, 10000, 5000, 10000}, new Layout(4, 1, 1).thresholds(new int[]{0, 1, 2, 3}));
    }

    @Test void onlyPassiveVanillaTypesAreEligibleForThePalette() {
        assertTrue(decorative(ResourceLocation.tryParse("minecraft:stone_stairs"), StairBlock.class));
        assertTrue(decorative(ResourceLocation.tryParse("minecraft:sea_lantern"), Block.class));
        assertTrue(decorative(ResourceLocation.tryParse("minecraft:iron_bars"), IronBarsBlock.class));
        assertTrue(decorative(ResourceLocation.tryParse("minecraft:waxed_cut_copper"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("other:stone_stairs"), StairBlock.class));
        assertTrue(decorative(ResourceLocation.tryParse("xtonesreworked:tank_block_7"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("xtonesreworked:tank_block_16"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("xtonesreworked:tank_block_7"), ChestBlock.class));
        assertFalse(decorative(ResourceLocation.tryParse("xtonesreworked:flat_lamp"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("xtonesreworked:zane_block_0"), ChestBlock.class));
        assertFalse(decorative(ResourceLocation.tryParse("factory_blocks:fan_on"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("minecraft:bedrock"), Block.class));
        assertFalse(decorative(ResourceLocation.tryParse("minecraft:chest"), ChestBlock.class));
        assertFalse(decorative(ResourceLocation.tryParse("minecraft:white_concrete_powder"), ConcretePowderBlock.class));
        assertFalse(decorative(ResourceLocation.tryParse("minecraft:command_block"), CommandBlock.class));
        assertFalse(decorative(ResourceLocation.tryParse("minecraft:piston"), net.minecraft.world.level.block.piston.PistonBaseBlock.class));
    }

    @Test void rejectsCorruptDataBeforeResolvingAnyBlockStates() {
        int[] cells = {0, 2}, states = {0, 0};
        var tag = new CompoundTag();
        tag.putInt("Version", 1);
        tag.putInt("Width", 3);
        tag.putInt("Height", 1);
        tag.putInt("Depth", 1);
        var palette = new ListTag();
        var entry = new CompoundTag();
        entry.putString("Name", "minecraft:stone");
        palette.add(entry);
        tag.put("Palette", palette);
        tag.putIntArray("States", states);
        for (int[] invalid : new int[][]{{}, {0, 0}, {-1, 1}, {2, 1}, {0, 3}, new int[MAX_BLOCKS + 1]}) {
            tag.putIntArray("Cells", invalid);
            assertThrows(IllegalArgumentException.class, () -> HubReactorTemplate.load(tag));
        }
        tag.putIntArray("Cells", cells);
        for (int[] invalid : new int[][]{{0}, {-1, 0}, {0, 1}}) {
            tag.putIntArray("States", invalid);
            assertThrows(IllegalArgumentException.class, () -> HubReactorTemplate.load(tag));
        }
        tag.putIntArray("States", states);
        tag.putInt("Version", 2);
        assertThrows(IllegalArgumentException.class, () -> HubReactorTemplate.load(tag));
        tag.putInt("Version", 1);
        tag.putByte("Width", (byte) 3);
        assertThrows(IllegalArgumentException.class, () -> HubReactorTemplate.load(tag));
        tag.putInt("Width", 3);
        entry.putString("Name", "other:unsupported");
        assertThrows(IllegalArgumentException.class, () -> HubReactorTemplate.load(tag));
    }
}
