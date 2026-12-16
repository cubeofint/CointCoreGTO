package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubService;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Leave vanilla player counts (including site monitoring) and the visible MOTD intact.
 * The title menu reads the optional description.insertion field in the status JSON. */
@Mixin(ServerStatus.class)
public abstract class HubMenuStatusMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static Component coint$menuStatus(Component description) {
        if (description == null || description.getStyle().getInsertion() != null) return description;
        String marker = HubService.menuStatus(ServerLifecycleHooks.getCurrentServer());
        return marker == null ? description : description.copy().withStyle(style -> style.withInsertion(marker));
    }
}
