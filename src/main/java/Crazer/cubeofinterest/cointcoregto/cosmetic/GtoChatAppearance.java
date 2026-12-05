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

    private Map<UUID, Colors> selections = Map.of();
    private long refreshedAt;
    private long nextRefresh;
    private CompletableFuture<Map<UUID, Colors>> pending;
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
                selections = pending.join();
                refreshedAt = now;
                reportedFailure = false;
            } catch (CompletionException failure) {
                if (!reportedFailure) {
                    Throwable reason = failure.getCause();
                    LOGGER.warn("Could not load GTO chat colors from Azuriom ({})", reason.getClass().getSimpleName());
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
        List<CompletableFuture<Map<UUID, Colors>>> batches = new ArrayList<>();
        for (int start = 0; start < players.size(); start += BATCH_SIZE) {
            batches.add(load(site, players.subList(start, Math.min(start + BATCH_SIZE, players.size()))));
        }
        pending = CompletableFuture.allOf(batches.toArray(CompletableFuture[]::new)).thenApply(unused -> {
            Map<UUID, Colors> result = new HashMap<>();
            for (var batch : batches) {
                result.putAll(batch.join());
            }
            return Map.copyOf(result);
        });
    }

    void clear() {
        pending = null;
        selections = Map.of();
        nextRefresh = 0;
        refreshedAt = 0;
    }

    Colors colors(UUID player) {
        if (System.nanoTime() - refreshedAt >= CACHE_NANOS) {
            return Colors.EMPTY;
        }
        return selections.getOrDefault(player, Colors.EMPTY);
    }

    private static CompletableFuture<Map<UUID, Colors>> load(Site site, List<UUID> players) {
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
                    return readColors(reply.body(), requested);
                });
    }

    private static final class WebClient {
        private static final HttpClient HTTP = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    static Map<UUID, Colors> readColors(String json, Set<UUID> requested) {
        Map<UUID, Colors> result = new HashMap<>();
        for (JsonElement entry : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("colors")) {
            JsonObject row = entry.getAsJsonObject();
            UUID uuid = UUID.fromString(row.get("player_uuid").getAsString());
            if (requested.contains(uuid)) {
                result.put(uuid, new Colors(color(row, "prefix_color"), color(row, "name_color"), color(row, "chat_color")));
            }
        }
        return result;
    }

    private static String color(JsonObject row, String field) {
        JsonElement element = row.get(field);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return "";
        }
        String value = element.getAsString();
        return MINECRAFT_COLOR.matcher(value).matches() ? value : "";
    }

    record Colors(String prefix, String name, String chat) {
        static final Colors EMPTY = new Colors("", "", "");

        Colors forGroups(List<String> groups) {
            if (groups.contains("singularity") || groups.contains("singularity-gto")) {
                return this;
            }
            return groups.contains("fusion") || groups.contains("fusion-gto") ? new Colors("", "", chat) : EMPTY;
        }

        CosmeticSelection applyTo(CosmeticSelection local) {
            if (equals(EMPTY)) {
                return local;
            }
            return new CosmeticSelection(local.prefix(),
                    prefix.isEmpty() ? local.prefixColor() : prefix,
                    name.isEmpty() ? local.nameColor() : name,
                    chat.isEmpty() ? local.chatColor() : chat);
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
