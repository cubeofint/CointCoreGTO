package Crazer.cubeofinterest.cointcoregto.building;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Identity allowlist, not a namespace wildcard or a configurable protection bypass. */
final class DecorativeIds {
    private static final Set<String> VANILLA = words("air cave_air void_air stone granite polished_granite "
            + "diorite polished_diorite andesite polished_andesite cobblestone mossy_cobblestone "
            + "stone_bricks mossy_stone_bricks cracked_stone_bricks chiseled_stone_bricks smooth_stone "
            + "bricks sandstone chiseled_sandstone cut_sandstone smooth_sandstone "
            + "red_sandstone chiseled_red_sandstone cut_red_sandstone smooth_red_sandstone "
            + "deepslate cobbled_deepslate polished_deepslate deepslate_bricks cracked_deepslate_bricks "
            + "deepslate_tiles cracked_deepslate_tiles chiseled_deepslate "
            + "blackstone polished_blackstone polished_blackstone_bricks cracked_polished_blackstone_bricks "
            + "chiseled_polished_blackstone basalt polished_basalt smooth_basalt "
            + "nether_bricks red_nether_bricks cracked_nether_bricks chiseled_nether_bricks "
            + "end_stone end_stone_bricks purpur_block purpur_pillar glass glass_pane tinted_glass terracotta");
    private static final Set<String> CHISEL_MATERIALS = words("stone cobblestone granite diorite andesite "
            + "bricks sandstone red_sandstone deepslate blackstone end_stone nether_brick purpur glass");
    // Audited Chisel Reborn 2.0.0 ID layout: <variant>/<material>. Resource materials are never allowed.
    private static final Set<String> CHISEL_VARIANTS = words("array bevel_creeper bevel_skeleton bismuth braid "
            + "brick bricks bricks2 bricks3 bubble cart cells chaotic_bricks chaotic_medium chaotic_small "
            + "chinese chinese2 chrono chunky circular cobble coin_heads coin_tails cracked cracked_bricks "
            + "crate_dark crate_light crude_horizontal crude_paneling crude_vertical crushed cut dent dungeon "
            + "embossed encased encased_bricks encased_large encased_smooth four fourornate french gears gem "
            + "glyphs goldborder happy horizontal ironfencemodern japanese japanese2 jellybean large large_bricks "
            + "large_tile large_tile_bismuth largeingot largeornate layer legacy light llama log_bordered masonry "
            + "moon mosaic neon neon_panel noborder ornate ornatelayer ornatesteel ornatesteel_old panel "
            + "panelclassic paneling pillar plates poison prism raw reinforced reinforcedcobble rivets road "
            + "screen shale shipping_crate simple slant small small_bricks smallingot smooth soft_bricks "
            + "solid_bricks space spaceblack stacked star steelframe stone streak sunken thick thin "
            + "tiles_medium tiles_medium_bismuth tiles_small triple_bricks twist vents vertical weaver zag zelda");
    private static final Set<String> GT_CONCRETE = new HashSet<>();
    private static final Set<String> RESOURCE_CATEGORIES = Set.of("ores", "storage_blocks", "raw_materials", "ingots", "nuggets", "gems", "dusts");

    static {
        for (String wood : words("oak spruce birch jungle acacia dark_oak mangrove cherry bamboo crimson warped")) {
            VANILLA.add(wood + "_planks");
            VANILLA.add(wood + "_slab");
            VANILLA.add(wood + "_stairs");
            CHISEL_MATERIALS.add(wood + "_planks");
        }
        for (String color : words("white orange magenta light_blue yellow lime pink gray light_gray cyan "
                + "purple blue brown green red black")) {
            for (String suffix : words("wool concrete terracotta glazed_terracotta stained_glass stained_glass_pane")) {
                VANILLA.add(color + "_" + suffix);
            }
            CHISEL_MATERIALS.add(color + "_concrete");
            CHISEL_MATERIALS.add(color + "_wool");
        }
        for (String stone : words("stone cobblestone mossy_cobblestone stone_brick mossy_stone_brick "
                + "granite polished_granite diorite polished_diorite andesite polished_andesite brick "
                + "sandstone smooth_sandstone red_sandstone smooth_red_sandstone "
                + "cobbled_deepslate polished_deepslate deepslate_brick deepslate_tile blackstone "
                + "polished_blackstone polished_blackstone_brick nether_brick red_nether_brick end_stone_brick purpur")) {
            VANILLA.add(stone + "_slab");
            VANILLA.add(stone + "_stairs");
            VANILLA.add(stone + "_wall");
        }
        VANILLA.addAll(words("smooth_stone_slab cut_sandstone_slab cut_red_sandstone_slab"));
        for (String shade : words("light dark")) {
            String concrete = shade + "_concrete";
            GT_CONCRETE.add(concrete);
            for (String suffix : words("bricks cobblestone small_tile tile windmill_a windmill_b")) {
                GT_CONCRETE.add(concrete + "_" + suffix);
            }
            for (String prefix : words("chiseled polished")) GT_CONCRETE.add(prefix + "_" + concrete);
            for (String prefix : words("cracked mossy small square")) GT_CONCRETE.add(prefix + "_" + concrete + "_bricks");
            GT_CONCRETE.add("mossy_" + concrete + "_cobblestone");
        }
    }

    private DecorativeIds() {}

    static boolean allowed(String id) {
        if (id == null) return false;
        int colon = id.indexOf(':');
        if (colon < 1 || id.indexOf(':', colon + 1) >= 0) return false;
        String path = id.substring(colon + 1);
        return switch (id.substring(0, colon)) {
            case "minecraft" -> VANILLA.contains(path);
            case "gtceu" -> GT_CONCRETE.contains(path);
            case "chisel" -> {
                int slash = path.indexOf('/');
                yield slash > 0 && CHISEL_VARIANTS.contains(path.substring(0, slash))
                        && CHISEL_MATERIALS.contains(path.substring(slash + 1));
            }
            default -> false;
        };
    }

    static boolean protectedTag(String path) {
        for (String category : RESOURCE_CATEGORIES) {
            if (path.equals(category) || path.startsWith(category + "/") || path.endsWith("_" + category)) return true;
        }
        return false;
    }

    private static Set<String> words(String value) {
        return new HashSet<>(Arrays.asList(value.split(" ")));
    }
}
