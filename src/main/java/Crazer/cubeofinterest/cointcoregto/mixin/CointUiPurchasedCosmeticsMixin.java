package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubService;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.coint.cosmetics.api.CosmeticAccess", remap = false)
public abstract class CointUiPurchasedCosmeticsMixin {
    @Inject(method = "hasUnlockPermission", at = @At("RETURN"), cancellable = true)
    private static void coint$allowPurchase(ServerPlayer player, @Coerce Object item, String id,
                                            CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() && HubService.hasPurchasedCosmetic(player, id)) result.setReturnValue(true);
    }
}
