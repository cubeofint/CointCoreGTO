package Crazer.cubeofinterest.cointcoregto;

import com.gregtechceu.gtceu.api.machine.feature.IElectricMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.handler.IRecipeHandlerHolder;
import com.gregtechceu.gtceu.api.recipe.handler.RecipeHandlerUnit;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.*;

/** Installed only on dedicated game nodes. GT creates a fresh runtime job before calling the modifier. */
final class ReactorMachineBonuses {
    private ReactorMachineBonuses() {}

    static int install() {
        int count = 0;
        for (var definition : GTRegistries.MACHINES) {
            var original = definition.getRecipeModifier();
            if (original == null || original instanceof GridModifier) continue;
            definition.setRecipeModifier(new GridModifier(original));
            count++;
        }
        return count;
    }

    private record GridModifier(RecipeModifier original) implements RecipeModifier {
        @Override
        public GTRecipe applyModifier(IRecipeHandlerHolder machine, RecipeHandlerUnit unit, GTRecipe input) {
            GTRecipe job = original.applyModifier(machine, unit, input);
            Bonus bonus = HubReactor.gridBonus();
            if (bonus == null || bonus == Bonus.MINING || job == null || job.eut <= 0 || job.duration <= 0
                    || !(machine instanceof IElectricMachine)) return job;
            // Keep the native overclock, tier, parallelism and output colour. A recipe with additional
            // per-tick inputs or outputs must still run every one of its work ticks.
            if (bonus == Bonus.ECONOMY) job.setEUt(reducedCost(job.eut,HubReactor.gridPercent(bonus)));
            else if (bonus == Bonus.SPEED && job.definition.tickRecipeExtensions.length == 0)
                job.duration = acceleratedDuration(job.duration,HubReactor.gridPercent(bonus));
            return job;
        }
    }
}
