package Crazer.cubeofinterest.cointcoregto.cards;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/** Only face-up cards and hand sizes are visible to nearby players. */
public final class TileCardTable extends BlockEntity {
    public int top = -1;
    public int[] counts = new int[0];

    TileCardTable(BlockPos pos, BlockState state) {
        super(CardTableRegistry.TABLE_ENTITY.get(), pos, state);
    }

    void show(int top, int[] counts) {
        if (this.top == top && Arrays.equals(this.counts, counts)) return;
        this.top = top;
        this.counts = counts;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Top", top);
        tag.putIntArray("Counts", counts);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        top = tag.getInt("Top");
        counts = tag.getIntArray("Counts");
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) handleUpdateTag(packet.getTag());
    }
}
