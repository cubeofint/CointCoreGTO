package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** All player access and conversation state live on the server thread. */
final class HubPrivateChat {
    private static final Set<String> ALIASES = Set.of("msg", "tell", "w", "message");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId MSK = ZoneId.of("Europe/Moscow");
    static final Map<UUID, UUID> last = new HashMap<>();

    // The full server binds its existing mute, history and local PM implementation.
    static class Style {
        boolean allowed(ServerPlayer player, String text) {
            if (!HubChat.excessiveCaps(player, text, 5, 50)) return true;
            error(player, "Слишком много заглавных букв.");
            return false;
        }
        boolean accepts(UUID sender) { return true; }
        String plain(ServerPlayer player, String text) { return text; }
        void local(ServerPlayer from, ServerPlayer to, String text) {
            line(from, "", to.getGameProfile().getName(), true, text);
            line(to, "", from.getGameProfile().getName(), false, text);
            last.put(from.getUUID(), to.getUUID());
            last.put(to.getUUID(), from.getUUID());
            HubPrivateChat chat = HubChat.direct(from.server);
            if (chat != null) chat.logPrivate(from, to, text);
        }
        void line(ServerPlayer viewer, String tag, String name, boolean outgoing, String text) {
            viewer.sendSystemMessage(HubChatLinks.format(clock() + tag + "§d[PM] " + direction(name, outgoing) + text));
        }
    }

    static String clock() { return "§8[" + CLOCK.format(ZonedDateTime.now(MSK)) + " МСК] "; }
    static String direction(String name, boolean outgoing) {
        return outgoing ? "§7Вы -> §d" + name + "§7: §f" : "§d" + name + " §7-> Вы: §f";
    }

    private static Style style = new Style();
    static void bind(Style adapter) { style = adapter; }

    record Contact(String node, UUID uuid, String name) {}
    private record Pending(UUID sender, Contact contact, String text, long deadline) {}
    private final MinecraftServer server;
    private final HubConfig.Settings settings;
    private final HubChatRelay relay;
    final HubChatMonitor monitor;
    private final Map<UUID, Pending> waiting = new HashMap<>();
    // A late receipt must not change /r after a newer conversation has started.
    private final Map<UUID, UUID> pendingReply = new HashMap<>();
    private List<Contact> contacts = List.of();
    private long refreshed;

    HubPrivateChat(MinecraftServer server, HubConfig.Settings settings, HubChatRelay relay) {
        this.server = server;
        this.settings = settings;
        this.relay = relay;
        monitor = new HubChatMonitor(settings, relay::sendDirect);
    }

    static List<Contact> peers(HubRoster roster, HubConfig.Settings settings) {
        Set<String> group = Set.of(settings.hub(), settings.defaultGame(), settings.expert());
        return roster.nodes().stream().filter(n -> group.contains(n.id()) && !n.id().equals(settings.node()))
                .flatMap(n -> n.rows().stream().map(r -> new Contact(n.id(), r.uuid(), r.name()))).toList();
    }

    void update(HubRoster roster) {
        contacts = peers(roster, settings);
        refreshed = System.nanoTime();
        monitor.refresh();
    }

    private List<Contact> current() {
        return System.nanoTime() - refreshed < TimeUnit.SECONDS.toNanos(20) ? contacts : List.of();
    }

    boolean hasContact(String name) {
        for (Contact contact : current()) if (contact.name().equalsIgnoreCase(name)) return true;
        return false;
    }

    static void register(RegisterCommandsEvent event, boolean lobby) {
        event.getDispatcher().register(Commands.literal("pm")
                .requires(s -> s.getEntity() instanceof ServerPlayer && (!lobby || HubChat.direct(s.getServer()) != null))
                .then(Commands.argument("target", EntityArgument.player())
                        .suggests((ctx, builder) -> {
                            ServerPlayer sender = ctx.getSource().getPlayerOrException();
                            List<String> names = new ArrayList<>();
                            for (ServerPlayer other : sender.server.getPlayerList().getPlayers()) {
                                if (other != sender && HubRoster.visible(other)) names.add(other.getGameProfile().getName());
                            }
                            HubPrivateChat chat = HubChat.direct(sender.server);
                            if (chat != null) for (Contact contact : chat.current()) {
                                if (!contact.uuid().equals(sender.getUUID())) names.add(contact.name());
                            }
                            return SharedSuggestionProvider.suggest(names, builder);
                        })
                        .then(Commands.argument("message", StringArgumentType.greedyString()).executes(ctx -> {
                            ServerPlayer sender = ctx.getSource().getPlayerOrException();
                            String text = StringArgumentType.getString(ctx, "message");
                            // Keep selectors and single-server lookups with Brigadier.
                            var nodes = ctx.getNodes();
                            String name = nodes.get(nodes.size() - 2).getRange().get(ctx.getInput());
                            if (HubChat.direct(sender.server) == null || name.startsWith("@")) {
                                return local(sender, EntityArgument.getPlayer(ctx, "target"), text);
                            }
                            return send(sender, name, null, text);
                        }))));
        for (String alias : List.of("r", "reply")) {
            event.getDispatcher().register(Commands.literal(alias)
                    .requires(s -> s.getEntity() instanceof ServerPlayer && (!lobby || HubChat.direct(s.getServer()) != null))
                    .then(Commands.argument("message", StringArgumentType.greedyString()).executes(ctx -> {
                        ServerPlayer sender = ctx.getSource().getPlayerOrException();
                        HubPrivateChat chat = HubChat.direct(sender.server);
                        if (chat != null && chat.pendingReply.containsKey(sender.getUUID())) {
                            return error(sender, "Дождитесь подтверждения доставки или укажите ник через /pm.");
                        }
                        UUID uuid = last.get(sender.getUUID());
                        if (uuid == null) return error(sender, "Некому ответить.");
                        return send(sender, null, uuid, StringArgumentType.getString(ctx, "message"));
                    })));
        }
    }

