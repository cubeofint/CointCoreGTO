package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "com.coint.ui.client.mui.CasesTabView", remap = false)
public abstract class CointUiCaseShopMixin {
    // Both the configured site and the built-in fallback are stored in local 1 in 3.5.46.
    @ModifyVariable(method = "lambda$card$1(Licyllis/modernui/view/View;)V", at = @At("STORE"),
            index = 1, remap = false, require = 0)
    private static String coint$caseShop(String site) {
        return ClientHubLogin.caseShopUrl(site);
    }
}
