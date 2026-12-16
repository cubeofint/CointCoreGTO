package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;

/** Immutable snapshot of decorative blocks. A cell index always refers to the source orientation. */
public final class HubReactorTemplate {
    public static final int MAX_AXIS = 64, MAX_VOLUME = 131072, MAX_BLOCKS = 40000;
    private static final int VERSION = 1;
    private static final Set<String> SOURCES = Set.of("minecraft","xtonesreworked","factory_blocks",CointCoreGTO.MODID);
    private static final Set<String> KEYS = Set.of("Version", "Width", "Height", "Depth", "Cells", "States", "Palette");

    // Exact classes only. The optional block families below are verified separately.
    private static final Set<Class<?>> DECOR = Set.of(RotatedPillarBlock.class, SlabBlock.class, StairBlock.class,
            WallBlock.class, FenceBlock.class, GlassBlock.class, StainedGlassBlock.class, TintedGlassBlock.class,
            IronBarsBlock.class, StainedGlassPaneBlock.class, GlazedTerracottaBlock.class, ChainBlock.class,
            EndRodBlock.class, AmethystBlock.class);
    private static final Set<String> CUBES = Set.of(("stone granite polished_granite diorite polished_diorite "
            + "andesite polished_andesite cobblestone mossy_cobblestone smooth_stone tuff calcite "
            + "bricks stone_bricks chiseled_stone_bricks cracked_stone_bricks mossy_stone_bricks smooth_basalt "
            + "blackstone polished_blackstone polished_blackstone_bricks cracked_polished_blackstone_bricks "
            + "chiseled_polished_blackstone cobbled_deepslate polished_deepslate deepslate_bricks deepslate_tiles "
            + "chiseled_deepslate cracked_deepslate_bricks cracked_deepslate_tiles sandstone smooth_sandstone "
            + "chiseled_sandstone cut_sandstone red_sandstone smooth_red_sandstone chiseled_red_sandstone "
            + "cut_red_sandstone nether_bricks red_nether_bricks cracked_nether_bricks chiseled_nether_bricks "
            + "end_stone end_stone_bricks purpur_block quartz_block chiseled_quartz_block smooth_quartz quartz_bricks "
            + "prismarine prismarine_bricks dark_prismarine sea_lantern glowstone shroomlight terracotta "
            + "iron_block gold_block netherite_block diamond_block emerald_block lapis_block coal_block "
            + "bamboo_mosaic mud_bricks packed_mud clay bookshelf").split(" "));

    private final Layout layout;
    private final int[] cells, states, thresholds;
    private final BlockState[] palette;

    private HubReactorTemplate(Layout layout, int[] cells, int[] states, BlockState[] palette) {
        this.layout = layout;
        this.cells = cells;
        this.states = states;
        this.palette = palette;
        this.thresholds = layout.thresholds(cells);
    }

    public int width() { return layout.width(); }
    public int height() { return layout.height(); }
    public int depth() { return layout.depth(); }
    public int size() { return cells.length; }
    Layout layout() { return layout; }
    int cell(int index) { return cells[index]; }
    int indexOf(int cell) { return Arrays.binarySearch(cells,cell); }

    // A compact silhouette for the editor. No block data or textures cross the wire.
    int[] preview() {
        int[] sample=new int[Math.min(cells.length,1024)];
        for (int i=0;i<sample.length;i++)
            sample[i]=cells[sample.length==1?0:i*(cells.length-1)/(sample.length-1)];
        return sample;
    }
    public BlockPos min(BlockPos base, int turns) { return layout.min(base, turns); }
    public BlockPos max(BlockPos base, int turns) { return layout.max(base, turns); }

    private void checkIndex(int index) {
        if (index < 0 || index >= size()) throw new IllegalArgumentException("Неверный номер блока чертежа.");
    }

    public BlockPos position(BlockPos base, int turns, int index) {
        checkIndex(index);
        return layout.position(base, turns, cells[index]);
    }

