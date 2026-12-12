package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.TradeAudit;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.coint.ui.data.TradeSessions", remap = false)
public abstract class CointUiTradeSessionsMixin {
    private static final String EVALUATE = "Lcom/coint/ui/risk/TradeRisk;evaluate("
            + "Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;"
            + "[Lnet/minecraft/world/item/ItemStack;[Lnet/minecraft/world/item/ItemStack;JJ)Lcom/coint/ui/risk/TradeRisk$Report;";

    @Shadow
    private static String describeTrade(ItemStack[] offer, long coins) { throw new AssertionError(); }

    @Redirect(method = "complete", at = @At(value = "INVOKE",
            target = "Lcom/coint/ui/data/TradeSessions;describeTrade([Lnet/minecraft/world/item/ItemStack;J)Ljava/lang/String;"))
    private static String coint$describeVisible(ItemStack[] offer, long coins) {
        ItemStack[] filtered = TradeAudit.visible(offer);
        if (coins == 0 && filtered != offer && TradeAudit.empty(filtered)) return "• Только исключённые предметы\n";
        return describeTrade(filtered, coins);
    }

    @ModifyArg(method = "complete", index = 2, at = @At(value = "INVOKE", target = EVALUATE))
    private static ItemStack[] coint$filterForA(ItemStack[] forA) {
        return TradeAudit.visible(forA);
    }

    @ModifyArg(method = "complete", index = 3, at = @At(value = "INVOKE", target = EVALUATE))
    private static ItemStack[] coint$filterForB(ItemStack[] forB) {
        return TradeAudit.visible(forB);
    }
}
