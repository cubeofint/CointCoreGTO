package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only exempt event builders from the vanilla spawn radius. Forge and claim checks still run. */
@Mixin(value = DedicatedServer.class, remap = false)
public abstract class EventSpawnProtectionMixin {
    @Inject(method = {"isUnderSpawnProtection", "m_7762_"}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void cointcoregto$eventSpawn(ServerLevel level, BlockPos pos, Player player, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && player instanceof ServerPlayer builder && HubService.hasEvents(builder)) {
            result.setReturnValue(false);
        }
    }
}
