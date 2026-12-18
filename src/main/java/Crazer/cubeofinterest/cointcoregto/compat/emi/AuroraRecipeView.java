package Crazer.cubeofinterest.cointcoregto.compat.emi;

import Crazer.cubeofinterest.cointcoregto.AuroraEmi;
import Crazer.cubeofinterest.cointcoregto.industry.CustomWorks;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Preserve GTOLib's native indexes and ordering. Only copy lists containing deferred recipes. */
public final class AuroraRecipeView implements EmiRecipeManager {
    private final EmiRecipeManager delegate;
    private record Catalogue(int slots, List<EmiRecipe> recipes, List<EmiRecipeCategory> categories) {}
    private volatile Catalogue catalogue;
    private volatile Map<Object,List<EmiRecipe>> materialInputs = Map.of();

    private AuroraRecipeView(EmiRecipeManager delegate) {
        this.delegate = delegate;
        catalogue();
    }

    public static EmiRecipeManager filter(EmiRecipeManager manager) {
        return manager instanceof AuroraRecipeView ? manager : new AuroraRecipeView(manager);
    }

    // A server recipe refresh rebuilds EMI's indices. Do not lose inactive controllers:
    // the same manager may need to show them after an operator registers a new shape.
    static EmiRecipeManager unfiltered(EmiRecipeManager manager) {
        return manager instanceof AuroraRecipeView view ? view.delegate : manager;
    }

    private Catalogue catalogue() {
        int slots = CustomWorks.activeMask();
        var current = catalogue;
        if (current == null || current.slots() != slots) {
            var categories = delegate.getCategories().stream().filter(c -> !hidden(c.getId())).toList();
            current = new Catalogue(slots, visible(delegate.getRecipes()), categories);
            catalogue = current;
        }
        return current;
    }

    /** Reindex only the changed machine and its material keys, never mutate EMI's worker-owned index. */
    public void materialsChanged(EmiRecipe recipe, List<EmiIngredient> previous) {
        var index = new LinkedHashMap<>(materialInputs);
        for (var inputs : List.of(previous, recipe.getInputs())) {
            for (var ingredient : inputs) for (var entry : ingredient.getEmiStacks()) {
                var existing = index.getOrDefault(entry.getKey(), List.of());
                if (existing.contains(recipe)) continue;
                var changed = new ArrayList<>(existing);
                changed.add(recipe);
                index.put(entry.getKey(), List.copyOf(changed));
            }
        }
        materialInputs = Map.copyOf(index);
    }

    private static boolean hidden(ResourceLocation id) {
        if (id == null || !id.getPath().startsWith("project_")) return false;
        var path = id.getPath();
        if (path.startsWith("project_custom_")) {
            // GT uses the controller ID for its multiblock page and prefixes each processing recipe with the type.
            if (id.getNamespace().equals("cointcoregto")) return CustomWorks.inactive(path);
            int slash = path.indexOf('/');
            if (slash > 0 && id.getNamespace().equals("gtceu")) return CustomWorks.inactive(path.substring(0, slash));
        }
        return AuroraEmi.hidden(id.toString());
    }

    private static List<EmiRecipe> visible(List<EmiRecipe> source) {
        List<EmiRecipe> kept = null;
        int index = 0;
        for (var recipe : source) {
            if (hidden(recipe.getId())) {
                if (kept == null) kept = new ArrayList<>(source.subList(0, index));
            } else if (kept != null) {
                kept.add(recipe);
            }
            index++;
        }
        return kept == null ? source : List.copyOf(kept);
    }

    @Override public List<EmiRecipeCategory> getCategories() { return catalogue().categories(); }
    @Override public List<EmiIngredient> getWorkstations(EmiRecipeCategory category) {
        return delegate.getWorkstations(category);
    }
    @Override public List<EmiRecipe> getRecipes() { return catalogue().recipes(); }
    @Override public List<EmiRecipe> getRecipes(EmiRecipeCategory category) {
        return visible(delegate.getRecipes(category));
    }
    @Override public EmiRecipe getRecipe(ResourceLocation id) {
        return hidden(id) ? null : delegate.getRecipe(id);
    }
    @Override public List<EmiRecipe> getRecipesByInput(EmiStack stack) {
        var base = visible(delegate.getRecipesByInput(stack));
        var changes = materialInputs.get(stack.getKey());
        if (changes == null) return base;
        var result = new ArrayList<>(base);
        for (var recipe : changes) {
            if (hidden(recipe.getId())) continue;
            boolean used = recipe.getInputs().stream().flatMap(i -> i.getEmiStacks().stream())
                    .anyMatch(stack::isEqual);
            if (!used) result.remove(recipe);
            else if (!result.contains(recipe)) result.add(recipe);
        }
        return List.copyOf(result);
    }
    @Override public List<EmiRecipe> getRecipesByOutput(EmiStack stack) {
        return visible(delegate.getRecipesByOutput(stack));
    }
}
