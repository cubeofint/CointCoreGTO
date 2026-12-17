package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.AuroraEmi;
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

    @Inject(method = "bake()V", at = @At("HEAD"), require = 0)
    private static void coint$filterAuroraStacks(CallbackInfo ci) {
        stacks.removeIf(stack -> {
            if (stack == null || !(stack.getKey() instanceof Item)) return false;
            var id = stack.getId();
            return id != null && id.getNamespace().equals("cointcoregto") && AuroraEmi.hidden(id.toString());
        });
    }
}
