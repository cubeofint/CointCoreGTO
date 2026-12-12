package Crazer.cubeofinterest.cointcoregto.recipe;

import com.gregtechceu.gtceu.api.recipe.GTRecipeDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.handler.IRecipeHandlerHolder;
import com.gregtechceu.gtceu.api.recipe.handler.RecipeHandlerUnit;

/** Only for editor definitions that the completed GTO assembler index cannot find. */
final class GtoAssemblerFallback implements GTRecipeType.ICustomRecipeLogic {
    private final GTRecipeDefinition definition;

    private GtoAssemblerFallback(GTRecipeDefinition definition) {
        this.definition = definition;
    }

    static boolean sameId(Object candidate, Object id) {
        return candidate instanceof GTRecipeDefinition found && found.id.equals(id);
    }

    static boolean installed(Object recipe) {
        if (!(recipe instanceof GTRecipeDefinition def)) return false;
        return def.recipeType.getCustomRecipeLogicRunners().stream()
                .anyMatch(runner -> runner instanceof GtoAssemblerFallback ours && ours.definition == def);
    }

    static void remove(Object recipe) {
        if (recipe instanceof GTRecipeDefinition def) {
            def.recipeType.getCustomRecipeLogicRunners().removeIf(
                    runner -> runner instanceof GtoAssemblerFallback ours && ours.definition == def);
        }
    }

    static boolean install(Object recipe) {
        if (!(recipe instanceof GTRecipeDefinition def) || def.recipeType.isNoSearch()
                || def.itemInputs.isEmpty() || !def.fluidInputs.isEmpty()
                || def.recipeType.recipes.get(def.id) != def || installed(def)) return false;
        // GTO's post-registration runner list retains all original handlers and their priority.
        return def.recipeType.getCustomRecipeLogicRunners().add(new GtoAssemblerFallback(def));
    }

    @Override
    public GTRecipeDefinition createCustomRecipe(IRecipeHandlerHolder machine, RecipeHandlerUnit unit) {
        // GT calls these runners only after standard search fails. Simulate the full input
        // match (including the non-consumed circuit), leaving execution and costs to GT.
        if (definition.recipeType.recipes.get(definition.id) != definition
                || unit.getInputItemParallelAmount(definition.itemInputs, 1) < 1) return null;
        return machine.matchRecipeInput(unit, definition.toRuntime()) ? definition : null;
    }
}
