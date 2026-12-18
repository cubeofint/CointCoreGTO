package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** GT memoizes its patterns. Keep their symbols live without rebuilding controllers or touching worlds. */
record ProjectMaterial(String slot, Block original, Block odyssey, Block[] defaults) {
    private static volatile Map<String, PredicateBlocks> overrides = Map.of();

    static void publish(Map<String, PredicateBlocks> next) {
        overrides = Map.copyOf(next);
    }

    static ProjectMaterial fixed(Block block) {
        return new ProjectMaterial("", block, block, new Block[]{block});
    }

    static ProjectMaterial resolve(String machine, char code, Block original) {
        var replacement = OdysseyPalette.replacement(machine, code);
        var block = replacement == null ? original : ForgeRegistries.BLOCKS.getValue(new ResourceLocation(replacement));
        if (block == null || block == Blocks.AIR) {
            throw new IllegalStateException("Missing " + replacement + " for " + machine + " (" + code + ")");
        }
        // GT builds from the first candidate. Keep the optional skin valid on existing machines.
        return new ProjectMaterial(machine + "/" + code, original, block,
                block == original ? new Block[]{original} : new Block[]{original, block});
    }

    PredicateBlocks selection(List<Block> newestFirst) {
        var ordered = new LinkedHashSet<>(newestFirst);
        ordered.add(original);
        ordered.add(odyssey);
        return new PredicateBlocks(ordered.toArray(Block[]::new));
    }

    private Block[] candidates() {
        var custom = overrides.get(slot);
        return custom == null ? defaults : custom.candidates.get();
    }

    Block primary() {
        return candidates()[0];
    }

    TraceabilityPredicate predicate() {
        if (slot.isEmpty()) return Predicates.blocks(original);
        // The build terminal picks the first candidate and needs all legacy candidates for demolition.
        var normal = new PredicateBlocks(defaults);
        return new TraceabilityPredicate(state -> matches(state.getBlockState()),
                () -> overrides.getOrDefault(slot, normal).blockInfo.get(), this::candidates);
    }

    boolean matches(BlockState state) {
        for (var block : candidates()) if (state.is(block)) return true;
        return false;
    }

    boolean matches(ItemStack stack) {
        for (var block : candidates()) if (stack.is(block.asItem())) return true;
        return false;
    }
}
