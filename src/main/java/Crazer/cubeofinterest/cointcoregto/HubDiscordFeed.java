package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Adapt the already moderated shared chat and the public TAB snapshot to Discord. */
final class HubDiscordFeed {
    private static final UUID SYSTEM = new UUID(0, 0);
    static final String RESTARTING = "🔄 **Сервер уходит на плановый рестарт.**";
    static final Online WAITING = new Online("GTO · синхронизация",
            "🟡 **Cube Of Interest** — онлайн: ожидаем данные GTO");
    record Snapshot(HubRoster roster, long capturedAt) {}
    record Online(String presence, String message) {}
    record Post(String username, String body, String playerName) {}

    private HubDiscordFeed() {}

    static boolean separateLogChannel(String id, String global, String online) {
        if (id == null || !id.matches("[1-9][0-9]{14,19}") || global == null) return false;
        try {
            long log = Long.parseUnsignedLong(id);
            return log != Long.parseUnsignedLong(global)
                    && (online == null || online.isBlank() || log != Long.parseUnsignedLong(online));
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    static Online online(Snapshot snapshot, long now, String normal, String expert, String hub) {
        if (snapshot == null || now < snapshot.capturedAt || now - snapshot.capturedAt >= HubStore.LEASE_MS) return WAITING;
        List<String> lines = new ArrayList<>();
        List<HubRoster.Node> nodes = snapshot.roster.nodes();
        int online = 0, slots = 0;
        for (String id : List.of(normal, expert, hub)) {
            String name = id.equals(normal) ? "Normal" : id.equals(expert) ? "Expert" : "Хаб";
            HubRoster.Node node = nodes.stream().filter(n -> id.equals(n.id())).findFirst().orElse(null);
            if (node == null) {
                if (id.equals(hub)) return WAITING;
                lines.add("⚪ **" + name + "** · нет связи");
            } else {
                int count = node.rows().size();
                online += count;
                slots += node.slots();
                lines.add("🟢 **" + name + "** · " + count + "/" + node.slots());
            }
        }
        String counts = online + "/" + slots;
        StringBuilder text = new StringBuilder("🟢 **Cube Of Interest** — онлайн: **" + counts
                + "**\n\n" + String.join("\n", lines));
        if (online == 0) text.append("\n\nИгроков онлайн нет.");
        int left = online;
        for (String id : List.of(normal, expert, hub)) {
            for (HubRoster.Node node : nodes) {
                if (!node.id().equals(id) || node.rows().isEmpty()) continue;
                String label = id.equals(hub) ? "Хаб" : id.equals(normal) ? "Normal" : "Expert";
                text.append("\n\n**").append(label).append("**\n");
                boolean first = true;
                for (HubRoster.Row row : node.rows()) {
                    String name = row.name().replace("@", "@\u200B").replace("_", "\\_");
                    if (text.length() + name.length() > 1880) {
                        text.append("\n…и ещё ").append(left);
                        return new Online("Онлайн [" + counts + "]", text.toString());
                    }
                    if (!first) text.append(", ");
                    text.append(name);
                    left--;
                    first = false;
                }
            }
        }
        return new Online("Онлайн [" + counts + "]", text.toString());
    }

    static HubChatRelay.Message inbound(String author, String message, String reply) {
        String target = reply != null && reply.matches("[a-zA-Z0-9_]{1,16}") ? " §7→ §e" + reply : "";
        String plain = "§9[D] §f" + clean(author) + target + "§7: §f" + clean(message);
        return new HubChatRelay.Message(HubChatRelay.Channel.GLOBAL, SYSTEM, plain, null);
    }

    static String serverStatus(boolean started) {
        return started ? "**Сервер включился!**" : "**Сервер выключился.**";
    }

    static String restartWarning(String time) {
        return "⚠ Рестарт сервера через **" + time + "**!";
    }

    static HubChatRelay.Message announcement(String prefix, String text) {
        String plain = clean((prefix + text).replaceAll("§.", ""));
        return new HubChatRelay.Message(HubChatRelay.Channel.ANNOUNCE, SYSTEM, plain, null);
    }

    static HubChatRelay.Message eraAnnouncement(String prefix, String text) {
        return new HubChatRelay.Message(HubChatRelay.Channel.ERA, SYSTEM, prefix + text, null);
    }

    private static String clean(String value) {
        return value.replace("§", "").replaceAll("[\\p{Cntrl}\\u2028\\u2029]+", " ")
                .replace("@everyone", "@\u200Beveryone").replace("@here", "@\u200Bhere").trim();
    }

    // Consume the same public line that both game nodes already send to the lobby.
    // Never use component JSON (may contain item NBT), trade ads or the PM inbox.
    static Post outbound(HubChatRelay.Message line) {
        if (line.channel() != HubChatRelay.Channel.GLOBAL || SYSTEM.equals(line.sender())) return null;
        String raw = line.plain();
        int split = raw.indexOf("§7: ");
        if (split <= 0) return null;
        String username = raw.substring(0, split).replaceAll("§.", "").trim().replaceAll("\\s+", " ");
        String name = username.substring(username.lastIndexOf(' ') + 1);
        String body = raw.substring(split + 4).replaceAll("§.", "").strip();
        if (username.isBlank() || body.isBlank()) return null;
        return new Post(username, body, name.matches("[a-zA-Z0-9_]{1,16}") ? name : "");
    }
}
