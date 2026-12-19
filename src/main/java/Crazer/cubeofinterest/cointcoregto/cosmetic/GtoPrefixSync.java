package Crazer.cubeofinterest.cointcoregto.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Connects the site's existing per-server selection queue to this world's LuckPerms tiers. */
final class GtoPrefixSync {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:QuestPrefixes");
    private static final String CONFIG = "config/cointcoregto-prefix-mode.txt";
    private static final long POLL_INTERVAL = TimeUnit.SECONDS.toNanos(6);
    private static final long REPORT_INTERVAL = TimeUnit.SECONDS.toNanos(30);
    private static final long CATALOG_INTERVAL = TimeUnit.MINUTES.toNanos(5);

    private final MinecraftServer server;
    private final String mode;
    private final Bridge bridge;
    private volatile boolean closed;
    private long nextPoll;
    private long nextReport;
    private long nextCatalog;
    private CompletableFuture<Void> pending;
    private boolean reportedFailure;

    private GtoPrefixSync(MinecraftServer server, String mode, Bridge bridge) {
        this.server = server;
        this.mode = mode;
        this.bridge = bridge;
    }

    static GtoPrefixSync start(MinecraftServer server) {
        if (!server.isDedicatedServer()) return null;
        var path = server.getServerDirectory().toPath().resolve(CONFIG);
        if (!Files.isRegularFile(path)) return null;
        try {
            String mode = Files.readString(path, StandardCharsets.UTF_8).trim();
            if (!mode.equals("normal") && !mode.equals("expert")) {
                LOG.warn("Expected normal or expert in {}", CONFIG);
                return null;
            }
            LuckPermsProvider.get();
            GtoPrefixSync sync = new GtoPrefixSync(server, mode, new Bridge());
            LOG.info("Quest prefix sync enabled for GTO {}", mode);
            return sync;
        } catch (IOException | ReflectiveOperationException | IllegalStateException | LinkageError error) {
            LOG.warn("Quest prefix sync could not start ({})", error.getClass().getSimpleName());
            return null;
        }
    }

    void stop() {
        closed = true;
    }

    String format(ServerPlayer player, String original) {
        try {
            LuckPerms lp = LuckPermsProvider.get();
            var adapter = lp.getPlayerAdapter(ServerPlayer.class);
            User user = adapter.getUser(player);
            if (user == null || user.getNodes(NodeType.META).stream()
                    .noneMatch(node -> node.getMetaKey().equals(GtoQuestRanks.metaKey(mode)))) return original;
            var ranks = GtoQuestRanks.available(lp, user, adapter.getQueryOptions(player));
            return GtoQuestRanks.display(original, GtoQuestRanks.selected(user, mode, ranks), ranks);
        } catch (IllegalStateException | IllegalArgumentException | LinkageError unavailable) {
            return original;
        }
    }

