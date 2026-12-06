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
import java.util.Set;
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
                                                StringArgumentType.getString(context, "duration"), null))
                                        .then(Commands.argument("draft", StringArgumentType.word())
                                                .executes(context -> start(context.getSource(),
                                                        StringArgumentType.getString(context, "tier"),
                                                        StringArgumentType.getString(context, "duration"),
                                                        StringArgumentType.getString(context, "draft")))))))
                .then(Commands.literal("list").executes(context -> list(context.getSource())))
                .then(Commands.literal("stop").executes(context -> stop(context.getSource(), null))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(context -> stop(context.getSource(), StringArgumentType.getString(context, "id")))))
                .then(Commands.literal("results").executes(context -> results(context.getSource(), null))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(context -> results(context.getSource(), StringArgumentType.getString(context, "id"))))));
    }

    private static int start(CommandSourceStack source, String rawTier, String duration, String draftName) {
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
        Path draftFile;
        try {
            millis = parseDuration(duration);
            draftFile = draftFile(source.getServer().getServerDirectory().toPath(), draftName);
        } catch (IllegalArgumentException error) {
            source.sendFailure(Component.literal(error.getMessage()));
            return 0;
        }
        PollService.query(store -> {
            PollDefinition draft = readDraft(draftFile);
            return new Started(draft.id(), store.start(draft, tier, millis));
        }, result -> {
            PollService.refreshSoon();
            String message = switch (result.result) {
                case STARTED -> "Начался опрос " + result.id + ". Допуск: " + tier + "; срок: " + duration + ".";
                case ACTIVE_LIMIT -> "Уже идут " + PollStore.MAX_ACTIVE + " опросов. Завершите один: /poll stop <id>.";
                case ID_USED -> "ID " + result.id + " уже использовался. Укажите новый id в черновике " + draftFile + ".";
            };
            if (result.result == PollStore.Start.STARTED) source.sendSuccess(() -> Component.literal(message), false);
            else source.sendFailure(Component.literal(message));
        }, () -> unavailable(source));
        return 1;
    }

    static Path draftFile(Path serverRoot, String name) {
        if (name == null) return serverRoot.resolve("cointcore/poll.json");
        if (!PollDefinition.validId(name))
            throw new IllegalArgumentException("Имя черновика: 1–48 символов a-z, 0-9, '.', '_' или '-', без пути и расширения .json.");
        return serverRoot.resolve("cointcore/polls").resolve(name + ".json");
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

    private static int list(CommandSourceStack source) {
        PollService.query(store -> store.snapshot(Set.of()), snapshots -> {
            source.sendSuccess(() -> Component.literal("Активных опросов: " + snapshots.size() + ". Порядок показа:"), false);
            for (PollStore.Snapshot snapshot : snapshots) {
                PollStore.Poll poll = snapshot.poll();
                long minutes = Math.max(1, (poll.timeLeftMillis() + 59_999) / 60_000);
                source.sendSuccess(() -> Component.literal("§e" + poll.definition().id() + " §7— "
                        + poll.definition().question() + " Допуск: " + poll.tier() + "; осталось " + minutes + " мин."), false);
            }
        }, () -> unavailable(source));
        return 1;
    }

    private static int stop(CommandSourceStack source, String id) {
        if (id != null && !PollDefinition.validId(id)) {
            source.sendFailure(Component.literal("Некорректный ID опроса."));
            return 0;
        }
        PollService.query(store -> store.stop(id), stopped -> {
            PollService.refreshSoon();
            source.sendSuccess(() -> Component.literal(stopped
                    ? (id == null ? "Последний активный опрос" : "Опрос " + id) + " завершён досрочно. Голоса сохранены."
                    : id == null ? "Активного опроса нет." : "Активного опроса с ID " + id + " нет."), false);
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