    public BlockState state(int turns, int index) {
        checkIndex(index);
        BlockState state = palette[states[index]];
        return switch (turns) {
            case 0 -> state;
            case 1 -> state.rotate(Rotation.CLOCKWISE_90);
            case 2 -> state.rotate(Rotation.CLOCKWISE_180);
            case 3 -> state.rotate(Rotation.COUNTERCLOCKWISE_90);
            default -> throw badRotation();
        };
    }

    public boolean earned(int index, int normal, int expert) {
        checkIndex(index);
        return layout.earned(cells[index], thresholds[index], normal, expert);
    }

    public static HubReactorTemplate capture(ServerLevel level, BlockPos a, BlockPos b) {
        if (level == null || a == null || b == null) throw new IllegalArgumentException("Укажи обе точки в одном мире.");
        Layout layout = Layout.between(a, b);
        if (!level.isInWorldBounds(a) || !level.isInWorldBounds(b)
                || !level.getWorldBorder().isWithinBounds(a) || !level.getWorldBorder().isWithinBounds(b))
            throw new IllegalArgumentException("Область выходит за границы мира или допустимой высоты.");
        int x0 = Math.min(a.getX(), b.getX()), y0 = Math.min(a.getY(), b.getY()), z0 = Math.min(a.getZ(), b.getZ());
        int x1 = Math.max(a.getX(), b.getX()), y1 = Math.max(a.getY(), b.getY()), z1 = Math.max(a.getZ(), b.getZ());
        int cx = x0 >> 4, cz = z0 >> 4;
        var chunks = new LevelChunk[(x1 >> 4) - cx + 1][(z1 >> 4) - cz + 1];
        for (int i = 0; i < chunks.length; i++) {
            for (int j = 0; j < chunks[i].length; j++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx + i, cz + j);
                if (chunk == null) throw new IllegalArgumentException("Часть чанков не загружена. Подойди ближе к постройке.");
                chunks[i][j] = chunk;
                // Includes pending block entities, without instantiating or ticking them.
                for (BlockPos p : chunk.getBlockEntitiesPos()) {
                    if (p.getX() >= x0 && p.getX() <= x1 && p.getY() >= y0 && p.getY() <= y1
                            && p.getZ() >= z0 && p.getZ() <= z1)
                        throw new IllegalArgumentException("Блок с данными на " + p.toShortString() + ". Убери его из области.");
                }
            }
        }

