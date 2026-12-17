package Crazer.cubeofinterest.cointcoregto.compat.emi;

import Crazer.cubeofinterest.cointcoregto.AuroraEmi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Preserve GTOLib's native indexes and ordering. Only copy lists containing deferred recipes. */
public final class AuroraRecipeView implements EmiRecipeManager {
    private final EmiRecipeManager delegate;
    private final List<EmiRecipe> recipes;

    private AuroraRecipeView(EmiRecipeManager delegate, List<EmiRecipe> recipes) {
        this.delegate = delegate;
        this.recipes = recipes;
    }

    public static EmiRecipeManager filter(EmiRecipeManager manager) {
        var all = manager.getRecipes();
        var visible = visible(all);
        return all == visible ? manager : new AuroraRecipeView(manager, visible);
    }

    private static boolean hidden(ResourceLocation id) {
        return id != null && id.getPath().startsWith("project_") && AuroraEmi.hidden(id.toString());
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

    @Override public List<EmiRecipeCategory> getCategories() { return delegate.getCategories(); }
    @Override public List<EmiIngredient> getWorkstations(EmiRecipeCategory category) {
        return delegate.getWorkstations(category);
    }
    @Override public List<EmiRecipe> getRecipes() { return recipes; }
    @Override public List<EmiRecipe> getRecipes(EmiRecipeCategory category) {
        return visible(delegate.getRecipes(category));
    }
    @Override public EmiRecipe getRecipe(ResourceLocation id) {
        return hidden(id) ? null : delegate.getRecipe(id);
    }
    @Override public List<EmiRecipe> getRecipesByInput(EmiStack stack) {
        return visible(delegate.getRecipesByInput(stack));
    }
    @Override public List<EmiRecipe> getRecipesByOutput(EmiStack stack) {
        return visible(delegate.getRecipesByOutput(stack));
    }
}