    void tick() {
        if (closed) return;
        long now = System.nanoTime();
        if (pending != null) {
            if (!pending.isDone()) return;
            if (pending.isCompletedExceptionally()) {
                if (!reportedFailure) {
                    LOG.warn("Quest prefix sync for GTO {} failed. Will retry.", mode);
                    reportedFailure = true;
                }
                nextReport = now;
                nextCatalog = now;
            } else {
                reportedFailure = false;
            }
            pending = null;
        }
        if (nextPoll != 0 && now - nextPoll < 0) return;
        nextPoll = now + POLL_INTERVAL;

        LuckPerms lp;
        try {
            lp = LuckPermsProvider.get();
        } catch (IllegalStateException unavailable) {
            return;
        }
        pending = CompletableFuture.completedFuture(null);
        if (nextCatalog == 0 || now - nextCatalog >= 0) {
            nextCatalog = now + CATALOG_INTERVAL;
            var catalog = GtoQuestRanks.catalog(lp);
            if (!catalog.isEmpty()) {
                String body = catalog(catalog);
                pending = bridge.call(bridge.catalog, body).thenAccept(reply -> {});
            }
        }
        if (nextReport == 0 || now - nextReport >= 0) {
            nextReport = now + REPORT_INTERVAL;
            var adapter = lp.getPlayerAdapter(ServerPlayer.class);
            JsonArray players = new JsonArray();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                User user = lp.getUserManager().getUser(player.getUUID());
                if (user == null) continue;
                var ranks = GtoQuestRanks.available(lp, user, adapter.getQueryOptions(player));
                JsonObject row = new JsonObject();
                row.addProperty("uuid", player.getUUID().toString());
                row.addProperty("name", player.getGameProfile().getName());
                row.addProperty("selected", GtoQuestRanks.selected(user, mode, ranks));
                JsonArray options = new JsonArray();
                for (GtoQuestRanks.Rank rank : ranks) options.add(rankJson(rank));
                row.add("available", options);
                players.add(row);
                if (players.size() == 100) {
                    queueReport(players);
                    players = new JsonArray();
                }
            }
            if (!players.isEmpty()) queueReport(players);
        }
        pending = pending.thenCompose(unused -> poll(lp));
    }

    private void queueReport(JsonArray players) {
        JsonObject report = new JsonObject();
        report.add("players", players);
        pending = pending.thenCompose(unused -> bridge.call(bridge.report, report.toString())).thenAccept(reply -> {});
    }

    private CompletableFuture<Void> poll(LuckPerms lp) {
        if (closed) return CompletableFuture.completedFuture(null);
        return bridge.call(bridge.operations, 20).thenCompose(json -> {
            JsonArray operations = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("operations");
            CompletableFuture<Void> result = CompletableFuture.completedFuture(null);
            for (JsonElement item : operations) {
                JsonObject op = item.getAsJsonObject();
                if ("prefix_select".equals(string(op.get("type")))) {
                    result = result.thenCompose(unused -> apply(lp, op));
                }
            }
            return result;
        });
    }

    private CompletableFuture<Void> apply(LuckPerms lp, JsonObject op) {
        if (closed) return CompletableFuture.completedFuture(null);
        String id = string(op.get("op_id"));
        if (id == null) return CompletableFuture.completedFuture(null);
        String uuid = string(op.get("uuid"));
        JsonElement groupValue = op.get("group");
        String group = string(groupValue);
        UUID player;
        try {
            player = UUID.fromString(uuid == null ? "" : uuid);
        } catch (IllegalArgumentException malformed) {
            return ack(id, "rejected", "malformed_operation", null);
        }
        if (groupValue == null || (!groupValue.isJsonNull() && (group == null || group.isBlank()))) {
            return ack(id, "rejected", "malformed_operation", null);
        }

        // Recheck the player's actual LuckPerms groups when the request is applied.
        AtomicReference<String> selected = new AtomicReference<>();
        AtomicReference<String> reason = new AtomicReference<>();
        return lp.getUserManager().modifyUser(player, user -> {
            if (closed) return;
            var ranks = GtoQuestRanks.available(lp, user, user.getQueryOptions());
            if (group != null && ranks.stream().noneMatch(rank -> rank.group().equals(group))) {
                reason.set("prefix_not_available");
                selected.set(GtoQuestRanks.selected(user, mode, ranks));
                return;
            }
            GtoQuestRanks.select(user, mode, group);
            selected.set(group);
        }).thenCompose(unused -> closed ? CompletableFuture.completedFuture(null)
                : ack(id, reason.get() == null ? "applied" : "rejected", reason.get(), selected.get()));
    }

    private CompletableFuture<Void> ack(String id, String status, String reason, String selected) {
        return bridge.call(bridge.ack, id, status, reason, selected).thenAccept(reply -> {});
    }

    private static String catalog(List<GtoQuestRanks.Rank> ranks) {
        JsonArray groups = new JsonArray();
        for (var rank : ranks) groups.add(rankJson(rank));
        JsonObject body = new JsonObject();
        body.addProperty("schema", 1);
        body.addProperty("hash", hash(groups.toString()));
        body.addProperty("full", false);
        body.add("groups", groups);
        return body.toString();
    }

    private static JsonObject rankJson(GtoQuestRanks.Rank rank) {
        JsonObject option = new JsonObject();
        option.addProperty("group", rank.group());
        option.addProperty("prefix_raw", rank.prefix());
        option.addProperty("priority", rank.priority());
        option.addProperty("track_index", rank.trackIndex());
        option.addProperty("category", "quest");
        return option;
    }

    private static String hash(String data) {
        try {
            var bytes = MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }

    private static final class Bridge {
        private final Method catalog;
        private final Method report;
        private final Method operations;
        private final Method ack;

        Bridge() throws ReflectiveOperationException {
            Class<?> type = Class.forName("com.azuriom.azlink.common.prefixes.PrefixBridge");
            catalog = type.getMethod("reportPrefixCatalog", String.class);
            report = type.getMethod("reportPrefixes", String.class);
            operations = type.getMethod("fetchPrefixOperations", int.class);
            ack = type.getMethod("ackPrefix", String.class, String.class, String.class, String.class);
        }

        @SuppressWarnings("unchecked")
        CompletableFuture<String> call(Method method, Object... args) {
            try {
                return (CompletableFuture<String>) method.invoke(null, args);
            } catch (ReflectiveOperationException | RuntimeException error) {
                return CompletableFuture.failedFuture(error);
            }
        }
    }
}