    // Forge fires this before vanilla resolves a player against the local PlayerList.
    static boolean alias(CommandEvent event) {
        var parsed = event.getParseResults();
        if (!(parsed.getContext().getSource().getEntity() instanceof ServerPlayer sender)
                || HubChat.direct(sender.server) == null) return false;
        String input = parsed.getReader().getString().strip();
        if (input.startsWith("/")) input = input.substring(1);
        String[] parts = input.split("\\s+", 3);
        if (!ALIASES.contains(parts[0].toLowerCase(Locale.ROOT))) return false;
        event.setCanceled(true);
        if (parts.length != 3) error(sender, "Используйте /pm Ник сообщение или /r сообщение.");
        else send(sender, parts[1], null, parts[2]);
        return true;
    }

    private static int local(ServerPlayer sender, ServerPlayer target, String text) {
        if (sender.getUUID().equals(target.getUUID())) return error(sender, "Нельзя написать самому себе.");
        if (!style.allowed(sender, text)) return 0;
        HubPrivateChat chat = HubChat.direct(sender.server);
        if (chat != null) {
            chat.pendingReply.remove(sender.getUUID());
            chat.pendingReply.remove(target.getUUID());
        }
        style.local(sender, target, text);
        return 1;
    }

    void logPrivate(ServerPlayer sender, ServerPlayer target, String text) {
        monitor.message(settings.node(), sender.getGameProfile().getName(), target.getGameProfile().getName(), text);
    }

    private static int send(ServerPlayer sender, String name, UUID reply, String text) {
        if (text.isBlank() || text.length() > 256) return error(sender, "Введите от 1 до 256 символов.");
        var online = sender.server.getPlayerList();
        ServerPlayer target = reply == null ? online.getPlayerByName(name) : online.getPlayer(reply);
        if (target != null) return local(sender, target, text);
        HubPrivateChat chat = HubChat.direct(sender.server);
        if (chat == null) return error(sender, "Игрок уже не в сети.");
        if (!style.allowed(sender, text)) return 0;
        for (Contact contact : chat.current()) {
            if (reply == null ? contact.name().equalsIgnoreCase(name) : contact.uuid().equals(reply)) {
                return chat.submit(sender, contact, style.plain(sender, text));
            }
        }
        return error(sender, "Игрок не найден в общем TAB. Если он только зашёл, повторите через несколько секунд.");
    }

    private int submit(ServerPlayer sender, Contact contact, String text) {
        UUID uuid = sender.getUUID();
        if (uuid.equals(contact.uuid())) return error(sender, "Нельзя написать самому себе.");
        UUID id = UUID.randomUUID();
        var letter = new HubChatRelay.Direct(id, settings.node(), contact.node(), uuid, contact.uuid(),
                sender.getGameProfile().getName(), text, HubChatRelay.Kind.TEXT);
        if (waiting.size() >= 512 || !relay.sendDirect(letter)) {
            return error(sender, "Личное сообщение не отправлено. Связь между серверами недоступна.");
        }
        waiting.put(id, new Pending(uuid, contact, text, System.nanoTime() + TimeUnit.SECONDS.toNanos(10)));
        pendingReply.put(uuid, id);
        return 1;
    }

    void receive(HubChatRelay.Direct letter) {
        if (!settings.node().equals(letter.to())) return;
        if (monitor.receive(letter, System.nanoTime())) return;
        ServerPlayer viewer = server.getPlayerList().getPlayer(letter.target());
        if (letter.kind() == HubChatRelay.Kind.TEXT) {
            boolean delivered = viewer != null && HubRoster.visible(viewer) && style.accepts(letter.sender());
            if (delivered) {
                style.line(viewer, HubChat.label(settings, letter.from()), letter.name(), false, letter.body());
                pendingReply.remove(viewer.getUUID());
                last.put(viewer.getUUID(), letter.sender());
            }
            relay.sendDirect(letter.receipt(delivered));
            if (delivered) monitor.message(letter.from(), letter.name(), viewer.getGameProfile().getName(), letter.body());
            return;
        }
        Pending sent = waiting.get(letter.id());
        if (sent == null || !sent.sender().equals(letter.target()) || !sent.contact().uuid().equals(letter.sender())
                || !sent.contact().node().equals(letter.from())) return;
        waiting.remove(letter.id());
        boolean latest = pendingReply.remove(sent.sender(), letter.id());
        if (viewer == null) return;
        if (letter.kind() == HubChatRelay.Kind.DELIVERED) {
            style.line(viewer, HubChat.label(settings, letter.from()), sent.contact().name(), true, sent.text());
            if (latest) last.put(viewer.getUUID(), letter.sender());
        } else error(viewer, "Сообщение не доставлено. Игрок недоступен на этом сервере.");
    }

    void expire() {
        if (waiting.isEmpty()) return;
        long now = System.nanoTime();
        waiting.entrySet().removeIf(entry -> {
            Pending sent = entry.getValue();
            if (now - sent.deadline() < 0) return false;
            pendingReply.remove(sent.sender(), entry.getKey());
            ServerPlayer sender = server.getPlayerList().getPlayer(sent.sender());
            if (sender != null) error(sender, "Нет подтверждения доставки от сервера игрока " + sent.contact().name() + ".");
            return true;
        });
    }

    private static int error(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal("§c" + message), true);
        return 0;
    }
}
