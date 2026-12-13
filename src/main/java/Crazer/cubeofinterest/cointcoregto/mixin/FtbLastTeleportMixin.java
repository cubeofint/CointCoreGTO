package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.TeleportGuard;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbessentials.command.TeleportCommands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TeleportCommands.class, remap = false)
public abstract class FtbLastTeleportMixin {
    @Inject(method = "tpLast", at = @At("HEAD"), cancellable = true, require = 1)
    private static void cointcoregto$protectLast(ServerPlayer player, GameProfile target,
                                                 CallbackInfoReturnable<Integer> result) {
        if (TeleportGuard.hidden(player, target.getId(), target.getName())) {
            player.sendSystemMessage(TeleportGuard.unavailable());
            result.setReturnValue(0);
        }
    }
}
