package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.compat.emi.AuroraRecipeView;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GTOLib adds machine recipes inside its manager constructor, after EMI's registry stage. */
@Pseudo
@Mixin(targets = "dev.emi.emi.registry.EmiRecipes", remap = false, priority = 1100)
public abstract class AuroraEmiRecipesMixin {
    @Shadow public static EmiRecipeManager manager;

    @Inject(method = "bake()V", at = @At("RETURN"), require = 0)
    private static void coint$filterAuroraRecipes(CallbackInfo ci) {
        manager = AuroraRecipeView.filter(manager);
    }
}
