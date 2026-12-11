package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

final class HubRewardAccess {
    static final String ENDPOINT = "/api/shop/azlink/v1/gto/rewards";
    private static final Gson JSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,64}");
    private static final int PAGE_SIZE = 512;
    private static final int MAX_PAGES = 128;
    private static final int MAX_PAYLOAD_LENGTH = 16_000_000;

    private HubRewardAccess() {}

    record Grant(UUID uuid, String key, @SerializedName("expires_ms") long expiresMs) {
        Grant {
            if (uuid == null || key == null || expiresMs < 0 || !validKey(key) || (key.startsWith("b:") && expiresMs == 0)) {
                throw new IllegalArgumentException("Invalid Azuriom reward grant");
            }
        }
    }

    record Payload(Map<String, HubWardrobe.Choice> choices, List<Grant> grants) {
        Payload {
            choices = Map.copyOf(choices);
            grants = List.copyOf(grants);
            if (choices.size() > HubWardrobe.MAX_OPTIONS || grants.size() > MAX_PAGES * PAGE_SIZE
                    || choices.keySet().stream().anyMatch(id -> !ID.matcher(id).matches())) {
                throw new IllegalArgumentException("Invalid Azuriom reward snapshot");
            }
        }
    }

    record Snapshot(String revision, Map<String, HubWardrobe.Choice> choices, Map<UUID, Map<String, Long>> grants) {
        static final Snapshot EMPTY = new Snapshot("", Map.of(), Map.of());

        static Snapshot decode(String revision, String encoded) {
            if (encoded == null || encoded.length() > MAX_PAYLOAD_LENGTH) {
                throw new IllegalArgumentException("Invalid Azuriom reward snapshot size");
            }
            Payload payload = JSON.fromJson(encoded, Payload.class);
            Map<UUID, Map<String, Long>> players = new HashMap<>();
            for (Grant grant : payload.grants()) {
                long expiry = grant.expiresMs() == 0 ? Long.MAX_VALUE : grant.expiresMs();
                players.computeIfAbsent(grant.uuid(), ignored -> new HashMap<>()).merge(grant.key(), expiry, Math::max);
            }
            players.replaceAll((uuid, access) -> Map.copyOf(access));
            return new Snapshot(revision, payload.choices(), Map.copyOf(players));
        }

        boolean has(UUID player, String key, long now) {
            Map<String, Long> rights = grants.get(player);
            return rights != null && rights.getOrDefault(key, 0L) > now;
        }

        Map<String, HubWardrobe.Choice> cosmetics(UUID player, long now) {
            Map<String, Long> rights = grants.get(player);
            if (rights == null) return Map.of();
            Map<String, HubWardrobe.Choice> available = new HashMap<>();
            rights.forEach((key, expiry) -> {
                if (expiry > now && key.startsWith("c:")) {
                    String id = key.substring(2);
                    HubWardrobe.Choice choice = choices.get(id);
                    if (choice != null) available.put(id, choice);
                }
            });
            return available;
        }
    }

    static CompletableFuture<String> fetch(HubAzLinkSite site, Map<String, HubWardrobe.Choice> choices,
                                           boolean battlepass, boolean announce) {
        Map<String, Object> catalog = Map.of("cosmetics", choices.keySet().stream().sorted().toList(), "battlepass", battlepass);
        return page(site, announce ? catalog : null, 0, 0, new ArrayList<>())
                .thenApply(grants -> grants == null ? null : JSON.toJson(new Payload(choices, grants)));
    }

    private static CompletableFuture<List<Grant>> page(HubAzLinkSite site, Map<String, Object> catalog,
                                                        long after, int index, List<Grant> grants) {
        Map<String, Object> body = catalog == null ? Map.of("after", after) : Map.of("after", after, "catalog", catalog);
        HttpRequest request = HttpRequest.newBuilder(site.url())
                .header("Azuriom-Link-Token", site.key())
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(body))).build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenCompose(response -> {
            if (response.statusCode() == 404 && index == 0) return CompletableFuture.completedFuture(null);
            if (response.statusCode() != 200 || response.body().length() > 262_144) {
                return CompletableFuture.failedFuture(new IOException("Azuriom rewards HTTP " + response.statusCode()));
            }
            JsonObject data = JsonParser.parseString(response.body()).getAsJsonObject();
            var chunk = data.getAsJsonArray("grants");
            if (chunk.size() > PAGE_SIZE) throw new IllegalArgumentException("Too many Azuriom grants in one page");
            for (JsonElement element : chunk) {
                grants.add(JSON.fromJson(element, Grant.class));
            }
            JsonElement next = data.get("next");
            if (next.isJsonNull()) return CompletableFuture.completedFuture(grants);
            if (index + 1 >= MAX_PAGES || next.getAsLong() <= after || chunk.size() != PAGE_SIZE) {
                throw new IllegalArgumentException("Invalid Azuriom rewards cursor");
            }
            return page(site, null, next.getAsLong(), index + 1, grants);
        });
    }

    static boolean hasBattlepass() {
        try {
            Class.forName("com.coint.ui.data.BpData").getMethod("isPremium", Player.class);
            Class.forName("com.coint.ui.network.BpNetwork").getMethod("sync", ServerPlayer.class);
            return true;
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }

    static void syncBattlepass(ServerPlayer player) throws ReflectiveOperationException {
        Class.forName("com.coint.ui.network.BpNetwork").getMethod("sync", ServerPlayer.class).invoke(null, player);
    }

    private static boolean validKey(String key) {
        return key.equals("b:normal") || key.equals("b:expert")
                || (key.startsWith("c:") && ID.matcher(key.substring(2)).matches());
    }
}