        int[] cells = new int[Math.min(layout.volume(), MAX_BLOCKS)], states = new int[cells.length];
        var palette = new LinkedHashMap<BlockState, Integer>();
        var pos = new BlockPos.MutableBlockPos();
        int count = 0;
        // Y, X, Z order persists as the ownership bit mask even after a rotation or restart.
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    var chunk = chunks[(x >> 4) - cx][(z >> 4) - cz];
                    BlockState state = chunk.getBlockState(pos.set(x, y, z));
                    if (state.is(Blocks.AIR) || state.is(Blocks.CAVE_AIR) || state.is(Blocks.VOID_AIR)) continue;
                    if (count == MAX_BLOCKS) throw new IllegalArgumentException("В чертеже допускается до 40 000 блоков.");
                    Integer key = palette.get(state);
                    if (key == null) {
                        validate(state, " на " + pos.toShortString());
                        key = palette.size();
                        palette.put(state, key);
                    }
                    cells[count] = ((y - y0) * layout.width() + x - x0) * layout.depth() + z - z0;
                    states[count++] = key;
                }
            }
        }
        if (count == 0) throw new IllegalArgumentException("В выделенной области только воздух.");
        return new HubReactorTemplate(layout, Arrays.copyOf(cells, count), Arrays.copyOf(states, count),
                palette.keySet().toArray(BlockState[]::new));
    }

    private static void validate(BlockState state, String where) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!state.getFluidState().isEmpty())
            throw new IllegalArgumentException("Жидкость или затопленный блок" + where + ". Убери воду или лаву.");
        if (!staticDecor(id,state))
            throw new IllegalArgumentException("Нельзя сохранить " + id + where + ". Нужен статичный декор Minecraft, «Горизонта», XTones или Factory Blocks.");
    }

    static boolean staticDecor(ResourceLocation id,BlockState state) {
        return state.getFluidState().isEmpty() && !state.isAir() && !state.hasBlockEntity() && !state.isRandomlyTicking()
                && !state.isSignalSource() && !state.hasAnalogOutputSignal() && decorative(id,state.getBlock().getClass());
    }

    static boolean decorative(ResourceLocation id, Class<?> type) {
        if (id == null) return false;
        if (CointCoreGTO.MODID.equals(id.getNamespace()))
            return type == Block.class && HubOrbitDecor.contains(id.getPath());
        // Optional dependencies: no linkage on the lite hub. Exclude fans, lamps and unknown subclasses.
        if (id.getNamespace().equals("xtonesreworked")) {
            // TankBlocks in XTones 1.0.4 registers these panels as plain Minecraft blocks.
            if (type == Block.class) return id.getPath().matches("tank_block_([0-9]|1[0-5])");
            return (type.getName().equals("net.tobsend.xtonesreworked.block.custom.XBlock")
                    || type.getName().equals("net.tobsend.xtonesreworked.block.custom.XGlass"))
                    && id.getPath().matches("[a-z]+_block_([0-9]|1[0-5])");
        }
        if (id.getNamespace().equals("factory_blocks")) {
            return type.getName().equals("com.periut.factoryblocks.block.BaseFactoryBlock")
                    && !id.getPath().contains("fan");
        }
        if (!id.getNamespace().equals("minecraft")) return false;
        if (DECOR.contains(type)) return true;
        String name = id.getPath();
        return type == Block.class && (CUBES.contains(name) || name.endsWith("_concrete") || name.endsWith("_wool")
                || name.endsWith("_terracotta") || name.endsWith("_planks") || name.startsWith("waxed_"));
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        tag.putInt("Width", width());
        tag.putInt("Height", height());
        tag.putInt("Depth", depth());
        tag.putIntArray("Cells", cells.clone());
        tag.putIntArray("States", states.clone());
        var entries = new ListTag();
        for (BlockState state : palette) entries.add(NbtUtils.writeBlockState(state));
        tag.put("Palette", entries);
        return tag;
    }

    public static HubReactorTemplate load(CompoundTag tag) {
        if (tag == null || !tag.contains("Version", Tag.TAG_INT) || tag.getInt("Version") != VERSION)
            throw new IllegalArgumentException("Неизвестная версия чертежа.");
        if (!tag.getAllKeys().equals(KEYS) || !tag.contains("Width", Tag.TAG_INT)
                || !tag.contains("Height", Tag.TAG_INT) || !tag.contains("Depth", Tag.TAG_INT)
                || !tag.contains("Cells", Tag.TAG_INT_ARRAY) || !tag.contains("States", Tag.TAG_INT_ARRAY))
            throw new IllegalArgumentException("Неверный формат чертежа.");
        var layout = new Layout(tag.getInt("Width"), tag.getInt("Height"), tag.getInt("Depth"));
        int[] cells = tag.getIntArray("Cells"), states = tag.getIntArray("States");
        ListTag entries = tag.getList("Palette", Tag.TAG_COMPOUND);
        if (cells.length == 0 || cells.length > MAX_BLOCKS || cells.length != states.length
                || entries.isEmpty() || entries.size() > cells.length)
            throw new IllegalArgumentException("Неверное количество блоков или размер палитры.");
        int used = 0;
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] < 0 || cells[i] >= layout.volume() || i > 0 && cells[i] <= cells[i - 1])
                throw new IllegalArgumentException("Неверные координаты или порядок блоков в чертеже.");
            if (states[i] < 0 || states[i] > used || states[i] >= entries.size())
                throw new IllegalArgumentException("Неверный индекс в палитре чертежа.");
            if (states[i] == used) used++;
        }
        if (used != entries.size()) throw new IllegalArgumentException("В палитре есть лишние записи.");
        var palette = new BlockState[entries.size()];
        var seen = new HashSet<BlockState>();
        for (int i = 0; i < palette.length; i++) {
            CompoundTag entry = entries.getCompound(i);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("Name"));
            if (id == null || !SOURCES.contains(id.getNamespace()) || !BuiltInRegistries.BLOCK.containsKey(id))
                throw new IllegalArgumentException("Неизвестный блок в палитре чертежа: " + id);
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
            validate(state, " в палитре");
            // Vanilla silently substitutes defaults for missing states and unknown properties.
            if (!entry.equals(NbtUtils.writeBlockState(state)) || !seen.add(state))
                throw new IllegalArgumentException("Неверное или повторное состояние блока " + id + ".");
            palette[i] = state;
        }
        return new HubReactorTemplate(layout, cells.clone(), states.clone(), palette);
    }

    private static IllegalArgumentException badRotation() {
        return new IllegalArgumentException("Допустим поворот на 0, 90, 180 или 270 градусов.");
    }

    public record Layout(int width, int height, int depth) {
        public Layout {
            if (width < 1 || height < 1 || depth < 1 || width > MAX_AXIS || height > MAX_AXIS || depth > MAX_AXIS)
                throw new IllegalArgumentException("Длина, ширина и высота должны быть от 1 до 64 блоков.");
            if (width * height * depth > MAX_VOLUME)
                throw new IllegalArgumentException("Объём области больше 131 072 блоков. Уменьши выделение.");
        }

        static Layout between(BlockPos a, BlockPos b) {
            return new Layout(span(a.getX(), b.getX()), span(a.getY(), b.getY()), span(a.getZ(), b.getZ()));
        }

        private static int span(int a, int b) {
            return (int) Math.min(MAX_AXIS + 1, Math.abs((long) a - b) + 1);
        }

        int volume() { return width * height * depth; }

        private boolean swaps(int turns) {
            if (turns < 0 || turns > 3) throw badRotation();
            return turns % 2 == 1;
        }

        // Even spans use [-n/2, n/2-1] on each rotated axis. Rotate in corner coordinates first.
        BlockPos min(BlockPos base, int turns) {
            return swaps(turns) ? base.offset(-depth / 2, 0, -width / 2) : base.offset(-width / 2, 0, -depth / 2);
        }

        BlockPos max(BlockPos base, int turns) {
            return swaps(turns) ? base.offset((depth - 1) / 2, height - 1, (width - 1) / 2)
                    : base.offset((width - 1) / 2, height - 1, (depth - 1) / 2);
        }

        BlockPos position(BlockPos base, int turns, int cell) {
            int x = cell / depth % width, z = cell % depth, y = cell / depth / width;
            BlockPos corner = min(base, turns);
            return switch (turns) {
                case 0 -> corner.offset(x, y, z);
                case 1 -> corner.offset(depth - 1 - z, y, x);
                case 2 -> corner.offset(width - 1 - x, y, depth - 1 - z);
                case 3 -> corner.offset(z, y, width - 1 - x);
                default -> throw badRotation();
            };
        }

        private int side(int cell) {
            int x = cell / depth % width;
            return x < width / 2 ? 0 : x >= (width + 1) / 2 ? 1 : 2;
        }

        int[] thresholds(int[] cells) {
            int[] totals = new int[3], placed = new int[3], result = new int[cells.length];
            for (int cell : cells) totals[side(cell)]++;
            for (int i = 0; i < cells.length; i++) {
                int side = side(cells[i]);
                result[i] = (++placed[side] * 10000 + totals[side] - 1) / totals[side];
            }
            return result;
        }

        boolean earned(int cell, int threshold, int normal, int expert) {
            if (normal < 0 || normal > 10000 || expert < 0 || expert > 10000)
                throw new IllegalArgumentException("Прогресс выходит за пределы 0–100%.");
            int side = side(cell);
            int progress = side == 0 ? normal : side == 1 ? expert : (normal + expert) / 2;
            return progress >= threshold;
        }
    }
}
