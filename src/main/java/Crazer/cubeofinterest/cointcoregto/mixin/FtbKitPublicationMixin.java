package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.kit.AzLinkKitBridge;
import dev.ftb.mods.ftbessentials.kit.Kit;
import dev.ftb.mods.ftbessentials.kit.KitManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KitManager.class, remap = false)
public abstract class FtbKitPublicationMixin {
    @Inject(method = "addKit", at = @At("RETURN"), require = 1)
    private void coint$saved(Kit kit, boolean replace, CallbackInfo ci) { AzLinkKitBridge.changed(kit.getKitName(), false); }
    @Inject(method = "deleteKit", at = @At("RETURN"), require = 1)
    private void coint$removed(String name, CallbackInfo ci) { AzLinkKitBridge.changed(name, true); }
}
