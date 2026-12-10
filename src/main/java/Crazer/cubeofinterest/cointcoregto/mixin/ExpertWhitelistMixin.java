package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubService;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DedicatedPlayerList.class, remap = false)
public abstract class ExpertWhitelistMixin {
    @Inject(method = {"isWhiteListed", "m_5764_"}, at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void cointcoregto$allowExpertGrant(GameProfile profile, CallbackInfoReturnable<Boolean> callback) {
        PlayerList players = (PlayerList) (Object) this;
        if (profile.getId() != null && HubService.hasExpertWhitelist(players.getServer(), profile.getId())) {
            callback.setReturnValue(true);
        }
    }
}
