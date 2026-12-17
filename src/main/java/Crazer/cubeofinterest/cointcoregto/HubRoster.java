package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Immutable snapshots only. No player or permission lookups on the SQL worker. */
public record HubRoster(List<Node> nodes, HubArrival arrival) {
    public HubRoster(List<Node> nodes) { this(nodes, null); }
    private static final Gson JSON = new Gson();
    private static final List<String> STAFF = List.of("curator", "admin", "headmoderator",
            "moderator", "helper", "trainee", "events", "media");
    private static final List<String> DONOR = List.of("singularity", "fusion", "quantum",
            "plutonium", "uranium", "thorium");
    private static final List<String> TIERS = List.of("sg", "max", "opv", "uxv", "uiv", "uev",
            "uhv", "uv", "zpm", "luv", "iv", "ev", "hv", "mv", "lv", "ulv", "steam", "stone");

    private static int first(List<String> ranks, Set<String> groups) {
        for (int i = 0; i < ranks.size(); i++) if (groups.contains(ranks.get(i))) return i;
        return ranks.size();
    }

    static int order(Set<String> groups, boolean events) {
        int staff = first(STAFF, groups);
        if (events) staff = Math.min(staff, STAFF.indexOf("events"));
        return (staff * (DONOR.size() + 1) + first(DONOR, groups)) * (TIERS.size() + 1) + first(TIERS, groups);
    }
    public record Row(UUID uuid, String name, String display, int order, int ping) {}
    public record Node(String id, String label, boolean lobby, int slots, List<Row> rows) {}

    static boolean visible(ServerPlayer player) {
        if (player.getTags().contains("cointcoregto_hide_online") || player.getTags().contains("cointcoregto_hidden"))
            return false;
        if (ModList.get().isLoaded("vmod")) {
            try {
                if (Boolean.TRUE.equals(Class.forName("redstonedubstep.mods.vanishmod.VanishUtil")
                        .getMethod("isVanished", Player.class).invoke(null, player))) return false;
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return false;
            }
        }
        return !ModList.get().isLoaded("ftbessentials") || !CointCoreGTO.isFtbEssentialsVanished(player);
    }

    static Node capture(HubConfig.Settings settings, int slots, List<ServerPlayer> players) {
        List<Row> rows = new ArrayList<>();
        for (ServerPlayer player : players) {
            if (!visible(player)) continue;
            String name = player.getGameProfile().getName();
            boolean events = HubService.hasEvents(player);
            Set<String> groups = settings.lobby() ? Set.of() : CointCoreGTO.tabGroups(player);
            String display = settings.lobby() ? name : CointCoreGTO.chatIdentity(player);
            if (events && !display.contains("[Ивенты]")) display = "§9[Ивенты] §r" + display;
            if (display.length() > 128 || display.contains("\n")) display = name;
            rows.add(new Row(player.getUUID(), name, display, order(groups, events), player.latency));
        }
        return new Node(settings.node(), settings.name(), settings.lobby(), slots, List.copyOf(rows));
    }

    static String json(Node node) { return JSON.toJson(node); }
    static Node parse(String text) { return JSON.fromJson(text, Node.class); }

    // Newest lease first. During a transfer only the latest copy of a player is shown.
    static HubRoster merge(List<Node> newest) {
        Set<UUID> seen = new HashSet<>();
        Set<String> names = new HashSet<>();
        List<Node> nodes = new ArrayList<>();
        for (Node node : newest) {
            var rows = node.rows.stream()
                    .filter(r -> seen.add(r.uuid) && names.add(r.name.toLowerCase(Locale.ROOT)))
                    .sorted(Comparator.comparingInt(Row::order).thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER))
                    .toList();
            nodes.add(new Node(node.id, node.label, node.lobby, node.slots, rows));
        }
        return new HubRoster(List.copyOf(nodes));
    }

    // The title screen uses the very same visible, de-duplicated rows as TAB.
    record MenuSnapshot(int online, int slots, long capturedAt) {
        String marker(long now) {
            if (slots <= 0 || now < capturedAt || now - capturedAt >= HubStore.LEASE_MS) return null;
            return "coint:gto:1:" + online + ":" + slots;
        }
    }

    MenuSnapshot menuSnapshot(long now) {
        int online = 0, slots = 0;
        boolean hasHub = false;
        for (Node node : nodes) {
            online += node.rows.size();
            slots += node.slots;
            hasHub |= node.lobby;
        }
        return hasHub ? new MenuSnapshot(online, slots, now) : null;
    }

    public List<Node> ordered(String home) {
        return nodes.stream().sorted(Comparator.comparingInt((Node n) -> n.lobby ? 2 : n.id.equalsIgnoreCase(home) ? 0 : 1)
                .thenComparing(Node::id)).toList();
    }

    static void encode(HubRoster roster, FriendlyByteBuf buf) { buf.writeUtf(JSON.toJson(roster), 262144); }
    static HubRoster decode(FriendlyByteBuf buf) { return JSON.fromJson(buf.readUtf(262144), HubRoster.class); }
}
