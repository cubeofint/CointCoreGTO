package Crazer.cubeofinterest.cointcoregto.building;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Set;

final class DecorativePolicy {
    // Exact classes deliberately reject subclass overrides with onPlace/onRemove/BE side effects.
    private static final Set<Class<?>> PASSIVE_CLASSES = Set.of(Block.class, AirBlock.class,
            RotatedPillarBlock.class, SlabBlock.class, StairBlock.class, WallBlock.class,
            GlassBlock.class, StainedGlassBlock.class, IronBarsBlock.class, StainedGlassPaneBlock.class,
            TintedGlassBlock.class, HalfTransparentBlock.class, GlazedTerracottaBlock.class);

    private DecorativePolicy() {}

    static BlockState parse(String text) throws CommandSyntaxException {
        if (text.length() > 256 || text.indexOf('{') >= 0 || text.indexOf('}') >= 0 || text.indexOf('#') >= 0) {
            throw new IllegalArgumentException("Укажите один декоративный блок[state], без NBT и тегов");
        }
        StringReader reader = new StringReader(text);
        // Unlike BlockInput/place, this never loads block entity NBT or copies the held item's data.
        BlockStateParser.BlockResult parsed = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), reader, false);
        reader.skipWhitespace();
        if (reader.canRead() || parsed.nbt() != null || !allowed(parsed.blockState())) {
            throw new IllegalArgumentException("Этот блок или его состояние не разрешены для //dset");
        }
        return parsed.blockState();
    }

    static boolean allowed(BlockState state) {
        if (state == null) return false;
        Block block = state.getBlock();
        if (!DecorativeIds.allowed(BuiltInRegistries.BLOCK.getKey(block).toString())
                || !PASSIVE_CLASSES.contains(block.getClass())
                || block instanceof EntityBlock || block instanceof FallingBlock || block instanceof LiquidBlock
                || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                || state.isRandomlyTicking() || state.isSignalSource() || state.hasAnalogOutputSignal()
                || state.getLightEmission() != 0
                || state.getTags().anyMatch(tag -> DecorativeIds.protectedTag(tag.location().getPath()))) return false;
        if (state.isAir()) return true;
        if (!(block.asItem() instanceof BlockItem item) || item.getBlock() != block) return false;
        return item.builtInRegistryHolder().tags()
                .noneMatch(tag -> DecorativeIds.protectedTag(tag.location().getPath()));
    }
}
