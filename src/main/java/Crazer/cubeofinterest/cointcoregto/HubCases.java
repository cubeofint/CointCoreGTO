package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** Only the two game nodes own inventories. The AzLink authority relays both reports. */
final class HubCases {
    static final String ENDPOINT = "/api/shop/azlink/v1/gto/cases";
    static final Gson JSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:Cases");
    // Same alphabet as Coint_UI import, and the 32-character delivery column on the site.
    private static final Pattern CASE_ID = Pattern.compile("[a-z0-9_-]{2,32}");
    private static final Pattern ART = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Pattern ITEM = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final String ROOT = "coint_ui_cases";
    private static final String RECEIPTS = "site_receipts";
    private static final int LIMIT = 256;

    record Drop(String item, int min, int max, int weight) {
        boolean valid() {
            return item != null && item.length() <= 150 && ITEM.matcher(item).matches()
                    && weight > 0 && min > 0 && max >= min && max <= 1_000_000;
        }
    }

    private record Definition(String id, String name, String grade, String image, boolean hidden, List<Drop> pool) {}
    private record Catalog(List<Definition> cases) {}
    record Card(String name, String grade, String image, boolean hidden, boolean empty) {}
    record Report(Map<String, List<Drop>> catalog, List<UUID> players, List<UUID> saved,
                  Map<String, Card> definitions) {}
    record Exchange(Map<String, Report> modes, Reply reply) {}
    record Order(UUID ticket, UUID player, String mode, String type, int quantity) {
        Order {
            if (ticket == null || player == null || !("normal".equals(mode) || "expert".equals(mode))
                    || type == null || !CASE_ID.matcher(type).matches() || quantity < 1 || quantity > 64) {
                throw new IllegalArgumentException("Invalid case delivery");
            }
        }
    }
    record Reply(List<Order> orders, List<UUID> confirmed) {
        Reply {
            orders = List.copyOf(orders);
            confirmed = List.copyOf(confirmed);
            if (orders.size() > LIMIT || confirmed.size() > LIMIT * 2) {
                throw new IllegalArgumentException("Oversized case reply");
            }
        }
    }

    final String mode;
    private final Map<UUID, Set<UUID>> pending = new HashMap<>();
    private final Set<UUID> saved = new LinkedHashSet<>();
    private Map<String, List<Drop>> current = Map.of();
    private long nextWarning;
    private Method catalog, count, add, sync;

    HubCases(String mode) {
        this.mode = mode;
    }

    // Rebuild from the complete live Coint_UI catalog, including cards created before installation.
    // Do not export arbitrary NBT or accept a texture path from the server.
    static Report snapshot(String source, List<UUID> players, List<UUID> saved) {
        Map<String, List<Drop>> result = new LinkedHashMap<>();
        Map<String, Card> cards = new LinkedHashMap<>();
        for (Definition def : JSON.fromJson(source, Catalog.class).cases()) {
            if (def == null || def.id() == null || !CASE_ID.matcher(def.id()).matches()
                    || cards.containsKey(def.id())) continue;
            String name = def.name() == null ? "" : def.name().strip();
            if (name.isBlank() || name.codePointCount(0, name.length()) > 120) name = def.id();
            String grade = def.grade() != null && CASE_ID.matcher(def.grade()).matches() ? def.grade() : "common";
            String image = def.image() == null ? "" : def.image().strip();
            if (image.endsWith(".png")) image = image.substring(0, image.length() - 4);
            if (!ART.matcher(image).matches()) image = "auto";
            boolean empty = def.pool() == null || def.pool().isEmpty();
            cards.put(def.id(), new Card(name, grade, image, def.hidden(), empty));
            if (!empty && def.pool().size() <= 128
                    && def.pool().stream().allMatch(drop -> drop != null && drop.valid())) {
                result.put(def.id(), List.copyOf(def.pool()));
            }
        }
        return new Report(result, players, saved, cards);
    }

