package Crazer.cubeofinterest.cointcoregto.poll;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PollCommands {
    private static final String PERMISSION = "cointcoregto.command.poll";

    private PollCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("poll")
                .requires(source -> source.hasPermission(2) || source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player
                        && CointCoreGTO.hasPermissionNode(player, PERMISSION))
                .then(Commands.literal("start")
                        .then(Commands.argument("tier", StringArgumentType.word())
                                .suggests((context, builder) -> {
                                    var tiers = new ArrayList<>(PollEligibility.tiers());
                                    tiers.add("all");
                                    return SharedSuggestionProvider.suggest(tiers, builder);
                                })
                                .then(Commands.argument("duration", StringArgumentType.word())
                                        .executes(context -> start(context.getSource(),
                                                StringArgumentType.getString(context, "tier"),
                                                StringArgumentType.getString(context, "duration"))))))
                .then(Commands.literal("stop").executes(context -> stop(context.getSource())))
                .then(Commands.literal("results").executes(context -> results(context.getSource(), null))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(context -> results(context.getSource(), StringArgumentType.getString(context, "id"))))));
    }

    private static int start(CommandSourceStack source, String rawTier, String duration) {
        String tier = rawTier.toLowerCase(Locale.ROOT);
        if (!"all".equals(tier) && !PollEligibility.tiers().contains(tier)) {
            source.sendFailure(Component.literal("Неизвестная эпоха. Выберите ID с Tab или all для всех игроков."));
            return 0;
        }
        if (!"all".equals(tier) && !PollEligibility.available()) {
            source.sendFailure(Component.literal("Для допуска по эпохе нужен LuckPerms. Используйте all для опроса всех игроков."));
            return 0;
        }
        long millis;
        try {
            millis = parseDuration(duration);
        } catch (IllegalArgumentException error) {
            source.sendFailure(Component.literal(error.getMessage()));
            return 0;
        }
        Path draftFile = source.getServer().getServerDirectory().toPath().resolve("cointcore/poll.json");
        PollService.query(store -> {
            PollDefinition draft = readDraft(draftFile);
            return new Started(draft.id(), store.start(draft, tier, millis));
        }, result -> {
            PollService.refreshSoon();
            String message = switch (result.result) {
                case STARTED -> "Начался опрос " + result.id + ". Допуск: " + tier + "; срок: " + duration + ".";
                case ALREADY_OPEN -> "Уже идёт опрос. Дождитесь окончания или выполните /poll stop.";
                case ID_USED -> "ID " + result.id + " уже использовался. Укажите новый ID в cointcore/poll.json.";
            };
            source.sendSuccess(() -> Component.literal(message), false);
        }, () -> unavailable(source));
        return 1;
    }

    static long parseDuration(String text) {
        if (text == null || !text.matches("[1-9][0-9]{0,5}[hHdD]")) {
            throw new IllegalArgumentException("Укажите срок в часах или днях: 48h или 2d (не более 365 дней).");
        }
        long amount = Long.parseLong(text.substring(0, text.length() - 1));
        long millis = Character.toLowerCase(text.charAt(text.length() - 1)) == 'd'
                ? TimeUnit.DAYS.toMillis(amount) : TimeUnit.HOURS.toMillis(amount);
        if (millis > TimeUnit.DAYS.toMillis(365)) throw new IllegalArgumentException("Максимальный срок опроса — 365 дней.");
        return millis;
    }

    private static PollDefinition readDraft(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException("Поместите черновик в " + file);
        if (Files.size(file) > 32 * 1024) throw new IOException("Черновик опроса больше 32 КБ");
        return PollDefinition.parse(Files.readString(file));
    }

    private static int stop(CommandSourceStack source) {
        PollService.query(PollStore::stop, stopped -> {
            PollService.refreshSoon();
            source.sendSuccess(() -> Component.literal(stopped
                    ? "Опрос завершён досрочно. Голоса сохранены." : "Активного опроса нет."), false);
        }, () -> unavailable(source));
        return 1;
    }

    private static int results(CommandSourceStack source, String id) {
        if (id != null && !PollDefinition.validId(id)) {
            source.sendFailure(Component.literal("Некорректный ID опроса."));
            return 0;
        }
        PollService.query(store -> store.results(id), result -> {
            if (result == null) {
                source.sendFailure(Component.literal("Опрос не найден."));
                return;
            }
            PollStore.Poll poll = result.poll();
            source.sendSuccess(() -> Component.literal("§6" + poll.definition().question() + " §7(" + poll.definition().id() + ")"), false);
            source.sendSuccess(() -> Component.literal((poll.timeLeftMillis() > 0 ? "Опрос идёт" : "Опрос завершён")
                    + ". Минимальная эпоха: " + poll.tier() + "."), false);
            long total = 0;
            for (int i = 0; i < result.counts().length; i++) {
                String line = poll.definition().answers().get(i) + " — " + result.counts()[i];
                source.sendSuccess(() -> Component.literal(line), false);
                total += result.counts()[i];
            }
            long count = total;
            source.sendSuccess(() -> Component.literal("Всего голосов: " + count + "."), false);
        }, () -> unavailable(source));
        return 1;
    }

    private static void unavailable(CommandSourceStack source) {
        source.sendFailure(Component.literal("Операция опроса не выполнена. Проверьте черновик и хранилище; подробности в логе сервера."));
    }

    private record Started(String id, PollStore.Start result) {}
}
