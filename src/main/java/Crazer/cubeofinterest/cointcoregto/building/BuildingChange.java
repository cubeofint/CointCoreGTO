package Crazer.cubeofinterest.cointcoregto.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Undo retains immutable coordinates/states only, never BlockSnapshot, BlockEntity, player or level. */
record BuildingChange(BlockPos pos, BlockState before, BlockState after) {
    BuildingChange {
        pos = pos.immutable();
    }

    BuildingChange reverse() { return new BuildingChange(pos, after, before); }
}