    Report report(MinecraftServer server) throws ReflectiveOperationException {
        if (catalog == null) {
            Class<?> inventory = Class.forName("com.coint.ui.cases.CaseInventory");
            count = inventory.getMethod("count", Player.class, String.class);
            add = inventory.getMethod("add", Player.class, String.class, int.class);
            sync = Class.forName("com.coint.ui.network.CaseNetwork").getMethod("sync", ServerPlayer.class);
            catalog = Class.forName("com.coint.ui.cases.CaseCatalog").getMethod("toJson");
        }
        Report report = snapshot((String) catalog.invoke(null), server.getPlayerList().getPlayers().stream()
                .map(Player::getUUID).limit(512).toList(), saved.stream().limit(LIMIT).toList());
        current = report.catalog();
        return report;
    }

    static CompletableFuture<Reply> request(HubAzLinkSite site, Map<String, Report> modes) {
        HttpRequest request = HttpRequest.newBuilder(site.url())
                .header("Azuriom-Link-Token", site.key()).header("Accept", "application/json")
                .header("Content-Type", "application/json").timeout(Duration.ofSeconds(6))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(Map.of("modes", modes)))).build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() == 404) return null;
            if (response.statusCode() != 200 || response.body().length() > 131_072) {
                throw new java.util.concurrent.CompletionException(new IOException("Azuriom cases HTTP " + response.statusCode()));
            }
            return JSON.fromJson(response.body(), Reply.class);
        });
    }

    void receive(MinecraftServer server, Reply reply) {
        if (reply == null) return;
        saved.removeAll(reply.confirmed());
        // A syntactically valid ticket is still accepted only for a local case with a valid pool.
        for (Order order : reply.orders()) {
            if (!mode.equals(order.mode()) || !current.containsKey(order.type()) || saved.contains(order.ticket())) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(order.player());
            if (player == null || !player.isAlive() || !player.connection.connection.isConnected()
                    || ClusterTransferGuard.isLocked(player)) continue;
            try {
                deliver(player, order);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                warn(failure);
            }
        }
    }

    // CaseInventory.copy carries the whole case compound through respawns. Saving the
    // ticket beside the count also covers a crash between the player save and the POST.
    private void deliver(ServerPlayer player, Order order) throws ReflectiveOperationException {
        CompoundTag data = player.getPersistentData();
        String id = order.ticket().toString();
        if (!data.getCompound(ROOT).getCompound(RECEIPTS).getBoolean(id)) {
            int before = (int) count.invoke(null, player, order.type());
            int expected = Math.addExact(before, order.quantity());
            CompoundTag previous = data.getCompound(ROOT).copy();
            try {
                add.invoke(null, player, order.type(), order.quantity());
                CompoundTag root = data.getCompound(ROOT);
                if (root.getCompound("counts").getInt(order.type()) != expected) {
                    throw new IllegalStateException("Unexpected Coint_UI inventory format");
                }
                CompoundTag receipts = root.getCompound(RECEIPTS);
                receipts.putBoolean(id, true);
                root.put(RECEIPTS, receipts);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                data.put(ROOT, previous);
                throw error;
            }
            LOG.info("Delivered {} x{} on {} for order {}", order.type(), order.quantity(), mode, order.ticket());
        }
        Set<UUID> received = pending.computeIfAbsent(order.player(), ignored -> new LinkedHashSet<>());
        if (!received.contains(order.ticket())) {
            sync.invoke(null, player);
            received.add(order.ticket());
        }
    }

    void saved(ServerPlayer player) {
        Set<UUID> tickets = pending.remove(player.getUUID());
        if (tickets == null) return;
        CompoundTag receipts = player.getPersistentData().getCompound(ROOT).getCompound(RECEIPTS);
        for (UUID ticket : tickets) {
            if (receipts.getBoolean(ticket.toString())) saved.add(ticket);
        }
    }

    void warn(Throwable failure) {
        long now = System.currentTimeMillis();
        if (now < nextWarning) return;
        nextWarning = now + 60_000;
        LOG.warn("Cannot synchronize GTO cases on {}", mode, failure);
    }
}
