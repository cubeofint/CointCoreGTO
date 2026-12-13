package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.StaffStats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

@Mixin(value = TeleportCommand.class, remap = false)
public abstract class StaffTeleportMixin {
    @Inject(method = {"teleportToEntity", "m_139032_"}, at = @At("RETURN"), require = 1, remap = false)
    private static void cointcoregto$staffTp(CommandSourceStack source, Collection<? extends Entity> targets,
                                            Entity destination, CallbackInfoReturnable<Integer> result) {
        if (source.getEntity() instanceof ServerPlayer staff && destination instanceof ServerPlayer player
                && targets.contains(staff)) StaffStats.teleport(staff, player);
    }
}
