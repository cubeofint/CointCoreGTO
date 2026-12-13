package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.TradeAudit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.coint.economy.risk.TradeRisk", remap = false)
public abstract class CointEconomyTradeRiskMixin {
    // Skip before the evaluator records pair history, including when both offers contain only ignored items.
    @Inject(method = "evaluate", at = @At("HEAD"), cancellable = true)
    private static void coint$skipEmpty(ServerPlayer a, ServerPlayer b, ItemStack[] forA, ItemStack[] forB,
                                        long aCoins, long bCoins, CallbackInfoReturnable<Object> result) {
        if (!TradeAudit.skip(forA, forB, aCoins, bCoins)) return;
        Object report = TradeAudit.omittedReport();
        if (report != null) result.setReturnValue(report);
    }
}
