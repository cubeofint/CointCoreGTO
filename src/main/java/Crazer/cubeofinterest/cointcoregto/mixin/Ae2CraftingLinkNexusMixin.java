package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.compat.ae2.CraftingRequesterGridGuard;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "appeng.crafting.CraftingLinkNexus", remap = false)
public abstract class Ae2CraftingLinkNexusMixin {
    @Redirect(
            method = "isDead",
            at = @At(value = "INVOKE", target = "Lappeng/api/networking/IGridNode;getGrid()Lappeng/api/networking/IGrid;"),
            remap = false,
            require = 0
    )
    private IGrid cointcoregto$gridOfLoadedRequester(IGridNode node) {
        // Keep AE2's normal dead-link detection/cancellation; guard only this dereference.
        return CraftingRequesterGridGuard.gridOrNull(node);
    }
}
