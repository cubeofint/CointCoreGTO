package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubWardrobe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.coint.ui.client.CosmeticsBridge", remap = false)
public abstract class CointUiWardrobeEntryMixin {
    @Inject(method = "request()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$openHubWardrobe(CallbackInfoReturnable<Boolean> callback) {
        if (ClientHubWardrobe.open()) callback.setReturnValue(true);
    }
}
