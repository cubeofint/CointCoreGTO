package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Logs items thrown out by players, and who picked them up, to a separate Discord channel through its own webhook.
 * Lines are batched so a player spamming Q does not hit Discord webhook rate limits.
 */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DiscordDropLog {
    private static final int DISCORD_MESSAGE_LIMIT = 1900;
    private static final int MAX_QUEUED_LINES = 2000;
    private static final long FLUSH_INTERVAL_SECONDS = 3L;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final ZoneId TIME_ZONE = ZoneId.of("Europe/Moscow");
    private static final String THROWER_NAME_TAG = "cubechat_drop_thrower";

    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();
    private static final ConcurrentLinkedQueue<String> PENDING = new ConcurrentLinkedQueue<>();
    private static ScheduledExecutorService flushExecutor;

    private DiscordDropLog() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemToss(ItemTossEvent event) {
        if (event.isCanceled() || FMLEnvironment.dist != Dist.DEDICATED_SERVER) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (!CointCoreGTO.isDropLogEnabled()) {
            return;
        }

        ItemEntity entity = event.getEntity();
        ItemStack stack = entity == null ? ItemStack.EMPTY : entity.getItem();
        if (stack.isEmpty()) {
            return;
        }

        // Kept on the entity itself so the thrower is still known after logout or restart.
        entity.getPersistentData().putString(THROWER_NAME_TAG, player.getGameProfile().getName());
        if (!isIgnored(stack)) {
            enqueue(formatLine(player, stack, "выбросил", null));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemPickup(PlayerEvent.ItemPickupEvent event) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!CointCoreGTO.isDropLogEnabled()) {
            return;
        }

        ItemEntity entity = event.getOriginalEntity();
        if (entity == null) {
            return;
        }
        // Only items thrown by players: mob drops and mined blocks would flood the channel.
        String thrower = entity.getPersistentData().getString(THROWER_NAME_TAG);
        if (thrower.isBlank()) {
            return;
        }

        ItemStack stack = event.getStack();
        if (stack == null || stack.isEmpty() || isIgnored(stack)) {
            return;
        }

        enqueue(formatLine(player, stack, "подобрал", thrower));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ScheduledExecutorService executor;
        synchronized (DiscordDropLog.class) {
            executor = flushExecutor;
            flushExecutor = null;
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        flush();
    }

    /**
     * Ignore list entries: "@modid" skips every item of that mod, "modid:item" skips one item,
     * "#namespace:tag" skips every item in the tag.
     */
    private static boolean isIgnored(ItemStack stack) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (String rawEntry : CointCoreGTO.dropLogIgnoredItems()) {
            String entry = rawEntry == null ? "" : rawEntry.trim().toLowerCase(Locale.ROOT);
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.startsWith("@")) {
                if (itemId.getNamespace().equals(entry.substring(1))) {
                    return true;
                }
            } else if (entry.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(entry.substring(1));
                if (tagId != null && stack.is(TagKey.create(Registries.ITEM, tagId))) {
                    return true;
                }
            } else if (itemId.toString().equals(entry.contains(":") ? entry : "minecraft:" + entry)) {
                return true;
            }
        }
        return false;
    }

    private static String formatLine(ServerPlayer player, ItemStack stack, String action, String thrower) {
        BlockPos pos = player.blockPosition();
        String itemId = String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        String itemName = stack.getHoverName().getString();
        String dimension = player.level().dimension().location().toString();
        String time = LocalTime.now(TIME_ZONE).format(TIME_FORMAT);
        String playerName = player.getGameProfile().getName();

        StringBuilder line = new StringBuilder()
                .append('`').append(time).append("` **")
                .append(sanitize(playerName))
                .append("** ").append(action).append(" **")
                .append(stack.getCount()).append("x ")
                .append(sanitize(itemName))
                .append("** (`").append(itemId).append("`)");
        if (stack.hasTag()) {
            line.append(" [NBT]");
        }
        if (thrower != null) {
            line.append(thrower.equals(playerName)
                    ? " — своё"
                    : " — выбросил **" + sanitize(thrower) + "**");
        }
        line.append(" — ").append(dimension)
                .append(' ').append(pos.getX())
                .append(' ').append(pos.getY())
                .append(' ').append(pos.getZ());
        return line.toString();
    }

    private static void enqueue(String line) {
        if (PENDING.size() >= MAX_QUEUED_LINES) {
            return;
        }
        PENDING.add(line);
        ensureFlushExecutor();
    }

    private static synchronized void ensureFlushExecutor() {
        if (flushExecutor != null) {
            return;
        }
        flushExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "CointDiscord-DropLog");
            thread.setDaemon(true);
            return thread;
        });
        flushExecutor.scheduleWithFixedDelay(DiscordDropLog::flush, FLUSH_INTERVAL_SECONDS, FLUSH_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private static void flush() {
        try {
            String webhookUrl = CointCoreGTO.dropLogWebhookUrl();
            if (webhookUrl.isBlank()) {
                PENDING.clear();
                return;
            }

            StringBuilder batch = new StringBuilder();
            String line;
            while ((line = PENDING.poll()) != null) {
                if (line.length() > DISCORD_MESSAGE_LIMIT) {
                    line = line.substring(0, DISCORD_MESSAGE_LIMIT);
                }
                if (batch.length() + line.length() + 1 > DISCORD_MESSAGE_LIMIT) {
                    send(webhookUrl, batch.toString());
                    batch.setLength(0);
                }
                if (!batch.isEmpty()) {
                    batch.append('\n');
                }
                batch.append(line);
            }
            if (!batch.isEmpty()) {
                send(webhookUrl, batch.toString());
            }
        } catch (Throwable e) {
            System.out.println("[CointDiscord] Failed to flush drop log: " + e.getMessage());
        }
    }

    private static void send(String webhookUrl, String content) {
        String payload = "{"
                + "\"username\":\"" + jsonEscape(CointCoreGTO.dropLogWebhookName()) + "\","
                + "\"content\":\"" + jsonEscape(content) + "\","
                + "\"allowed_mentions\":{\"parse\":[]}"
                + "}";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();

            // Synchronous on the flush thread so batches keep their order and do not burst the webhook.
            HttpResponse<Void> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 300) {
                System.out.println("[CointDiscord] Drop log webhook returned HTTP " + response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable e) {
            System.out.println("[CointDiscord] Failed to send drop log webhook message: " + e.getMessage());
        }
    }

    private static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        return text
                .replaceAll("§.", "")
                .replace("*", "\\*")
                .replace("_", "\\_")
                .replace("`", "'")
                .replace("@everyone", "@​everyone")
                .replace("@here", "@​here");
    }

    private static String jsonEscape(String text) {
        if (text == null) {
            return "";
        }

        StringBuilder builder = new StringBuilder();

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);

            switch (c) {
                case '\\' -> builder.append("\\\\");
                case '"' -> builder.append("\\\"");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (c < 0x20) {
                        builder.append(String.format("\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
                }
            }
        }

        return builder.toString();
    }
}
