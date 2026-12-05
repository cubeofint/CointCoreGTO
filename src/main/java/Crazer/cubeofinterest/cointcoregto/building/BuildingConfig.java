package Crazer.cubeofinterest.cointcoregto.building;

import net.minecraftforge.common.ForgeConfigSpec;

/** Register SPEC as a COMMON config from the mod constructor. No policy overrides are exposed. */
public final class BuildingConfig {
    public static final String FILE_NAME = "CointCoreGTO-Building.toml";
    public static final int MAX_SELECTED_BLOCKS = 32768;
    public static final int MAX_WORK_PER_TICK = 4096;
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue ENABLED;
    private static final ForgeConfigSpec.IntValue MAX_BLOCKS;
    private static final ForgeConfigSpec.IntValue WORK_PER_TICK;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ENABLED = builder.comment("Safe decorative /dset and //dset. Requires LuckPerms and own FTB team claims.")
                .define("enabled", true);
        MAX_BLOCKS = builder.comment("Maximum selected volume, including unchanged blocks. Hard ceiling: 32768.")
                .defineInRange("maxSelectedBlocks", MAX_SELECTED_BLOCKS, 1, MAX_SELECTED_BLOCKS);
        WORK_PER_TICK = builder.comment("GLOBAL budget shared by validation, edits and undo, across all players.",
                        "Neighbor and shape updates are suppressed to prevent indirect edits and item drops.",
                        "Unclaimed personal dimensions and WorldEdit selections are intentionally unsupported.")
                .defineInRange("blocksPerTick", 256, 1, MAX_WORK_PER_TICK);
        SPEC = builder.build();
    }

    private BuildingConfig() {}

    public static boolean enabled() {
        return !SPEC.isLoaded() || ENABLED.get();
    }

    public static int maxSelectedBlocks() {
        return SPEC.isLoaded() ? Math.max(1, Math.min(MAX_SELECTED_BLOCKS, MAX_BLOCKS.get())) : MAX_SELECTED_BLOCKS;
    }

    public static int blocksPerTick() {
        return SPEC.isLoaded() ? Math.max(1, Math.min(MAX_WORK_PER_TICK, WORK_PER_TICK.get())) : 256;
    }
}
