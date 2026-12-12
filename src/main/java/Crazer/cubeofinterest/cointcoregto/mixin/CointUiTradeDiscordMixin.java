package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.TradeAudit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Pseudo
@Mixin(targets = "com.coint.ui.discord.DiscordLog", remap = false)
public abstract class CointUiTradeDiscordMixin {
    @Inject(method = "trade(Ljava/lang/String;Ljava/lang/String;ILjava/util/List;I)V",
            at = @At("HEAD"), cancellable = true)
    private static void coint$omitEmpty(String title, String body, int score, List<String> reasons,
                                        int unpriced, CallbackInfo callback) {
        if (TradeAudit.omitted(reasons)) callback.cancel();
    }

    @ModifyVariable(method = "trade(Ljava/lang/String;Ljava/lang/String;ILjava/util/List;I)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static String coint$highlight(String original, String title, String body, int score,
                                          List<String> reasons, int unpriced) {
        return TradeAudit.title(original, score);
    }

    @ModifyArg(method = "trade(Ljava/lang/String;Ljava/lang/String;ILjava/util/List;I)V", index = 3,
            at = @At(value = "INVOKE", target = "Lcom/coint/ui/discord/DiscordLog;send(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I)V"))
    private static int coint$rgb(int color) {
        // Coint_UI uses signed ARGB for risk levels. Embed colors are 24-bit RGB.
        return color & 0xFFFFFF;
    }
}
