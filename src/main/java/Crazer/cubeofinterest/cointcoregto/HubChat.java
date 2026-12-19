package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.function.BiConsumer;

final class HubChat {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:HubChat");
    private static BiConsumer<MinecraftServer, HubChatRelay.Message> receiver;
    private static volatile HubChat current;
    private final MinecraftServer server;
    private final String prefix;
    private final HubChatRelay relay;
    private final HubPrivateChat privateChat;
    final HubInvView inventoryView;

    // The lightweight jar has no CointCoreGTO class. Each entry point supplies its own renderer.
    static void bind(BiConsumer<MinecraftServer, HubChatRelay.Message> handler) {
        receiver = handler;
    }

    static void start(MinecraftServer server, ClusterConfig cluster, HubConfig.Settings settings) {
        if (!HubConfig.sharedChatEnabled() || settings.expert().isEmpty() || receiver == null) return;
        if (cluster.enabled() && cluster.networkChatEnabled()) {
            LOGGER.info("Using existing cluster network chat on {}", settings.node());
            return;
        }
        if (settings.hub().equals(settings.defaultGame())) return;
        Set<String> nodes = Set.of(settings.hub(), settings.defaultGame(), settings.expert());
        if (!nodes.contains(settings.node())) return;
        HubChat chat = new HubChat(server, cluster, settings, nodes);
        current = chat;
        chat.relay.start();
        LOGGER.info("Sharing GLOBAL and TRADE with PM on node {} in group {}", settings.node(), settings.hub());
    }

    private HubChat(MinecraftServer server, ClusterConfig cluster, HubConfig.Settings settings, Set<String> nodes) {
        this.server = server;
        prefix = label(settings, settings.node());
        relay = new HubChatRelay(settings.hub(), settings.node(), nodes, () -> HubStore.connect(cluster),
                message -> server.execute(() -> {
                    if (current == this) receiver.accept(server, message);
                }),
                direct -> server.execute(() -> receiveDirect(direct)),
                failure -> LOGGER.warn("Hub chat unavailable on {}, retrying ({})",
                        settings.node(), failure.getClass().getSimpleName()));
        privateChat = new HubPrivateChat(server, settings, relay);
        inventoryView = new HubInvView(server, settings, relay, privateChat);
    }

    static String label(HubConfig.Settings settings, String node) {
        return settings.hub().equals(node) ? "§8[§aХаб§8] §r" : settings.expertNode(node)
                ? "§8[§dExpert§8] §r" : "§8[§bNormal§8] §r";
    }

    private void receiveDirect(HubChatRelay.Direct message) {
        if (current != this) return;
        if (message.kind() == HubChatRelay.Kind.INV_REQUEST || message.kind() == HubChatRelay.Kind.INV_RESULT) {
            inventoryView.receive(message);
        } else {
            privateChat.receive(message);
        }
    }

    static HubChat forServer(MinecraftServer server) {
        HubChat chat = current;
        return chat != null && chat.server == server ? chat : null;
    }

    static HubPrivateChat direct(MinecraftServer server) {
        HubChat chat = forServer(server);
        return chat == null ? null : chat.privateChat;
    }

    static void stop(MinecraftServer server) {
        HubChat chat = current;
        if (chat == null || chat.server != server) return;
        current = null;
        HubPrivateChat.last.clear();
        chat.relay.close();
    }

    static String prefix(MinecraftServer server) {
        HubChat chat = forServer(server);
        return chat == null ? "" : chat.prefix;
    }

    boolean announce(String plain) {
        return relay.publish(HubDiscordFeed.announcement(prefix, plain));
    }

    boolean announceEra(String message) {
        return relay.publish(HubDiscordFeed.eraAnnouncement(prefix, message));
    }

    static boolean fromDiscord(MinecraftServer server, HubChatRelay.Message message) {
        HubChat chat = current;
        if (chat == null || chat.server != server || !HubService.isLobby(server)) return false;
        // The relay excludes its own node. Deliver to the lobby once, using the same view filters.
        receiver.accept(server, message);
        return chat.relay.publish(message);
    }

    static void publish(ServerPlayer sender, HubChatRelay.Channel channel, String plain, String json) {
        HubChat chat = current;
        if (chat == null || chat.server != sender.server) return;
        if (!chat.relay.publish(new HubChatRelay.Message(channel, sender.getUUID(), plain, json))) {
            sender.sendSystemMessage(Component.literal("§eСообщение видно только на этом сервере."));
        } else if (!chat.relay.ready()) {
            sender.sendSystemMessage(Component.literal("§eСвязь с другими серверами временно недоступна. Доставка может задержаться."));
        }
    }

    static boolean excessiveCaps(ServerPlayer player, String message, int minimum, int threshold) {
        if (message == null || message.isBlank()) {
            return false;
        }

        int letters = 0;
        int uppercase = 0;

        for (int offset = 0; offset < message.length(); ) {
            int codePoint = message.codePointAt(offset);

            if (isMinecraftPlayerNameCharacter(codePoint)) {
                int tokenEnd = offset + Character.charCount(codePoint);
                while (tokenEnd < message.length()) {
                    int tokenCodePoint = message.codePointAt(tokenEnd);
                    if (!isMinecraftPlayerNameCharacter(tokenCodePoint)) {
                        break;
                    }
                    tokenEnd += Character.charCount(tokenCodePoint);
                }

                String token = message.substring(offset, tokenEnd);
                if (!isOnlinePlayerName(player, token)) {
                    for (int tokenOffset = 0; tokenOffset < token.length(); ) {
                        int tokenCodePoint = token.codePointAt(tokenOffset);
                        tokenOffset += Character.charCount(tokenCodePoint);

                        if (!Character.isLetter(tokenCodePoint)) {
                            continue;
                        }

                        letters++;
                        if (Character.isUpperCase(tokenCodePoint)) {
                            uppercase++;
                        }
                    }
                }

                offset = tokenEnd;
                continue;
            }

            offset += Character.charCount(codePoint);
            if (!Character.isLetter(codePoint)) {
                continue;
            }

            letters++;
            if (Character.isUpperCase(codePoint)) {
                uppercase++;
            }
        }

        if (letters < minimum) {
            return false;
        }

        double uppercasePercent = uppercase * 100.0D / letters;
        return uppercasePercent >= threshold;
    }

    private static boolean isMinecraftPlayerNameCharacter(int codePoint) {
        return codePoint == '_'
                || codePoint >= '0' && codePoint <= '9'
                || codePoint >= 'A' && codePoint <= 'Z'
                || codePoint >= 'a' && codePoint <= 'z';
    }

    private static boolean isOnlinePlayerName(ServerPlayer player, String token) {
        if (player == null || token == null || token.length() < 3 || token.length() > 16) {
            return false;
        }

        String senderName = player.getGameProfile().getName();
        if (senderName != null && senderName.equalsIgnoreCase(token)) {
            return true;
        }

        for (ServerPlayer onlinePlayer : player.server.getPlayerList().getPlayers()) {
            String onlineName = onlinePlayer.getGameProfile().getName();
            if (onlineName != null && onlineName.equalsIgnoreCase(token)) {
                return true;
            }
        }

        HubPrivateChat chat = direct(player.server);
        return chat != null && chat.hasContact(token);
    }
}
