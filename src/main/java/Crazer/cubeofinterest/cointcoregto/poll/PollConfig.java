package Crazer.cubeofinterest.cointcoregto.poll;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PollConfig {
    public static final String FILE_NAME = "CointCoreGTO-Polls.toml";
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.EnumValue<Storage> STORAGE;
    private static final List<String> DEFAULT_TIERS = List.of(
            "steam", "lv", "mv", "hv", "ev", "iv", "luv", "zpm",
            "uv", "uhv", "uev", "uiv", "uxv", "opv", "max"
    );
    private static final String DEFAULT_PERMISSION_PREFIX = "cointcoregto.progression.";
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> TIER_ORDER;
    private static final ForgeConfigSpec.ConfigValue<String> TIER_PERMISSION_PREFIX;
    private static final ForgeConfigSpec.BooleanValue MATCH_PRIMARY_GROUP;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> TIER_GROUP_ALIASES;

    public enum Storage { AUTO, LOCAL, MYSQL }

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        STORAGE = builder.comment(
                "AUTO: local world file when the cluster is disabled, shared MySQL when enabled.",
                "MYSQL uses credentials from cointcoregto-cluster.properties, even on a standalone server.",
                "Restart after changing storage. Existing polls/votes are not migrated between backends.",
                "A MySQL failure never falls back to LOCAL: this would split votes."
        ).defineEnum("storage", Storage.AUTO);

        Config previous = legacyEligibility();
        builder.push("eligibility");
        TIER_ORDER = builder.defineListAllowEmpty("tier_order", strings(previous, "tier_order", DEFAULT_TIERS),
                value -> value instanceof String name && !name.isBlank());
        Object prefix = previous.get("tier_permission_prefix");
        TIER_PERMISSION_PREFIX = builder.define("tier_permission_prefix",
                prefix instanceof String text ? text : DEFAULT_PERMISSION_PREFIX);
        Object matchGroups = previous.get("match_primary_group");
        MATCH_PRIMARY_GROUP = builder.define("match_primary_group", !(matchGroups instanceof Boolean enabled) || enabled);
        TIER_GROUP_ALIASES = builder.defineListAllowEmpty("tier_group_aliases",
                strings(previous, "tier_group_aliases", List.of()), value -> value instanceof String);
        builder.pop();
        SPEC = builder.build();
    }

    public static Storage storage() {
        return STORAGE.get();
    }

    static List<String> tiers() {
        if (!SPEC.isLoaded()) return DEFAULT_TIERS;
        List<String> tiers = TIER_ORDER.get().stream().map(PollConfig::normalizeTier)
                .filter(name -> !name.isEmpty()).distinct().toList();
        return tiers.isEmpty() ? DEFAULT_TIERS : tiers;
    }

    static String tierPermissionPrefix() {
        return SPEC.isLoaded() ? TIER_PERMISSION_PREFIX.get().trim().toLowerCase(Locale.ROOT) : DEFAULT_PERMISSION_PREFIX;
    }

    static boolean matchPrimaryGroup() {
        return !SPEC.isLoaded() || MATCH_PRIMARY_GROUP.get();
    }

    static Map<String, List<String>> tierGroupAliases() {
        if (!SPEC.isLoaded()) return Map.of();
        Map<String, List<String>> aliases = new HashMap<>();
        for (String line : TIER_GROUP_ALIASES.get()) {
            String[] parts = line.split("=", 2);
            if (parts.length != 2) continue;
            String tier = normalizeTier(parts[0]);
            List<String> groups = Arrays.stream(parts[1].split(",")).map(PollConfig::normalizeTier)
                    .filter(name -> !name.isEmpty()).distinct().toList();
            if (!tier.isEmpty() && !groups.isEmpty()) aliases.put(tier, groups);
        }
        return aliases;
    }

    private static String normalizeTier(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    private static List<String> strings(Config config, String key, List<String> fallback) {
        Object value = config.get(key);
        return value instanceof List<?> list
                ? list.stream().filter(String.class::isInstance).map(String.class::cast).toList()
                : fallback;
    }

    private static Config legacyEligibility() {
        Path directory = FMLPaths.CONFIGDIR.get();
        if (directory == null) return Config.inMemory();
        Path path = directory.resolve("CointCoreGTO-Currency.toml");
        if (!Files.isRegularFile(path)) return Config.inMemory();
        // Forge uses these defaults when adding the new eligibility section to an existing installation.
        try (CommentedFileConfig previous = CommentedFileConfig.of(path)) {
            previous.load();
            Object progression = previous.get("exchanger_progression");
            if (progression instanceof Config config) return config;
        } catch (RuntimeException failure) {
            LogManager.getLogger("CointCoreGTO:Polls").warn("Unable to load previous poll eligibility settings", failure);
        }
        return Config.inMemory();
    }
}
