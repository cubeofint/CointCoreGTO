package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import Crazer.cubeofinterest.cointcoregto.compat.emi.AuroraRecipeView;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.client.renderer.MultiblockInWorldPreviewRenderer;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.registry.EmiRecipes;
import dev.emi.emi.runtime.EmiReloadManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Client thread only. GTO 0.5.6 keeps shape pages, preview scenes and EMI inputs separately.
 * Never re-run GTO's global init or construct new EMI recipes: both can persist server-specific
 * choices in the shared installation's gtocore/cache/multiblock folder. */
final class PaletteClientCache {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:Palette");
    private static final Map<MultiblockMachineDefinition, List<ItemStack>> PENDING = new IdentityHashMap<>();

    private PaletteClientCache() {}

    static void refresh(Set<String> machineIds) {
        if (machineIds.isEmpty()) return;
        try {
            var level = Minecraft.getInstance().level;
            if (level != null && accessible(MultiblockInWorldPreviewRenderer.class, "LAST_POS").get(null) instanceof BlockPos pos
                    && level.hasChunkAt(pos) && level.getBlockState(pos).getBlock() instanceof MetaMachineBlock controller
                    && machineIds.stream().anyMatch(id -> PaletteCatalog.definition(id) == controller.getDefinition())) {
                MultiblockInWorldPreviewRenderer.removePreview(pos);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOG.warn("Cannot dismiss the active GT construction preview", e);
        }
        if (!ModList.get().isLoaded("emi") || !ModList.get().isLoaded("gtocore")) return;
        for (String id : machineIds) {
            try {
                var definition = PaletteCatalog.definition(id);
                PENDING.put(definition, replacePages(definition, PaletteCatalog.shapes(id)));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOG.warn("Cannot update the GTO preview for {}", id, e);
            }
        }
        flush();
    }

    private static Field accessible(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static List<ItemStack> replacePages(MultiblockMachineDefinition definition, List<MultiblockShapeInfo> shapes)
            throws ReflectiveOperationException {
        // PatternPreview calls definition.clear() after opening a machine once. Its backing
        // array can already be null. The field name is obfuscated, so identify it by exact type.
        var type = Class.forName("com.gtolib.api.machine.MultiblockDefinition$Pattern");
        var constructor = type.getConstructor(Supplier.class, List.class);
        Object[] pages = (Object[]) Array.newInstance(type, shapes.size());
        var field = Arrays.stream(definition.getClass().getDeclaredFields())
                .filter(f -> f.getType() == pages.getClass()).findFirst()
                .orElseThrow(() -> new NoSuchFieldException("GTO pattern pages"));
        field.setAccessible(true);
        var scenes = (Map<?, ?>) accessible(Class.forName("com.gtocore.client.gui.PatternPreview"), "CACHE").get(null);
        List<ItemStack> base = List.of();
        for (int i = 0; i < shapes.size(); i++) {
            var shape = shapes.get(i);
            var items = parts(definition, shape);
            if (i == 0) base = items;
            Supplier<List<MultiblockShapeInfo>> supplier = () -> List.of(shape);
            pages[i] = constructor.newInstance(supplier, items);
        }
        field.set(definition, pages);
        // GTO clears the vanilla GT shape supplier after its first widget is built.
        // Restore the same snapshot for GT callers until that widget is opened again.
        definition.setShapes(() -> shapes);
        scenes.remove(definition);
        return base;
    }

    // The supplied shape includes the actual controller, hatches and (on page 1) all eight
    // Zenith modules. Count the chosen blocks, not all the alternatives allowed by the pattern.
    static List<ItemStack> parts(MultiblockMachineDefinition definition, MultiblockShapeInfo shape) {
        Map<Item, ItemStack> counts = new LinkedHashMap<>();
        for (var layer : shape.getBlocks()) for (var row : layer) for (var info : row) {
            if (info == null || info.getBlockState().isAir()) continue;
            var stack = info.getItemStackForm();
            if (stack.isEmpty()) continue;
            var existing = counts.get(stack.getItem());
            if (existing == null) counts.put(stack.getItem(), stack.copyWithCount(1));
            else existing.grow(1);
        }
        var result = new ArrayList<>(counts.values());
        result.sort(Comparator.comparingInt((ItemStack stack) -> stack.is(definition.asItem()) ? 0
                : stack.getItem() instanceof MetaMachineItem ? 1 : 2)
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed()));
        return result;
    }

    // Keep Forge's event handler scan independent of the optional EMI API.
    @Mod.EventBusSubscriber(modid = "cointcoregto", value = Dist.CLIENT)
    public static final class PendingSync {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END && !PENDING.isEmpty()) flush();
        }
    }

    private static void flush() {
        // EMI's background sort reads the same recipe objects and replaces its manager at the end.
        if (PENDING.isEmpty()) return;
        try {
            if (EmiReloadManager.getStatus() == 1 || EmiRecipes.activeWorker != null) return;
            if (PENDING.keySet().stream().anyMatch(d -> CustomWorks.ids().contains(d.getName())))
                CustomWorks.refreshIndex();
            var recipes = Class.forName("com.gtocore.common.data.GTORecipes").getField("EMI_RECIPES").get(null);
            if (!(recipes instanceof Iterable<?> all)) {
                PENDING.clear();
                return;
            }
            var type = Class.forName("com.gtocore.integration.emi.multipage.MultiblockInfoEmiRecipe");
            Field target = type.getField("definition");
            for (var entry : all) {
                if (!type.isInstance(entry) || !(entry instanceof EmiRecipe recipe)) continue;
                var definition = (MultiblockMachineDefinition) target.get(recipe);
                var items = PENDING.get(definition);
                if (items == null) continue;
                try {
                    type.getField("i").setInt(recipe, 0);
                    type.getField("patterns").set(recipe, null);
                    updateInputs(recipe, definition, items);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    LOG.warn("Cannot refresh EMI inputs for {}", definition.getId(), e);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOG.warn("Cannot refresh EMI multiblock inputs", e);
        }
        PENDING.clear();
    }

    private static void updateInputs(EmiRecipe recipe, MultiblockMachineDefinition definition, List<ItemStack> items)
            throws ReflectiveOperationException {
        // Match MultiblockInfoEmiRecipe: alternative input groups first, then the base parts.
        Set<Set<Item>> alternatives = new LinkedHashSet<>();
        collect(alternatives, definition.getPatternFactory());
        collect(alternatives, definition.getSubPatternFactory());
        List<EmiIngredient> next = new ArrayList<>();
        alternatives.forEach(group -> next.add(EmiIngredient.of(group.stream().map(EmiStack::of).toList(), 1)));
        items.forEach(item -> next.add(EmiStack.of(item)));
        var inputs = recipe.getInputs();
        var previous = List.copyOf(inputs);
        inputs.clear();
        inputs.addAll(next);
        var manager = EmiApi.getRecipeManager();
        if (manager instanceof AuroraRecipeView view && manager.getRecipes(recipe.getCategory()).contains(recipe))
            view.materialsChanged(recipe, previous);
    }

    private static void collect(Set<Set<Item>> groups, Supplier<BlockPattern>[] factories) {
        if (factories == null) return;
        for (var supplier : factories) {
            var pattern = supplier.get();
            if (pattern == null || pattern.predicates == null) continue;
            for (var predicate : pattern.predicates) {
                addCandidates(groups, predicate.common);
                addCandidates(groups, predicate.limited);
            }
        }
    }

    private static void addCandidates(Set<Set<Item>> groups, List<SimplePredicate> list) {
        for (var predicate : list) {
            if (predicate == null || predicate.candidates == null) continue;
            Set<Item> choices = new LinkedHashSet<>();
            for (var stack : predicate.getCandidates()) {
                if (!stack.isEmpty() && !stack.is(Items.BARRIER)) choices.add(stack.getItem());
            }
            if (choices.size() > 1) groups.add(choices);
        }
    }
}
