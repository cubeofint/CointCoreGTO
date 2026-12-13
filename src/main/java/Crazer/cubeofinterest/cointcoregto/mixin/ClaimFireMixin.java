package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.ClaimFlags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FireBlock.class, remap = false)
public abstract class ClaimFireMixin {
    // Forge's direct burn and vanilla's ignition of air both check the destination chunk.
    @Inject(method = "tryCatchFire", at = @At("HEAD"), cancellable = true, require = 1)
    private void cointcoregto$protectBlock(Level world, BlockPos pos, int chance, RandomSource random, int age,
                                          Direction face, CallbackInfo callback) {
        if (world instanceof ServerLevel level && ClaimFlags.preventFire(level, pos)) callback.cancel();
    }

    @Inject(method = {"getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
            "m_221156_"}, at = @At("HEAD"), cancellable = true, require = 1)
    private void cointcoregto$protectAir(LevelReader world, BlockPos pos, CallbackInfoReturnable<Integer> result) {
        if (world instanceof ServerLevel level && ClaimFlags.preventFire(level, pos)) result.setReturnValue(0);
    }
}
