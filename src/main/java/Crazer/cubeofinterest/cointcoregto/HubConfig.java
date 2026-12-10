package Crazer.cubeofinterest.cointcoregto;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Locale;
import java.util.regex.Pattern;

final class HubConfig {
    static final String FILE = "CointCoreGTO-Hub.toml";
    static final ForgeConfigSpec SPEC;
    private static final Pattern NODE_ID = Pattern.compile("[a-zA-Z0-9._-]{1,64}");
    private static final ForgeConfigSpec.ConfigValue<String> HUB_ID;
    private static final ForgeConfigSpec.ConfigValue<String> DEFAULT_GAME;
    private static final ForgeConfigSpec.ConfigValue<String> NODE_NAME;
    private static final ForgeConfigSpec.IntValue EVACUATION_SECONDS;
    private static final ForgeConfigSpec.IntValue HUB_RADIUS;
    private static final ForgeConfigSpec.BooleanValue SPAWN_ON_JOIN;
    private static final ForgeConfigSpec.BooleanValue GUEST_BUFFS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        HUB_ID = builder.comment("ID of the waiting server. Set the same ID on participating servers. Empty disables Hub.")
                .define("hubNodeId", "", HubConfig::validOptionalId);
        DEFAULT_GAME = builder.comment("Game node offered on the hub to players without a previous server.")
                .define("defaultGameNodeId", "", HubConfig::validOptionalId);
        NODE_NAME = builder.comment("Label for this node in the server menu. Empty uses node_id.")
                .define("nodeName", "", value -> value instanceof String name && name.length() <= 64 && name.lines().count() <= 1);
        EVACUATION_SECONDS = builder.comment("Start sending players to the hub this many seconds before a restart.")
                .defineInRange("evacuationSeconds", 30, 15, 120);
        HUB_RADIUS = builder.comment("Maximum horizontal distance from world spawn for hub guests. Zero disables the limit.")
                .defineInRange("hubRadius", 0, 0, 4096);
        SPAWN_ON_JOIN = builder.comment("Bring hub guests to world spawn when they join or respawn.")
                .define("spawnOnJoin", false);
        GUEST_BUFFS = builder.comment("Give hub guests flight and night vision, and prevent item pickup and dropping.")
                .define("guestBuffs", false);
        SPEC = builder.build();
    }

    private HubConfig() {}

    private static boolean validOptionalId(Object value) {
        return value instanceof String id && (id.isEmpty() || validId(id));
    }

    static boolean validId(String id) {
        return id != null && NODE_ID.matcher(id).matches();
    }

    static String normalize(String id) {
        return id.toLowerCase(Locale.ROOT);
    }

    static boolean isLobby(String nodeId) {
        return SPEC.isLoaded() && !HUB_ID.get().isEmpty() && HUB_ID.get().equalsIgnoreCase(nodeId);
    }

    static String hubId() {
        return SPEC.isLoaded() ? normalize(HUB_ID.get()) : "";
    }

    static int hubRadius() {
        return HUB_RADIUS.get();
    }

    static boolean spawnOnJoin() {
        return SPAWN_ON_JOIN.get();
    }

    static boolean guestBuffs() {
        return GUEST_BUFFS.get();
    }

    static Settings read(ClusterConfig cluster) {
        String node = normalize(cluster.nodeId());
        String hub = hubId();
        String name = NODE_NAME.get().strip();
        if (name.isEmpty()) name = node.equals(hub) ? "Хаб" : cluster.nodeId();
        return new Settings(hub, node, normalize(DEFAULT_GAME.get()), name, cluster.redirectAddress(), EVACUATION_SECONDS.get());
    }

    record Settings(String hub, String node, String defaultGame, String name, String address, int evacuationSeconds) {
        boolean lobby() {
            return node.equals(hub);
        }
    }
}
