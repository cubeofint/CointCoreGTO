package Crazer.cubeofinterest.cointcoregto.cosmetic;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;

final class GtoChatAppearance {
    private static final String ENDPOINT = "/api/shop/azlink/v1/gto/appearance";
    private static final long REFRESH_NANOS = Duration.ofSeconds(15).toNanos();
    private static final long CACHE_NANOS = Duration.ofSeconds(45).toNanos();
    private static final int BATCH_SIZE = 128;
    private static final Pattern MINECRAFT_COLOR = Pattern.compile("[0-9a-f]");
    private static final Gson JSON = new Gson();
    private static final Logger LOGGER = LogManager.getLogger("CuBe:GTOAppearance");

    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private long nextRefresh;
    private CompletableFuture<Map<UUID, Choices>> pending;
    private boolean reportedFailure;

    void tick(MinecraftServer server) {
        if (!server.isDedicatedServer()) {
            return;
        }

        if (server.getPlayerList().getPlayerCount() == 0) {
            clear();
            return;
        }

        long now = System.nanoTime();
        if (pending != null) {
            if (!pending.isDone()) {
                return;
            }
            try {
                snapshot = new Snapshot(pending.join(), now);
                reportedFailure = false;
            } catch (CompletionException failure) {
                if (!reportedFailure) {
                    Throwable reason = failure.getCause();
                    LOGGER.warn("Could not load GTO chat appearance from Azuriom ({})", reason.getClass().getSimpleName());
                    reportedFailure = true;
                }
            }
            pending = null;
        }
        if (nextRefresh != 0 && now - nextRefresh < 0) {
            return;
        }
        nextRefresh = now + REFRESH_NANOS;

        Site site = Site.fromAzLink();
        if (site == null) {
            return;
        }

        List<UUID> players = server.getPlayerList().getPlayers().stream().map(ServerPlayer::getUUID).toList();
        List<CompletableFuture<Map<UUID, Choices>>> batches = new ArrayList<>();
        for (int start = 0; start < players.size(); start += BATCH_SIZE) {
            batches.add(load(site, players.subList(start, Math.min(start + BATCH_SIZE, players.size()))));
        }
        pending = CompletableFuture.allOf(batches.toArray(CompletableFuture[]::new)).thenApply(unused -> {
            Map<UUID, Choices> result = new HashMap<>();
            for (var batch : batches) {
                result.putAll(batch.join());
            }
            return Map.copyOf(result);
        });
    }

    void clear() {
        pending = null;
        snapshot = Snapshot.EMPTY;
        nextRefresh = 0;
    }

    Choices choices(UUID player) {
        Snapshot current = snapshot;
        if (System.nanoTime() - current.refreshedAt() >= CACHE_NANOS) {
            return Choices.EMPTY;
        }
        return current.selections().getOrDefault(player, Choices.EMPTY);
    }

    private record Snapshot(Map<UUID, Choices> selections, long refreshedAt) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), 0);
    }

    private static CompletableFuture<Map<UUID, Choices>> load(Site site, List<UUID> players) {
        HttpRequest request = HttpRequest.newBuilder(site.url())
                .header("Azuriom-Link-Token", site.key())
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(Map.of("players", players))))
                .build();
        Set<UUID> requested = Set.copyOf(players);
        return WebClient.HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(reply -> {
                    if (reply.statusCode() != 200 || reply.body().length() > 32768) {
                        throw new IllegalStateException("GTO appearance response is unavailable");
                    }
                    return readChoices(reply.body(), requested);
                });
    }

    private static final class WebClient {
        private static final HttpClient HTTP = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    static Map<UUID, Choices> readChoices(String json, Set<UUID> requested) {
        Map<UUID, Choices> result = new HashMap<>();
        for (JsonElement entry : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("colors")) {
            JsonObject row = entry.getAsJsonObject();
            UUID uuid = UUID.fromString(row.get("player_uuid").getAsString());
            if (requested.contains(uuid)) {
                result.put(uuid, new Choices(prefix(row), color(row, "prefix_color"), color(row, "name_color"),
                        color(row, "chat_color")));
            }
        }
        return result;
    }

    private static String prefix(JsonObject row) {
        JsonElement element = row.get("prefix");
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        String value = element.getAsString();
        try {
            CosmeticSelection.validatePrefix(value);
            return CosmeticSelection.isTabLiteral(value) ? value : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String color(JsonObject row, String field) {
        JsonElement element = row.get(field);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return "";
        }
        String value = element.getAsString();
        return MINECRAFT_COLOR.matcher(value).matches() ? value : "";
    }

    record Choices(String customPrefix, String prefixColor, String nameColor, String chatColor) {
        static final Choices EMPTY = new Choices(null, "", "", "");

        Choices forGroups(List<String> groups) {
            if (groups.contains("singularity") || groups.contains("singularity-gto")) {
                return this;
            }
            return groups.contains("fusion") || groups.contains("fusion-gto") ? new Choices(null, "", "", chatColor) : EMPTY;
        }

        CosmeticSelection applyTo(CosmeticSelection local) {
            if (equals(EMPTY)) {
                return local;
            }
            // Null means the website has no preference. The empty string restores the rank label.
            return new CosmeticSelection(customPrefix == null ? local.prefix() : customPrefix,
                    prefixColor.isEmpty() ? local.prefixColor() : prefixColor,
                    nameColor.isEmpty() ? local.nameColor() : nameColor,
                    chatColor.isEmpty() ? local.chatColor() : chatColor);
        }
    }

    private record Site(URI url, String key) {
        static Site fromAzLink() {
            try {
                Class<?> forge = Class.forName("com.azuriom.azlink.forge.AzLinkForgeMod");
                Object mod = forge.getMethod("instance").invoke(null);
                if (mod == null) {
                    return null;
                }
                Object plugin = forge.getMethod("getPlugin").invoke(mod);
                Object config = plugin.getClass().getMethod("getConfig").invoke(plugin);
                if (config == null) {
                    return null;
                }
                String url = (String) config.getClass().getMethod("getSiteUrl").invoke(config);
                String key = (String) config.getClass().getMethod("getSiteKey").invoke(config);
                if (url == null || key == null || key.isBlank() || key.chars().anyMatch(Character::isISOControl)) {
                    return null;
                }
                URI endpoint = URI.create(url.replaceAll("/+$", "") + ENDPOINT);
                String scheme = endpoint.getScheme();
                if (endpoint.getHost() != null && endpoint.getUserInfo() == null && endpoint.getQuery() == null
                        && endpoint.getFragment() == null && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
                    return new Site(endpoint, key);
                }
            } catch (ReflectiveOperationException | IllegalArgumentException | LinkageError unavailable) {
                return null;
            }
            return null;
        }
    }
}
