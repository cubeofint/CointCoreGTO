package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.privilege.DonorCommandCooldowns;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.command.CommandRegistryEventJS", remap = false)
public abstract class KubeJsDonorCommandsMixin {
    @ModifyArg(method = "register", at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/CommandDispatcher;register(Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;)Lcom/mojang/brigadier/tree/LiteralCommandNode;"), index = 0, require = 1)
    private LiteralArgumentBuilder<CommandSourceStack> coint$repairCooldown(LiteralArgumentBuilder<CommandSourceStack> command) {
        return command.getLiteral().equals("repair") ? DonorCommandCooldowns.wrap(command) : command;
    }
}
