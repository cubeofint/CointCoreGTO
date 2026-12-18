package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.AuroraEmi;
import Crazer.cubeofinterest.cointcoregto.industry.CustomWorks;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** GTOLib replaces bake() and bypasses EMI invalidators. Filter the shared list before it assigns indices. */
@Pseudo
@Mixin(targets = "dev.emi.emi.registry.EmiStackList", remap = false, priority = 1100)
public abstract class AuroraEmiStacksMixin {
    @Shadow public static List<EmiStack> stacks;
    @Shadow public static List<EmiStack> filteredStacks;

    @Inject(method = "bake()V", at = @At("HEAD"), require = 0)
    private static void coint$filterAuroraStacks(CallbackInfo ci) {
        stacks.removeIf(stack -> {
            if (stack == null || !(stack.getKey() instanceof Item)) return false;
            var id = stack.getId();
            return id != null && id.getNamespace().equals("cointcoregto") && AuroraEmi.hidden(id.toString());
        });
    }

    // GTOLib aliases the full item list here. Leave it intact so activating a controller
    // or joining a different server can show the same item again without a game restart.
    @Inject(method = "bakeFiltered()V", at = @At("RETURN"), require = 0)
    private static void coint$filterCustomControllers(CallbackInfo ci) {
        filteredStacks = filteredStacks.stream()
                .filter(stack -> stack == null || !(stack.getKey() instanceof Item item) || !CustomWorks.inactive(item))
                .toList();
    }
}
