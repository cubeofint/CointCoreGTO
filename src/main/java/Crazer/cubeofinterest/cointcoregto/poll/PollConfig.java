package Crazer.cubeofinterest.cointcoregto.poll;

import net.minecraftforge.common.ForgeConfigSpec;

public final class PollConfig {
    public static final String FILE_NAME = "CointCoreGTO-Polls.toml";
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.EnumValue<Storage> STORAGE;

    public enum Storage { AUTO, LOCAL, MYSQL }

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        STORAGE = builder.comment(
                "AUTO: local world file when the cluster is disabled, shared MySQL when enabled.",
                "MYSQL uses credentials from cointcoregto-cluster.properties, even on a standalone server.",
                "Restart after changing storage. Existing polls/votes are not migrated between backends.",
                "A MySQL failure never falls back to LOCAL: this would split votes."
        ).defineEnum("storage", Storage.AUTO);
        SPEC = builder.build();
    }

    public static Storage storage() {
        return STORAGE.get();
    }
}
