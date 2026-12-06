package Crazer.cubeofinterest.cointcoregto.building;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "cointcoregto", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BuildingService {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:Dset");
    private static final int MAX_JOBS = 8;
    private static final int MAX_SELECTIONS = 256;
    private static final int MAX_UNDOS = 16;
    private static final int MAX_UNDO_BLOCKS = 262144;
    private static final long UNDO_TICKS = 12000;
    private static final Map<UUID, Selection> SELECTIONS = new LinkedHashMap<>();
    private static final Map<UUID, Job> JOBS = new LinkedHashMap<>();
    private static final Map<UUID, Undo> UNDO = new LinkedHashMap<>();
    private static final ArrayDeque<UUID> QUEUE = new ArrayDeque<>();
    private static long tick;

    private BuildingService() {}

    static void select(ServerPlayer player, boolean first) {
        BuildingAccess.checkPlayer(player, player.serverLevel());
        BuildingAccess.require(!JOBS.containsKey(player.getUUID()), "Сначала завершите операцию или используйте //dset cancel");
        Selection old = SELECTIONS.remove(player.getUUID());
        if (old == null || !old.dimension.equals(player.level().dimension())) {
            old = new Selection(player.level().dimension(), null, null);
        }
        BlockPos point = player.blockPosition().immutable();
        SELECTIONS.put(player.getUUID(), new Selection(old.dimension, first ? point : old.first, first ? old.second : point));
        while (SELECTIONS.size() > MAX_SELECTIONS) SELECTIONS.remove(SELECTIONS.keySet().iterator().next());
        say(player, "Точка pos" + (first ? "1" : "2") + ": " + point.toShortString());
    }

    static void start(ServerPlayer player, BlockState target) {
        available(player);
        BuildingAccess.require(DecorativePolicy.allowed(target), "Этот блок не разрешён для //dset");
        Selection selection = SELECTIONS.get(player.getUUID());
        BuildingAccess.require(selection != null && selection.first != null && selection.second != null
                && selection.dimension.equals(player.level().dimension()), "Задайте //dset pos1 и //dset pos2 в этом измерении");
        BuildingRegion region = region(selection.first, selection.second, BuildingConfig.maxSelectedBlocks());
        BuildingAccess.require(region.minY() >= player.level().getMinBuildHeight() && region.maxY() < player.level().getMaxBuildHeight(),
                "Выделение выходит за высоту мира");
        enqueue(new Job(player.getUUID(), selection.dimension, region, target, new ArrayList<>()));
        say(player, "Проверяю всё выделение: " + region.volume() + " блоков. До завершения проверки записей не будет.");
    }

    static void undo(ServerPlayer player) {
        available(player);
        Undo previous = UNDO.get(player.getUUID());
        BuildingAccess.require(previous != null && previous.expires > tick && !previous.changes.isEmpty(), "Нечего отменять");
        BuildingAccess.require(previous.dimension.equals(player.level().dimension()), "Вернитесь в измерение последнего изменения");
        BuildingAccess.require(previous.changes.size() <= BuildingConfig.maxSelectedBlocks(), "Undo превышает текущий лимит выделения");
        List<BuildingChange> reverse = new ArrayList<>(previous.changes.size());
        for (int i = previous.changes.size() - 1; i >= 0; i--) reverse.add(previous.changes.get(i).reverse());
        enqueue(new Job(player.getUUID(), previous.dimension, null, null, reverse));
        say(player, "Проверяю все блоки и права перед отменой: " + reverse.size());
    }

    static void cancel(ServerPlayer player) {
        Job job = JOBS.remove(player.getUUID());
        QUEUE.remove(player.getUUID());
        if (job != null) finish(player.getServer(), job, "Отменено");
        else say(player, "Нет активной операции //dset");
    }

    static BuildingNetwork.View view(ServerPlayer player) {
        UUID id = player.getUUID();
        ResourceKey<Level> dimension = player.level().dimension();
        Selection selection = SELECTIONS.get(id);
        if (selection != null && !selection.dimension.equals(dimension)) selection = null;
        BlockPos first = selection == null ? null : selection.first;
        BlockPos second = selection == null ? null : selection.second;
        int limit = BuildingConfig.maxSelectedBlocks();
        int volume = 0;
        if (first != null && second != null) {
            try {
                volume = region(first, second, limit).volume();
            } catch (IllegalArgumentException tooLarge) {
                volume = limit + 1;
            }
        }
        Undo previous = UNDO.get(id);
        boolean canUndo = previous != null && previous.dimension.equals(dimension) && previous.expires > tick
                && !previous.changes.isEmpty() && previous.changes.size() <= limit;
        return new BuildingNetwork.View(first, second, volume, limit, JOBS.containsKey(id), canUndo);
    }

    private static BuildingRegion region(BlockPos first, BlockPos second, int limit) {
        return BuildingRegion.between(first.getX(), first.getY(), first.getZ(),
                second.getX(), second.getY(), second.getZ(), limit);
    }

    private static void available(ServerPlayer player) {
        BuildingAccess.checkPlayer(player, player.serverLevel());
        BuildingAccess.require(!JOBS.containsKey(player.getUUID()), "Дождитесь //dset или используйте //dset cancel");
        BuildingAccess.require(JOBS.size() < MAX_JOBS, "Слишком много строительных операций; попробуйте позже");
    }

    private static void enqueue(Job job) {
        JOBS.put(job.player, job);
        QUEUE.addLast(job.player);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick++;
        UNDO.values().removeIf(undo -> undo.expires <= tick);
        int budget = BuildingConfig.blocksPerTick();
        while (budget-- > 0 && !QUEUE.isEmpty()) {
            UUID id = QUEUE.removeFirst();
            Job job = JOBS.get(id);
            if (job == null) continue;
            String status = null;
            try {
                if (step(event.getServer(), job)) status = "Готово";
            } catch (BuildingAccess.Denied denied) {
                status = "Остановлено: " + denied.getMessage();
            } catch (RuntimeException | LinkageError error) {
                LOGGER.warn("Stopped decorative edit for {} in {}", id, job.dimension.location(), error);
                status = "Остановлено из-за ошибки; проверьте журнал сервера";
            }
            if (JOBS.get(id) != job) continue; // Logout/dimension change/cancel during a Forge event.
            if (status != null) {
                JOBS.remove(id);
                finish(event.getServer(), job, status);
            } else {
                QUEUE.addLast(id);
            }
        }
    }

    private static boolean step(MinecraftServer server, Job job) {
        ServerPlayer player = server.getPlayerList().getPlayer(job.player);
        ServerLevel level = server.getLevel(job.dimension);
        BuildingAccess.checkPlayer(player, level);
        int selected = job.region == null ? job.pending.size() : job.region.volume();
        BuildingAccess.require(selected <= BuildingConfig.maxSelectedBlocks(), "Изменился лимит выделения");
        if (!job.applying) {
            if (job.region != null) {
                BlockPos pos = new BlockPos(job.region.x(job.cursor), job.region.y(job.cursor), job.region.z(job.cursor));
                BuildingAccess.checkPosition(player, level, pos);
                BlockState before = level.getBlockState(pos);
                BuildingChange change = new BuildingChange(pos, before, job.target);
                BuildingEdit.validate(player, level, change);
                if (before != job.target) job.pending.add(change);
            } else {
                BuildingEdit.validate(player, level, job.pending.get(job.cursor));
            }
            if (++job.cursor == selected) {
                job.cursor = 0;
                job.applying = true;
            }
            return false;
        }
        if (job.cursor == job.pending.size()) return true;
        BuildingChange change = job.pending.get(job.cursor);
        BuildingEdit.validate(player, level, change);
        BuildingEdit.apply(player, level, change, () -> {
            BuildingAccess.require(JOBS.get(job.player) == job, "Операция остановлена");
            BuildingAccess.checkPosition(player, level, change.pos());
        });
        if (job.applied.isEmpty()) UNDO.remove(job.player);
        job.applied.add(change);
        job.cursor++;
        return job.cursor == job.pending.size();
    }

    private static void finish(MinecraftServer server, Job job, String status) {
        ServerPlayer player = server.getPlayerList().getPlayer(job.player);
        if (player == null || player.hasDisconnected() || !player.level().dimension().equals(job.dimension)) {
            forget(job.player);
            return;
        }
        boolean permitted = BuildingAccess.hasPermission(player);
        if (!permitted) {
            SELECTIONS.remove(job.player);
            UNDO.remove(job.player);
        } else if (!job.applied.isEmpty()) {
            UNDO.remove(job.player);
            UNDO.put(job.player, new Undo(job.dimension, List.copyOf(job.applied), tick + UNDO_TICKS));
            int retained = UNDO.values().stream().mapToInt(entry -> entry.changes.size()).sum();
            while (UNDO.size() > MAX_UNDOS || retained > MAX_UNDO_BLOCKS) {
                retained -= UNDO.remove(UNDO.keySet().iterator().next()).changes.size();
            }
        }
        say(player, status + ". Изменено: " + job.applied.size()
                + (permitted && UNDO.containsKey(job.player) ? ". Отмена: //dset undo (10 минут)" : ""));
    }

    private static void forget(UUID id) {
        JOBS.remove(id);
        QUEUE.remove(id);
        SELECTIONS.remove(id);
        UNDO.remove(id);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) { forget(event.getEntity().getUUID()); }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) { forget(event.getEntity().getUUID()); }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) { forget(event.getEntity().getUUID()); }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onEntityJoin(EntityJoinLevelEvent event) { BuildingEdit.suppressDrops(event); }

    @SubscribeEvent
    public static void onServerStarting(ServerAboutToStartEvent event) { reset(); }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) { reset(); }

    public static void reset() {
        JOBS.clear();
        QUEUE.clear();
        SELECTIONS.clear();
        UNDO.clear();
        tick = 0;
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Dset] " + text));
        BuildingNetwork.update(player, text);
    }

    private record Selection(ResourceKey<Level> dimension, BlockPos first, BlockPos second) {}
    private record Undo(ResourceKey<Level> dimension, List<BuildingChange> changes, long expires) {}

    private static final class Job {
        final UUID player;
        final ResourceKey<Level> dimension;
        final BuildingRegion region;
        final BlockState target;
        final List<BuildingChange> pending;
        final List<BuildingChange> applied = new ArrayList<>();
        int cursor;
        boolean applying;

        Job(UUID player, ResourceKey<Level> dimension, BuildingRegion region, BlockState target, List<BuildingChange> pending) {
            this.player = player;
            this.dimension = dimension;
            this.region = region;
            this.target = target;
            this.pending = pending;
        }
    }
}
