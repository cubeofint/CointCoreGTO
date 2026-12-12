package Crazer.cubeofinterest.cointcoregto;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Locale;
import java.util.List;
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
    private static final ForgeConfigSpec.ConfigValue<String> EXPERT_ID;
    private static final ForgeConfigSpec.ConfigValue<String> ACCESS_AUTHORITY;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> ADMIN_GROUPS;
    private static final ForgeConfigSpec.IntValue EXPERT_PASS_SEASON;
    private static final ForgeConfigSpec.BooleanValue REQUIRE_HUB_ENTRY;
    private static final ForgeConfigSpec.BooleanValue SYNC_COSMETICS;
    private static final ForgeConfigSpec.BooleanValue SHARED_CHAT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        SHARED_CHAT = builder.comment("Share global, trade and private chat within a Normal / Expert / Hub group. Restart to apply.")
                .define("sharedChatEnabled", true);
        HUB_ID = builder.comment("ID of the waiting server. Set the same ID on participating servers. Empty disables Hub.")
                .define("hubNodeId", "", HubConfig::validOptionalId);
        DEFAULT_GAME = builder.comment("Game node offered on the hub to players without a previous server.")
                .define("defaultGameNodeId", "", HubConfig::validOptionalId);
        EXPERT_ID = builder.comment("Protected Expert node. Empty preserves single-game-server routing.")
                .define("expertNodeId", "", HubConfig::validOptionalId);
        ACCESS_AUTHORITY = builder.comment("Game node with the authoritative LuckPerms user data.")
                .define("expertAccessAuthority", "", HubConfig::validOptionalId);
        ADMIN_GROUPS = builder.comment("LuckPerms groups with Expert access in addition to sg and paid passes.")
                .defineListAllowEmpty("expertAdminGroups", List.of("admin"), value -> value instanceof String name && validId(name));
        EXPERT_PASS_SEASON = builder.comment("Season whose paid Expert passes are valid. Zero disables seasonal passes.")
                .defineInRange("expertPassSeason", 1, 0, 9999);
        REQUIRE_HUB_ENTRY = builder.comment("Require a recent transfer from the hub before joining a game node.")
                .define("requireHubEntry", false);
        SYNC_COSMETICS = builder.comment("Show each game profile's equipped Coint_UI cosmetics on the shared hub.")
                .define("syncCosmetics", false);
        NODE_NAME = builder.comment("Label for this node in the server menu. Empty uses node_id.")
                .define("nodeName", "", value -> value instanceof String name && name.length() <= 64 && name.lines().count() <= 1);
        EVACUATION_SECONDS = builder.comment("Start sending players to the hub this many seconds before a restart.")
                .defineInRange("evacuationSeconds", 30, 15, 120);
        HUB_RADIUS = builder.comment("Maximum horizontal distance from world spawn for hub guests. Zero disables the limit.")
                .defineInRange("hubRadius", 0, 0, 4096);
        SPAWN_ON_JOIN = builder.comment("Bring hub guests to world spawn when they join or respawn.")
                .define("spawnOnJoin", false);
        GUEST_BUFFS = builder.comment("Give hub players flight, invulnerability and night vision, and prevent item pickup and dropping by guests.")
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

    static boolean sharedChatEnabled() {
        return SPEC.isLoaded() && SHARED_CHAT.get();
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

    static boolean requireHubEntry() {
        return SPEC.isLoaded() && REQUIRE_HUB_ENTRY.get();
    }

    static int expertPassSeason() {
        return EXPERT_PASS_SEASON.get();
    }

    static Settings read(ClusterConfig cluster) {
        String node = normalize(cluster.nodeId());
        String hub = hubId();
        String name = NODE_NAME.get().strip();
        if (name.isEmpty()) name = node.equals(hub) ? "Хаб" : cluster.nodeId();
        String normal = normalize(DEFAULT_GAME.get());
        String expert = normalize(EXPERT_ID.get());
        String authority = normalize(ACCESS_AUTHORITY.get());
        if (!expert.isEmpty() && (normal.isEmpty() || expert.equals(hub) || expert.equals(normal)
                || authority.isEmpty() || authority.equals(hub))) {
            throw new IllegalArgumentException("Configure distinct Normal, Expert and Hub destinations and a LuckPerms authority.");
        }
        return new Settings(hub, node, normal, name, cluster.redirectAddress(), EVACUATION_SECONDS.get(), expert,
                authority, requireHubEntry(), ADMIN_GROUPS.get().stream().map(HubConfig::normalize).toList(), SYNC_COSMETICS.get());
    }

    record Settings(String hub, String node, String defaultGame, String name, String address, int evacuationSeconds,
                    String expert, String accessAuthority, boolean requireHubEntry, List<String> adminGroups,
                    boolean syncCosmetics) {
        boolean lobby() {
            return node.equals(hub);
        }

        boolean expertNode(String id) {
            return !expert.isEmpty() && expert.equals(id);
        }

        boolean publishesExpertAccess() {
            return !expert.isEmpty() && node.equals(accessAuthority);
        }
    }
}
