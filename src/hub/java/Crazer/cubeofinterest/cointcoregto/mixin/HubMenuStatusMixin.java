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
        var server = ServerLifecycleHooks.getCurrentServer();
        String marker = HubService.menuStatus(server);
        if (marker == null) return description;
        var result = description.copy().withStyle(style -> style.withInsertion(marker));
        // Keep the exact v1 totals marker for older clients. Extra text is invisible in vanilla.
        String reactor = HubService.menuReactorStatus(server);
        if (reactor != null) result.append(Component.empty().withStyle(style -> style.withInsertion(reactor)));
        return result;
    }
}
