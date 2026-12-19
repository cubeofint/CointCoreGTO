package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;

/** Only the dedicated lobby owns the gateway. Game nodes keep their existing relay protocol. */
public final class HubLobbyDiscord {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:HubDiscord");
    private record Settings(boolean enabled, String bot_token, String webhook_url, String avatar_url_template,
                            String channel_id, String online_status_channel_id, int online_status_update_seconds,
                            String log_channel_id, boolean send_local_chat, boolean send_private_chat,
                            Boolean send_server_status) {}
    private boolean started;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void start(ServerStartedEvent event) {
        var path = FMLPaths.CONFIGDIR.get().resolve("cointcoregto-hub-discord.json");
        if (!Files.isRegularFile(path) || started) return;
        try {
            Settings config = new Gson().fromJson(Files.readString(path), Settings.class);
            if (!config.enabled) return;
            HubPrivateChat chat = HubChat.direct(event.getServer());
            if (!HubService.isLobby(event.getServer()) || chat == null) {
                LOG.error("Discord requires a running lobby with shared chat enabled");
                return;
            }
            if (config.bot_token == null || config.bot_token.isBlank() || "TOKEN_HERE".equals(config.bot_token)
                    || config.channel_id == null || !config.channel_id.matches("[0-9]{15,20}")
                    || config.online_status_channel_id != null && !config.online_status_channel_id.isBlank()
                    && !config.online_status_channel_id.matches("[0-9]{15,20}")) {
                LOG.error("Check the bot and channel settings in {}", path.getFileName());
                return;
            }
            String logChannel = "";
            if (config.send_local_chat || config.send_private_chat) {
                if (HubDiscordFeed.separateLogChannel(config.log_channel_id, config.channel_id, config.online_status_channel_id)) {
                    logChannel = config.log_channel_id;
                    chat.monitor.configure(config.send_local_chat, config.send_private_chat,
                            CointCoreGTODiscordBridge::logReady, CointCoreGTODiscordBridge::sendToDiscordLog);
                } else {
                    LOG.error("Chat monitoring disabled. Set log_channel_id to a separate staff channel in {}", path.getFileName());
                }
            }
            started = true;
            CointCoreGTODiscordBridge.startLobby(event.getServer(), config.bot_token, config.webhook_url,
                    config.avatar_url_template, config.channel_id, logChannel, config.online_status_channel_id,
                    Math.max(15, Math.min(3600, config.online_status_update_seconds)),
                    !Boolean.FALSE.equals(config.send_server_status));
        } catch (Exception | LinkageError failure) {
            // Parser errors may contain private credentials.
            LOG.error("Could not start {} ({})", path.getFileName(), failure.getClass().getSimpleName());
        }
    }

    static void forward(HubChatRelay.Message message) {
        if (!CointCoreGTODiscordBridge.isReady()) return;
        HubDiscordFeed.Post post = HubDiscordFeed.outbound(message);
        if (post != null) {
            CointCoreGTODiscordBridge.sendPlayerMessageToDiscord(post.username(), post.body(),
                    message.sender().toString(), post.playerName());
        }
    }

    @SubscribeEvent
    public void stop(ServerStoppingEvent event) {
        if (!started) return;
        started = false;
        CointCoreGTODiscordBridge.stop();
    }
}
