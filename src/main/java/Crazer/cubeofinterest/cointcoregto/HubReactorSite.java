package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/** The anchor is the centre of the bottom layer. Only air can be filled. */
final class HubReactorSite extends SavedData {
    static final int RADIUS = 6, HEIGHT = 15;
    private static final String FILE = "coint_hub_reactor";
    private static final int BATCH = 12;
    private record Part(int x, int y, int z, Block material) {}
    private record Layout(List<Part> base, List<Part> west, List<Part> east, List<Part> core) {}
    private static final Layout LAYOUT = layout();

    private UUID binding;
    private List<Part> queue = List.of();
    private int next;
    private long nextCheck;
    private String status = "Ожидание запуска";

    static HubReactorSite get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubReactorSite::load, HubReactorSite::new, FILE);
    }

    private static HubReactorSite load(CompoundTag nbt) {
        HubReactorSite data = new HubReactorSite();
        if (nbt.hasUUID("project")) data.binding = nbt.getUUID("project");
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (binding != null) tag.putUUID("project", binding);
        return tag;
    }

    UUID bind(ServerLevel level) throws IOException {
        if (binding == null) binding = UUID.randomUUID();
        setDirty();
        var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE + ".dat").toFile();
        save(file);
        var data = NbtIo.readCompressed(file).getCompound("data");
        if (!data.hasUUID("project") || !matches(data.getUUID("project"))) throw new IOException("Missing world binding");
        return binding;
    }

    boolean matches(UUID id) { return id.equals(binding); }
    String status() { return status; }

    private static String bounds(ServerLevel level, BlockPos center) {
        if (level.isOutsideBuildHeight(center) || level.isOutsideBuildHeight(center.above(HEIGHT - 1)))
            return "Площадка выходит за пределы высоты мира.";
        for (int x : new int[]{-RADIUS, RADIUS}) for (int z : new int[]{-RADIUS, RADIUS}) {
            BlockPos corner = center.offset(x, 0, z);
            if (!level.getWorldBorder().isWithinBounds(corner)) return "Площадка за границей мира.";
            if (!level.hasChunkAt(corner)) return "Площадка не загружена. Подойди ближе.";
        }
        return null;
    }

    static String check(ServerLevel level, BlockPos center) {
        String issue = bounds(level, center);
        if (issue != null) return issue;
        for (var pos : BlockPos.betweenClosed(center.offset(-RADIUS, 0, -RADIUS),
                center.offset(RADIUS, HEIGHT - 1, RADIUS))) {
            if (!level.isEmptyBlock(pos)) return "Занято на " + pos.toShortString() + ". Нужен свободный объём 13×15×13.";
        }
        return null;
    }

    private static Layout layout() {
        List<Part> base = new ArrayList<>(), west = new ArrayList<>(), east = new ArrayList<>(), core = new ArrayList<>();
        for (int y = 0; y < HEIGHT; y++) for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            int a = Math.abs(x), b = Math.abs(z), r = Math.max(a, b), sum = a + b;
            Block block = null;
            boolean ring = (r == 4 && sum <= 6) || (r == 3 && sum == 6);
            if (y == 0 && sum <= 9) {
                block = r == 6 || sum == 9 ? Blocks.POLISHED_DEEPSLATE
                        : (r == 5 && sum < 8 ? Blocks.SMOOTH_STONE : Blocks.DEEPSLATE_TILES);
                base.add(new Part(x, y, z, block));
                continue;
            }
            if ((y == 1 || y == 11) && r <= 4 && sum <= 6) {
                block = ring ? Blocks.IRON_BLOCK : Blocks.POLISHED_BLACKSTONE;
            } else if (y >= 1 && y <= 11 && ((a == 5 && b <= 1) || (a == 4 && b == 4))) {
                block = y % 3 == 0 ? (x < 0 ? Blocks.BLUE_CONCRETE : Blocks.WAXED_CUT_COPPER)
                        : y % 3 == 1 ? Blocks.IRON_BLOCK : Blocks.POLISHED_DEEPSLATE;
            } else if (y >= 2 && y <= 10 && ring) {
                block = y == 2 || y == 6 || y == 10 ? Blocks.WAXED_CUT_COPPER : Blocks.LIGHT_BLUE_STAINED_GLASS;
            } else if (y >= 2 && y <= 10 && r <= 1 && (x == 0 || z == 0)) {
                core.add(new Part(x, y, z, y % 2 == 0 ? Blocks.SEA_LANTERN : Blocks.OCHRE_FROGLIGHT));
                continue;
            } else if (y == 12 && r <= 3 && sum <= 4) {
                block = r == 2 ? Blocks.WAXED_CUT_COPPER : Blocks.POLISHED_DEEPSLATE;
            } else if (y == 13 && r <= 1) {
                block = Blocks.IRON_BLOCK;
            } else if (y == 14 && r == 0) {
                core.add(new Part(x, y, z, Blocks.SEA_LANTERN));
                continue;
            }
            if (block != null) {
                boolean left = x < 0 || (x == 0 && z < 0);
                (left ? west : east).add(new Part(x, y, z, block));
            }
        }
        return new Layout(List.copyOf(base), List.copyOf(west), List.copyOf(east), List.copyOf(core));
    }

    private void plan(HubReactorPlan progress) {
        var work = new ArrayList<>(LAYOUT.base);
        work.addAll(LAYOUT.west.subList(0, LAYOUT.west.size() * progress.progress(0) / 10000));
        work.addAll(LAYOUT.east.subList(0, LAYOUT.east.size() * progress.progress(1) / 10000));
        if (progress.complete()) work.addAll(LAYOUT.core);
        queue = work;
        next = 0;
    }

    void changed() { nextCheck = 0; queue = List.of(); next = 0; }

    // Nothing is stored per block in v1. Require the entire original build before removing any part.
    String dismantle(ServerLevel level, HubReactorPlan progress, BlockPos center) {
        var site = progress.site;
        if (site.gui() || !site.demo() || !progress.complete()) return "Разобрать можно только собранное блочное демо.";
        if (!site.paused()) return "Сначала выполни /project pause и дождись подтверждения.";
        if (!matches(site.id()) || !center.equals(new BlockPos(site.x(), site.y(), site.z())))
            return "Мир или центр не совпадает с проектом.";
        String issue = bounds(level, center);
        if (issue != null) return issue;
        var volume = new AABB(center.offset(-RADIUS, 0, -RADIUS), center.offset(RADIUS + 1, HEIGHT + 1, RADIUS + 1));
        if (level.players().stream().anyMatch(p -> !p.isSpectator() && p.getBoundingBox().intersects(volume)))
            return "Перед разборкой выведи игроков с площадки.";

        var blocks = new HashMap<BlockPos, Block>();
        for (var parts : List.of(LAYOUT.base, LAYOUT.west, LAYOUT.east, LAYOUT.core)) {
            for (var part : parts) blocks.put(center.offset(part.x, part.y, part.z), part.material);
        }
        for (var pos : BlockPos.betweenClosed(center.offset(-RADIUS, 0, -RADIUS),
                center.offset(RADIUS, HEIGHT - 1, RADIUS))) {
            var actual = level.getBlockState(pos);
            var expected = blocks.get(pos);
            if (expected == null ? !actual.isAir() : actual != expected.defaultBlockState())
                return "Площадка отличается от демо на " + pos.toShortString() + ". Блоки сохранены.";
        }
        var order = new ArrayList<>(blocks.keySet());
        order.sort(Comparator.comparingInt((BlockPos pos) -> pos.getY()).reversed());
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        for (var pos : order) {
            if (level.getBlockState(pos) != blocks.get(pos).defaultBlockState()
                    || !level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags)) {
                for (var previous : order) {
                    if (previous.equals(pos)) break;
                    if (level.isEmptyBlock(previous))
                        level.setBlock(previous, blocks.get(previous).defaultBlockState(), flags);
                }
                return "Не удалось разобрать демо на " + pos.toShortString() + ". Проверь площадку.";
            }
        }
        changed();
        status = "Демо разобрано";
        return null;
    }

    void tick(ServerLevel level, HubReactorPlan progress, long now) {
        if (progress.site.gui()) return;
        if (now < nextCheck) return;
        var site = progress.site;
        if (!matches(site.id())) {
            status = "Другой мир. Стройка остановлена.";
            return;
        }
        var center = new BlockPos(site.x(), site.y(), site.z());
        String issue = bounds(level, center);
        if (issue != null) {
            status = issue;
            nextCheck = now + 60;
            return;
        }
        if (next == queue.size()) plan(progress);
        int placed = 0, checked = 0;
        while (next < queue.size() && placed < BATCH && checked++ < 128) {
            var part = queue.get(next);
            var pos = center.offset(part.x, part.y, part.z);
            var state = level.getBlockState(pos);
            if (!state.is(part.material)) {
                if (!state.isAir()) {
                    status = "Помеха на " + pos.toShortString() + ". Блок сохранён.";
                    nextCheck = now + 60;
                    return;
                }
                if ((placed == 0 && occupied(level, center)) || !level.getEntities((Entity) null, new AABB(pos), Entity::isAlive).isEmpty()) {
                    status = "Освободи центр реактора и место монтажа на " + pos.toShortString();
                    nextCheck = now + 20;
                    return;
                }
                if (!level.setBlock(pos, part.material.defaultBlockState(), Block.UPDATE_CLIENTS)) {
                    status = "Не удалось поставить блок на " + pos.toShortString();
                    nextCheck = now + 60;
                    return;
                }
                placed++;
                if (placed==1) HubReactorAssembly.spark(level,pos);
            }
            next++;
        }
        if (next == queue.size()) {
            status = progress.complete() ? "Ядро запущено" : "Ожидание материалов";
            nextCheck = now + 600;
        } else status = "Монтаж · " + next + "/" + queue.size();
    }

    private static boolean occupied(ServerLevel level, BlockPos center) {
        var inside = new AABB(center.offset(-4, 0, -4), center.offset(5, 14, 5));
        return level.players().stream().anyMatch(p -> !p.isSpectator() && p.getBoundingBox().intersects(inside));
    }
}
