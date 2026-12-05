package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.privilege.DonorCommandCooldowns;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(targets = "dev.ftb.mods.ftbessentials.command.CheatCommands", remap = false)
public abstract class FtbDonorCommandsMixin {
    @ModifyArg(method = "register", at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/CommandDispatcher;register(Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;)Lcom/mojang/brigadier/tree/LiteralCommandNode;"), index = 0, require = 1)
    private static LiteralArgumentBuilder<CommandSourceStack> coint$donorCooldowns(LiteralArgumentBuilder<CommandSourceStack> command) {
        return DonorCommandCooldowns.wrap(command);
    }
}
