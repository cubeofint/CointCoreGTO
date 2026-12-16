package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.industry.HubResonanceWorldLayout.*;

/** A single physical gate per lobby save. This binding outlives season changes. */
final class HubResonanceWorldSite extends SavedData {
    private static final String FILE = "coint_hub_resonance_gate";
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private record Part(BlockPos pos, BlockState state) {}

    private record Gate(BlockPos base, Direction front, AABB area) {
        static Gate at(BlockPos base, Direction front) {
            var a = base.relative(front, -BACK).relative(front.getClockWise(), -SIDE);
            var b = base.relative(front, FRONT).relative(front.getClockWise(), SIDE).above(TOP);
            return new Gate(base, front, new AABB(a).minmax(new AABB(b)));
        }

        List<Part> parts() {
            var parts = new ArrayList<Part>(BLOCKS.size());
            for (var cell : BLOCKS) {
                var pos = base.relative(front, cell.front()).relative(front.getCounterClockWise(), cell.right()).above(cell.up());
                Block block = switch (cell.material()) {
                    case 'U' -> Blocks.POLISHED_DEEPSLATE;
                    case 'H' -> Blocks.WAXED_CUT_COPPER;
                    case 'D' -> Blocks.SMOOTH_STONE;
                    case 'B' -> Blocks.POLISHED_BLACKSTONE_BRICKS;
                    case 'A' -> Blocks.CYAN_CONCRETE;
                    case 'F' -> Blocks.DEEPSLATE_TILES;
                    case 'L' -> Blocks.SEA_LANTERN;
                    case 'S' -> Blocks.POLISHED_BLACKSTONE_SLAB;
                    case 'X' -> Blocks.CHISELED_POLISHED_BLACKSTONE;
                    default -> throw new IllegalStateException("Unsupported gate cell " + cell.material());
                };
                parts.add(new Part(pos, block.defaultBlockState()));
            }
            return parts;
        }

        String check(HubReactor service, boolean placing) {
            var level = service.server.overworld();
            if (area.minY < level.getMinBuildHeight() || area.maxY > level.getMaxBuildHeight())
                return "Проверьте высоту. Для врат нужно 27 блоков вверх.";
            var spawn = level.getSharedSpawnPos();
            if (placing && (service.installation.overlaps(area) || service.architect.library.overlaps(area)))
                return "Площадка пересекает другую стройку.";
            if (area.intersects(new AABB(spawn).expandTowards(0, 1, 0))) return "Здесь точка появления игроков.";
            int radius = HubConfig.hubRadius();
            for (double x : new double[]{area.minX, area.maxX - 1}) for (double z : new double[]{area.minZ, area.maxZ - 1}) {
                if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(x, area.minY, z))
                        || placing && radius > 0 && Math.hypot(x - spawn.getX(), z - spawn.getZ()) > radius)
                    return "Площадка выходит за границы хаба.";
            }
            for (int x = (int) area.minX >> 4; x <= ((int) area.maxX - 1) >> 4; x++)
                for (int z = (int) area.minZ >> 4; z <= ((int) area.maxZ - 1) >> 4; z++)
                    if (level.getChunkSource().getChunkNow(x, z) == null)
                        return "Подойдите ближе. Нужны все чанки площадки.";
            if (level.players().stream().anyMatch(p -> !p.isSpectator() && area.intersects(p.getBoundingBox())))
                return "Сначала выведите игроков с площадки врат.";
            if (placing) {
                for (var p : BlockPos.betweenClosed((int) area.minX, (int) area.minY, (int) area.minZ,
                        (int) area.maxX - 1, (int) area.maxY - 1, (int) area.maxZ - 1)) {
                    if (!level.isEmptyBlock(p) || level.getBlockEntity(p) != null)
                        return "Занято на " + p.toShortString() + ". Нужен воздух 35×25 и высота 27.";
                }
            }
            return null;
        }
    }

    private Gate gate;

    static HubResonanceWorldSite get(ServerLevel hub) {
        return hub.getDataStorage().computeIfAbsent(HubResonanceWorldSite::load, HubResonanceWorldSite::new, FILE);
    }

    private static HubResonanceWorldSite load(CompoundTag tag) {
        var site = new HubResonanceWorldSite();
        var front = Direction.byName(tag.getString("Facing"));
        if (tag.contains("Base", 4) && front != null && front.getAxis().isHorizontal())
            site.gate = Gate.at(BlockPos.of(tag.getLong("Base")), front);
        return site;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (gate != null) {
            tag.putLong("Base", gate.base.asLong());
            tag.putString("Facing", gate.front.getName());
        }
        return tag;
    }

    BlockPos center() { return gate == null ? null : gate.base; }
    Direction facing() { return gate == null ? Direction.SOUTH : gate.front; }
    boolean contains(BlockPos pos) { return gate != null && gate.area.contains(Vec3.atCenterOf(pos)); }
    boolean overlaps(AABB box) { return gate != null && gate.area.intersects(box); }

    String place(HubReactor service, ServerPlayer player) {
        if (gate != null) return "Врата уже установлены · " + gate.base.toShortString();
        if (player.serverLevel() != service.server.overworld()) return "Выберите место в основном мире хаба.";
        var front = player.getDirection().getOpposite();
        var target = Gate.at(player.blockPosition().relative(front, -FRONT - 1), front);
        var issue = target.check(service, true);
        if (issue != null) return issue;
        var blocks = target.parts();
        if (!apply(player.serverLevel(), blocks, true)) return "Не удалось поставить врата. Проверьте площадку.";
        gate = target;
        setDirty();
        return "Параллакс · Врата установлены · центр " + center().toShortString();
    }

    String remove(HubReactor service) {
        if (gate == null) return "Врата не установлены.";
        var issue = gate.check(service, false);
        if (issue != null) return issue;
        var level = service.server.overworld();
        var blocks = gate.parts();
        for (var part : blocks) {
            if (level.getBlockState(part.pos) != part.state || level.getBlockEntity(part.pos) != null)
                return "Изменён блок на " + part.pos.toShortString() + ". Разборка отменена.";
        }
        if (!apply(level, blocks, false)) return "Не удалось разобрать врата. Проверьте площадку.";
        gate = null;
        setDirty();
        return "Параллакс · Врата разобраны. Прогресс реактора сохранён.";
    }

    // Only touch cells in the original palette. Roll back the exact prefix if a write is refused.
    private static boolean apply(ServerLevel level, List<Part> parts, boolean place) {
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            if ((place ? level.isEmptyBlock(part.pos) : level.getBlockState(part.pos) == part.state)
                    && level.setBlock(part.pos, place ? part.state : AIR, FLAGS)) continue;
            for (int j = i - 1; j >= 0; j--) {
                var prior = parts.get(j);
                if (level.getBlockState(prior.pos) == (place ? prior.state : AIR))
                    level.setBlock(prior.pos, place ? AIR : prior.state, FLAGS);
            }
            return false;
        }
        return true;
    }
}
