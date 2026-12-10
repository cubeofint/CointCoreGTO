package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogin;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.coint.ui.client.menu.CointServerStatus", remap = false)
public abstract class CointUiHubEntryMixin {
    @Inject(method = "connect(ZLnet/minecraft/client/gui/screens/Screen;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void coint$connectToLobby(boolean mirror, Screen parent, CallbackInfo callback) {
        if (ClientHubLogin.openLobby(mirror, parent)) callback.cancel();
    }

    @Inject(method = "hasMirror()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void coint$showConfiguredMirror(CallbackInfoReturnable<Boolean> callback) {
        if (!ClientHubLogin.lobbyAddress(true).isEmpty()) callback.setReturnValue(true);
    }
}
