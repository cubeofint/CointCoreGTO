package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.TeleportGuard;
import dev.ftb.mods.ftbessentials.command.TPACommands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TPACommands.class, remap = false)
public abstract class FtbTpaMixin {
    @Inject(method = "tpa", at = @At("HEAD"), cancellable = true, require = 1)
    private static void cointcoregto$protectRequest(ServerPlayer sender, ServerPlayer target, boolean here,
                                                    CallbackInfoReturnable<Integer> result) {
        if (TeleportGuard.blocked(sender, target) || TeleportGuard.blocked(target, sender)) {
            sender.sendSystemMessage(TeleportGuard.unavailable());
            result.setReturnValue(0);
        }
    }

    @Inject(method = "tpaccept", at = @At("HEAD"), cancellable = true, require = 1)
    private static void cointcoregto$protectAccept(ServerPlayer recipient, String id,
                                                   CallbackInfoReturnable<Integer> result) {
        var request = TPACommands.REQUESTS.get(id);
        if (request == null) return;
        boolean addressed = recipient.getUUID().equals(request.target().getUuid());
        ServerPlayer sender = recipient.server.getPlayerList().getPlayer(request.source().getUuid());
        if (!addressed || TeleportGuard.blocked(recipient, sender) || TeleportGuard.blocked(sender, recipient)) {
            if (addressed) TPACommands.REQUESTS.remove(id);
            recipient.sendSystemMessage(TeleportGuard.unavailable());
            result.setReturnValue(0);
        }
    }
}
