package Crazer.cubeofinterest.cointcoregto.compat.ae2;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import org.jetbrains.annotations.Nullable;

public final class CraftingRequesterGridGuard {
    private CraftingRequesterGridGuard() {}

    /** A requester being unloaded has no actionable node and therefore no matching grid. */
    @Nullable
    public static IGrid gridOrNull(@Nullable IGridNode node) {
        return node == null ? null : node.getGrid();
    }
}
