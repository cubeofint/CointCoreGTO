package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.coint.ui.data.BpData", remap = false)
public abstract class CointUiPurchasedBattlepassMixin {
    @Inject(method = "isPremium", at = @At("RETURN"), cancellable = true)
    private static void coint$allowPurchase(Player player, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() && player instanceof ServerPlayer serverPlayer && HubService.hasPurchasedBattlepass(serverPlayer)) {
            result.setReturnValue(true);
        }
    }
}
