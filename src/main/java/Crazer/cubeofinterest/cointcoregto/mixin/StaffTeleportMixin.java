package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.StaffStats;
import Crazer.cubeofinterest.cointcoregto.ClaimFlags;
import Crazer.cubeofinterest.cointcoregto.TeleportGuard;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.Set;

@Mixin(value = TeleportCommand.class, remap = false)
public abstract class StaffTeleportMixin {
    @Inject(method = {"teleportToEntity", "m_139032_"}, at = @At("HEAD"), require = 1, remap = false)
    private static void cointcoregto$protectDestination(CommandSourceStack source, Collection<? extends Entity> targets,
            Entity destination, CallbackInfoReturnable<Integer> result) throws CommandSyntaxException {
        if (!(destination instanceof ServerPlayer player)) return;
        if (TeleportGuard.blocked(source.getPlayer(), player)) throw EntityArgument.NO_PLAYERS_FOUND.create();
    }

    @Inject(method = {"performTeleport", "m_139014_"}, at = @At("HEAD"), require = 1, remap = false)
    private static void cointcoregto$protectMovedPlayer(CommandSourceStack source, Entity moved, ServerLevel level,
            double x, double y, double z, Set<RelativeMovement> relatives, float yaw, float pitch,
            @Coerce Object lookAt, CallbackInfo callback) throws CommandSyntaxException {
        if (!(moved instanceof ServerPlayer player)) return;
        if (TeleportGuard.blocked(source.getPlayer(), player)) throw EntityArgument.NO_PLAYERS_FOUND.create();
        if (ClaimFlags.entryDenied(player, level, BlockPos.containing(x, y, z))) {
            throw ClaimFlags.ENTRY_ERROR.create();
        }
    }

    @Inject(method = {"teleportToEntity", "m_139032_"}, at = @At("RETURN"), require = 1, remap = false)
    private static void cointcoregto$staffTp(CommandSourceStack source, Collection<? extends Entity> targets,
                                            Entity destination, CallbackInfoReturnable<Integer> result) {
        if (source.getEntity() instanceof ServerPlayer staff && destination instanceof ServerPlayer player
                && targets.contains(staff)) StaffStats.teleport(staff, player);
    }
}
