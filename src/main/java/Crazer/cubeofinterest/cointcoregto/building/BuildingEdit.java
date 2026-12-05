package Crazer.cubeofinterest.cointcoregto.building;

import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;

final class BuildingEdit {
    // No neighbor/shape callbacks: edits cannot break attachments, trigger gravity or generate neighbor drops.
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final ThreadLocal<ServerLevel> EDIT_LEVEL = new ThreadLocal<>();

    private BuildingEdit() {}

    static void validate(ServerPlayer player, ServerLevel level, BuildingChange change) {
        BuildingAccess.checkPosition(player, level, change.pos());
        checkState(level, change, change.before());
    }

    private static void checkState(ServerLevel level, BuildingChange change, BlockState expected) {
        BuildingAccess.require(DecorativePolicy.allowed(change.before()) && DecorativePolicy.allowed(change.after()),
                "В выделении защищённый блок: " + change.pos().toShortString());
        BuildingAccess.require(level.getBlockState(change.pos()) == expected && level.getBlockEntity(change.pos()) == null,
                "Блок изменился или содержит block entity: " + change.pos().toShortString());
    }

    static void apply(ServerPlayer player, ServerLevel level, BuildingChange change, Runnable authorize) {
        authorize.run();
        checkState(level, change, change.before());
        requireIdle(level);
        BuildingAccess.require(EDIT_LEVEL.get() == null, "Вложенная операция //dset запрещена");
        BlockSnapshot fallback = BlockSnapshot.create(level.dimension(), level, change.pos(), FLAGS);
        BuildingAccess.require(fallback.getTag() == null, "Block entity запрещён");
        List<BlockSnapshot> captured = new ArrayList<>();
        boolean committed = false;
        EDIT_LEVEL.set(level);
        try {
            if (!change.before().isAir()) {
                capture(level, captured, () -> BuildingAccess.require(!MinecraftForge.EVENT_BUS.post(
                        new BlockEvent.BreakEvent(level, change.pos(), change.before(), player)),
                        "Forge-защита запретила разрушение блока"));
                BuildingAccess.require(captured.isEmpty(), "Break-обработчик изменил мир; операция отменена");
            }
            // Event handlers can revoke membership, replace blocks, teleport, disconnect or cancel this job.
            authorize.run();
            checkState(level, change, change.before());
            // Same staging as ForgeHooks.onPlaceItemIntoWorld: withhold onPlace and notifications until acceptance.
            capture(level, captured, () -> BuildingAccess.require(level.setBlock(change.pos(), change.after(), FLAGS),
                    "Мир отклонил изменение блока"));
            BuildingAccess.require(captured.size() == 1 && captured.get(0).getPos().equals(change.pos())
                            && captured.get(0).getReplacedBlock() == change.before() && captured.get(0).getTag() == null,
                    "Обнаружены побочные изменения блока; операция отменена");
            if (!change.after().isAir()) {
                capture(level, captured, () -> BuildingAccess.require(!ForgeEventFactory.onBlockPlace(player, captured.get(0), Direction.UP),
                        "Forge-защита запретила установку блока"));
            }
            BuildingAccess.require(captured.size() == 1, "Place-обработчик изменил мир; операция отменена");
            authorize.run();
            checkState(level, change, change.after());
            capture(level, captured, () -> change.after().onPlace(level, change.pos(), change.before(), false));
            BuildingAccess.require(captured.size() == 1, "onPlace изменил другие блоки; операция отменена");
            authorize.run();
            checkState(level, change, change.after());
            // This must run without capture: Forge suppresses notifications while capture is enabled.
            level.markAndNotifyBlock(change.pos(), level.getChunkSource().getChunkNow(change.pos().getX() >> 4,
                    change.pos().getZ() >> 4), change.before(), change.after(), FLAGS, 512);
            authorize.run();
            checkState(level, change, change.after());
            committed = true;
        } finally {
            try {
                if (!committed) restore(player, level, captured, fallback);
            } finally {
                EDIT_LEVEL.remove();
            }
        }
    }

    private static void requireIdle(ServerLevel level) {
        BuildingAccess.require(!level.captureBlockSnapshots && !level.restoringBlockSnapshots
                && level.capturedBlockSnapshots.isEmpty(), "В мире уже выполняется другая snapshot-операция");
    }

    private static void capture(ServerLevel level, List<BlockSnapshot> captured, Runnable action) {
        requireIdle(level);
        level.captureBlockSnapshots = true;
        try {
            action.run();
        } finally {
            level.captureBlockSnapshots = false;
            captured.addAll(level.capturedBlockSnapshots);
            level.capturedBlockSnapshots.clear();
        }
    }

    static void suppressDrops(EntityJoinLevelEvent event) {
        if (EDIT_LEVEL.get() == event.getLevel()
                && (event.getEntity() instanceof ItemEntity || event.getEntity() instanceof ExperienceOrb)) {
            event.setCanceled(true);
        }
    }

    private static void restore(ServerPlayer player, ServerLevel level, List<BlockSnapshot> captured, BlockSnapshot fallback) {
        boolean previousRestoring = level.restoringBlockSnapshots;
        boolean previousCapture = level.captureBlockSnapshots;
        // Snapshot.restore(false-neighbors) alone still performs shape updates. Capture the rollback too,
        // so its setBlock calls cannot dispatch onPlace/shape callbacks. Forge's restoring flag suppresses drops.
        level.restoringBlockSnapshots = true;
        level.captureBlockSnapshots = true;
        try {
            for (int i = captured.size() - 1; i >= 0; i--) captured.get(i).restore(true, false);
            fallback.restore(true, false);
            if (level.getBlockState(fallback.getPos()) != fallback.getReplacedBlock()
                    || level.getBlockEntity(fallback.getPos()) != null) {
                throw new IllegalStateException("Не удалось восстановить исходный блок " + fallback.getPos());
            }
        } finally {
            level.capturedBlockSnapshots.clear();
            level.captureBlockSnapshots = previousCapture;
            level.restoringBlockSnapshots = previousRestoring;
        }
        // Explicitly sync after capture is OFF, including failures after onPlace/markAndNotifyBlock.
        for (BlockSnapshot snapshot : captured) {
            level.sendBlockUpdated(snapshot.getPos(), snapshot.getReplacedBlock(), level.getBlockState(snapshot.getPos()), Block.UPDATE_CLIENTS);
        }
        level.sendBlockUpdated(fallback.getPos(), fallback.getReplacedBlock(), fallback.getReplacedBlock(), Block.UPDATE_CLIENTS);
        if (!player.hasDisconnected() && player.serverLevel() == level) {
            player.connection.send(new ClientboundBlockUpdatePacket(fallback.getPos(), fallback.getReplacedBlock()));
        }
    }
}
