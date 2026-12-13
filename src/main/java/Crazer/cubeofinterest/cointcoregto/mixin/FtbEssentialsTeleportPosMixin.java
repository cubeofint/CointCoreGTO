package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.ClusterTestModule;
import Crazer.cubeofinterest.cointcoregto.ClaimFlags;
import Crazer.cubeofinterest.cointcoregto.TeleportGuard;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.UUID;
import dev.ftb.mods.ftbessentials.util.TeleportPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
        value = TeleportPos.class,
        remap = false
)
public abstract class FtbEssentialsTeleportPosMixin {
    // Transient only. Never write the target identity to FTB's saved positions.
    @Unique private UUID cointcoregto$destination;

    @Inject(method = "<init>(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"), require = 1)
    private void cointcoregto$rememberDestination(Entity entity, CallbackInfo callback) {
        if (entity instanceof ServerPlayer player) cointcoregto$destination = player.getUUID();
    }

    @Inject(
            method = "teleport(Lnet/minecraft/server/level/ServerPlayer;)Ldev/ftb/mods/ftbessentials/util/TeleportPos$TeleportResult;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void cointcoregto$routeClusterTeleport(
            ServerPlayer player,
            CallbackInfoReturnable<TeleportPos.TeleportResult> cir
    ) {
        TeleportPos teleportPos =
                (TeleportPos) (Object) this;

        if (cointcoregto$destination != null && TeleportGuard.hidden(player, cointcoregto$destination, null)) {
            cir.setReturnValue(TeleportPos.TeleportResult.failed(TeleportGuard.unavailable()));
            return;
        }
        if (ClaimFlags.entryDenied(player, player.server.getLevel(teleportPos.getDimension()), teleportPos.getPos())) {
            cir.setReturnValue(TeleportPos.TeleportResult.failed(ClaimFlags.NO_ENTRY));
            return;
        }

        TeleportPos.TeleportResult blacklistResult =
                teleportPos.checkDimensionBlacklist(
                        player
                );

        if (!blacklistResult.isSuccess()) {
            cir.setReturnValue(
                    blacklistResult
            );

            return;
        }

        if (!ClusterTestModule.routeFtbEssentialsTeleport(
                player,
                teleportPos.getDimension(),
                teleportPos.getPos(),
                teleportPos.yRot,
                teleportPos.xRot
        )) {
            return;
        }

        cir.setReturnValue(
                TeleportPos.TeleportResult.SUCCESS
        );
    }
}
