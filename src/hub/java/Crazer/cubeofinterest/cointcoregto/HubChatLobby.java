package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lobby-only adapter for the chat buttons already shipped with the two clients. */
public final class HubChatLobby {
    private enum View {
        ALL("Все"), LOCAL("Локальный"), GLOBAL("Глобальный"), TRADE("Торговый"), PM("Личные сообщения");

        final String title;
        View(String title) { this.title = title; }
    }

    private final Map<UUID, View> views = new HashMap<>();
    private final Map<UUID, Long> nextTrade = new HashMap<>();

    private static boolean active(MinecraftServer server) {
        return HubService.isLobby(server) && !HubChat.prefix(server).isEmpty();
    }

    @SubscribeEvent
    public void commands(RegisterCommandsEvent event) {
        var chat = Commands.literal("chat")
                .requires(source -> source.getEntity() instanceof ServerPlayer && active(source.getServer()))
                .executes(ctx -> {
                    ctx.getSource().getPlayerOrException().sendSystemMessage(Component.literal(
                            "§6! §fГлобальный   §b$ §fТорговый   §7Без префикса в режиме «Все» — только хаб."));
                    return 1;
                });
        Map.of("all", View.ALL, "global", View.GLOBAL, "g", View.GLOBAL, "trade", View.TRADE,
                "t", View.TRADE, "local", View.LOCAL, "l", View.LOCAL, "pm", View.PM).forEach((alias, view) ->
                chat.then(Commands.literal(alias).executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    views.put(player.getUUID(), view);
                    player.displayClientMessage(Component.literal("§7Чат · §f" + view.title), true);
                    return 1;
                })));
        event.getDispatcher().register(chat);
        register(event, View.GLOBAL, "g", "global");
        register(event, View.TRADE, "tc", "tradechat");
        register(event, View.LOCAL, "l", "local");
        HubPrivateChat.register(event, true);
    }

    @SubscribeEvent
    public void command(net.minecraftforge.event.CommandEvent event) {
        HubPrivateChat.alias(event);
    }

    private void register(RegisterCommandsEvent event, View view, String... names) {
        for (String name : names) {
            event.getDispatcher().register(Commands.literal(name)
                    .requires(source -> source.getEntity() instanceof ServerPlayer && active(source.getServer()))
                    .then(Commands.argument("message", StringArgumentType.greedyString()).executes(ctx ->
                            send(ctx.getSource().getPlayerOrException(), view, StringArgumentType.getString(ctx, "message")))));
        }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        views.remove(event.getEntity().getUUID());
        nextTrade.remove(event.getEntity().getUUID());
        HubPrivateChat.last.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void chat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!active(player.server)) return;
        event.setCanceled(true);
        String raw = event.getRawText();
        if (raw.startsWith("!")) send(player, View.GLOBAL, raw.substring(1));
        else if (raw.startsWith("$")) send(player, View.TRADE, raw.substring(1));
        else send(player, views.getOrDefault(player.getUUID(), View.ALL), raw);
    }

    private int send(ServerPlayer player, View view, String text) {
        String body = text.strip();
        if (view == View.PM) {
            player.displayClientMessage(Component.literal("§dИспользуйте /pm Ник сообщение или /r сообщение"), true);
            return 0;
        }
        if (body.isEmpty() || body.length() > 256) {
            player.displayClientMessage(Component.literal("§cВведите от 1 до 256 символов."), true);
            return 0;
        }
        if (view == View.ALL) view = View.LOCAL;
        if (view != View.LOCAL && HubChat.excessiveCaps(player, body, 5, 50)) {
            player.displayClientMessage(Component.literal("§cСлишком много заглавных букв."), true);
            return 0;
        }
        if (view == View.TRADE) {
            long now = System.currentTimeMillis();
            long wait = nextTrade.getOrDefault(player.getUUID(), 0L) - now;
            if (wait > 0) {
                player.displayClientMessage(Component.literal("§cПодождите " + ((wait + 999) / 1000) + " сек. перед следующим объявлением."), true);
                return 0;
            }
            nextTrade.put(player.getUUID(), now + 10000L);
        }
        String prefix = switch (view) {
            case GLOBAL -> HubChat.prefix(player.server) + "§6[G] ";
            case TRADE -> HubChat.prefix(player.server) + "§b[$] ";
            default -> "§a[L] ";
        };
        String rank = HubService.hasEvents(player) ? "§9[Ивенты] " : "";
        String plain = prefix + rank + "§f" + player.getGameProfile().getName() + "§7: §f" + body;
        deliver(player.server, view, plain);
        if (view == View.LOCAL) HubChat.direct(player.server).monitor.local(plain);
        if (view == View.GLOBAL) {
            HubLobbyDiscord.forward(new HubChatRelay.Message(HubChatRelay.Channel.GLOBAL, player.getUUID(), plain, null));
        }
        if (view == View.GLOBAL || view == View.TRADE) {
            HubChat.publish(player, view == View.GLOBAL ? HubChatRelay.Channel.GLOBAL : HubChatRelay.Channel.TRADE,
                    plain, null);
        }
        return 1;
    }

    void receive(MinecraftServer server, HubChatRelay.Message message) {
        var channel = message.channel();
        if (channel != HubChatRelay.Channel.ANNOUNCE) {
            // The lite server does not have the item or quest registries of the two modpacks.
            deliver(server, channel == HubChatRelay.Channel.TRADE ? View.TRADE : View.GLOBAL, message.gameLine());
        }
        if (channel == HubChatRelay.Channel.ANNOUNCE || channel == HubChatRelay.Channel.ERA) {
            CointCoreGTODiscordBridge.sendLobbyAnnouncement(message.plain());
        } else {
            HubLobbyDiscord.forward(message);
        }
    }

    private void deliver(MinecraftServer server, View channel, String plain) {
        Component line = HubChatLinks.format(HubPrivateChat.clock() + plain);
        for (ServerPlayer target : server.getPlayerList().getPlayers()) {
            View view = views.getOrDefault(target.getUUID(), View.ALL);
            if (view == View.ALL || view == channel) target.sendSystemMessage(line);
        }
    }
}
