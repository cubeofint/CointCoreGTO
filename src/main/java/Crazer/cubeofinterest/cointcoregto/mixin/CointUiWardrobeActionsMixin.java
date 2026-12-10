package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubWardrobe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.coint.cosmetics.network.CosmeticNetwork", remap = false)
public abstract class CointUiWardrobeActionsMixin {
    @Inject(method = "sendSelectCosmeticFromClient(Lcom/coint/cosmetics/network/C2SSelectCosmeticPacket;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$wearOnHub(@Coerce Object packet, CallbackInfo callback) {
        if (ClientHubWardrobe.wear(packet)) callback.cancel();
    }

    @Inject(method = "requestUnequip(Lcom/coint/cosmetics/api/CosmeticCategory;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$unequipOnHub(@Coerce Object category, CallbackInfo callback) {
        if (ClientHubWardrobe.unequip(category)) callback.cancel();
    }

    @Inject(method = "requestUnequip()V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$unequipAllOnHub(CallbackInfo callback) {
        if (ClientHubWardrobe.unequip(null)) callback.cancel();
    }

    @Inject(method = "sendTrail(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$changeTrailOnHub(String id, boolean enabled, CallbackInfo callback) {
        if (ClientHubWardrobe.trail(id, enabled)) callback.cancel();
    }

    @Inject(method = "requestUsable()V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$refreshHubWardrobe(CallbackInfo callback) {
        if (ClientHubWardrobe.refresh()) callback.cancel();
    }
}
