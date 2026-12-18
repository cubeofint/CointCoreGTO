package Crazer.cubeofinterest.cointcoregto.gameplay;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayDeque;

import static net.minecraft.commands.Commands.literal;

final class ItemCleanup {
    private static final String EXTRA = "StxckExtraItemCount";
    private final GameplayConfig.Cleanup config;
    private int fullTimer, fastTimer;
    private Job job;

    private static final class Job {
        final ArrayDeque<ItemEntity> queue = new ArrayDeque<>();
        final boolean fast;
        final CommandSourceStack source;
        int removed, saved, failed;
        long stacks;
        Job(boolean fast, CommandSourceStack source) {
            this.fast = fast;
            this.source = source;
        }
    }

    ItemCleanup(GameplayConfig.Cleanup config) { this.config = config; }

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("itemcleanup").requires(s -> s.hasPermission(2))
                .then(literal("fast").executes(c -> start(c.getSource().getServer(), true, c.getSource())))
                .then(literal("run").executes(c -> start(c.getSource().getServer(), false, c.getSource())))
                .then(literal("count").executes(c -> count(c.getSource())))
                .then(literal("status").executes(c -> reply(c.getSource(), job == null
                        ? "Очистка сейчас не выполняется." : (job.fast ? "Быстрая" : "Полная")
                        + ", очередь: " + job.queue.size() + ", удалено: " + job.removed + ", сохранено: " + job.saved))));
    }

    void tick(MinecraftServer server) {
        fullTimer++;
        fastTimer++;
        if (fullTimer == config.intervalTicks() - config.warningTicks()) {
            broadcast(server, "Предметы вдали от игроков будут удалены через §c"
                    + (int) Math.ceil(config.warningTicks() / 20.0) + " секунд§f.");
        }
        if (job != null) process(server);
        if (job != null) return;
        if (fullTimer >= config.intervalTicks()) start(server, false, null);
        else if (fastTimer >= config.fastCheckTicks()) start(server, true, null);
    }

    private boolean fastItem(ItemEntity item) {
        if (item.getItem().isEmpty()) return true;
        var id = ForgeRegistries.ITEMS.getKey(item.getItem().getItem());
        return id != null && config.fastItems().contains(id.toString());
    }

    private boolean eligible(ItemEntity item, Job task) {
        return item.isAlive() && item.getType() == EntityType.ITEM
                && (!task.fast || (task.source != null || item.getAge() >= config.fastAgeTicks()) && fastItem(item));
    }

    private int start(MinecraftServer server, boolean fast, CommandSourceStack source) {
        if (job != null) return reply(source, "Очистка уже выполняется.");
        Job next = new Job(fast, source);
        for (var level : server.getAllLevels()) {
            next.queue.addAll(level.getEntities(EntityType.ITEM, item -> eligible(item, next)));
        }
        job = next;
        if (fast) fastTimer = 0;
        else fullTimer = 0;
        if (source != null) reply(source, "Очистка запущена. В очереди: " + next.queue.size());
        return 1;
    }

    private boolean nearPlayer(ItemEntity item) {
        double radius = config.safeRadius();
        for (var player : item.level().players()) {
            if (player.isAlive() && item.distanceToSqr(player) <= radius * radius) return true;
        }
        return false;
    }

    private void process(MinecraftServer server) {
        var current = job;
        for (int i = 0; i < config.batchSize() && !current.queue.isEmpty(); i++) {
            var item = current.queue.remove();
            try {
                if (!eligible(item, current)) continue;
                if (!current.fast && nearPlayer(item)) {
                    current.saved++;
                    continue;
                }
                var tag = item.saveWithoutId(new CompoundTag());
                long amount = stacks(item, tag);
                if (tag.getInt(EXTRA) > 0) {
                    tag.putInt(EXTRA, 0);
                    item.load(tag);
                }
                item.discard();
                current.removed++;
                current.stacks += amount;
            } catch (RuntimeException error) {
                if (++current.failed == 1) GameplayEvents.LOG.warn("Item cleanup failed for {}", item.getUUID(), error);
            }
        }
        if (!current.queue.isEmpty()) return;
        job = null;
        String stats = "Удалено предметов: §e" + current.removed + "§f. Стаков: §e" + current.stacks
                + "§f. Рядом с игроками сохранено: §b" + current.saved
                + (current.failed == 0 ? "" : "§c. Ошибок: " + current.failed);
        if (current.source != null) reply(current.source, stats);
        else if (!current.fast) broadcast(server, stats);
    }

    private int count(CommandSourceStack source) {
        long count = 0, stacks = 0, fastCount = 0, fastStacks = 0;
        for (var level : source.getServer().getAllLevels()) {
            for (var item : level.getEntities(EntityType.ITEM, ItemEntity::isAlive)) {
                long n = stacks(item, item.saveWithoutId(new CompoundTag()));
                count++;
                stacks += n;
                if (!item.getItem().isEmpty() && fastItem(item)) {
                    fastCount++;
                    fastStacks += n;
                }
            }
        }
        return reply(source, "Лежит предметов: " + count + ", стаков: " + stacks
                + ". Для быстрой очистки: " + fastCount + ", стаков: " + fastStacks);
    }

    private static long stacks(ItemEntity entity, CompoundTag tag) {
        var stack = entity.getItem();
        long count = Math.max(1, stack.getCount()) + (long) Math.max(0, tag.getInt(EXTRA));
        return 1 + (count - 1) / Math.max(1, stack.getMaxStackSize());
    }

    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("§a[Очистка] §f" + text), false);
        return 1;
    }

    private static void broadcast(MinecraftServer server, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal("§e[Очистка] §f" + text), false);
    }
}
