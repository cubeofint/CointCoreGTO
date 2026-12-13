package Crazer.cubeofinterest.cointcoregto.quiz;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.function.UnaryOperator;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class QuizCommands {
    private QuizCommands() {}

    private static boolean manage(CommandSourceStack source) {
        return source.hasPermission(2) || source.getPlayer() != null
                && CointCoreGTO.hasPermissionNode(source.getPlayer(), "cointcoregto.quiz.manage");
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("quiz").executes(ctx -> info(ctx.getSource()));
        for (String action : new String[]{"join", "decline"}) {
            boolean decline = action.equals("decline");
            root.then(Commands.literal(action)
                    .executes(ctx -> QuizService.respond(ctx.getSource().getPlayerOrException(), null, decline, false))
                    .then(Commands.argument("invite", UuidArgument.uuid())
                            .executes(ctx -> QuizService.respond(ctx.getSource().getPlayerOrException(),
                                    UuidArgument.getUuid(ctx, "invite"), decline, false))));
        }
        var add = Commands.literal("add").requires(QuizCommands::manage);
        for (String category : QuizBank.CATEGORIES) {
            add.then(Commands.literal(category).then(Commands.argument("text", StringArgumentType.greedyString())
                    .executes(ctx -> update(ctx.getSource(), bank -> bank.add(category,
                            StringArgumentType.getString(ctx, "text"))))));
        }
        root.then(add)
                .then(Commands.literal("remove").requires(QuizCommands::manage)
                        .then(Commands.argument("id", IntegerArgumentType.integer(1))
                                .executes(ctx -> update(ctx.getSource(), bank -> bank.remove(IntegerArgumentType.getInteger(ctx, "id"))))))
                .then(Commands.literal("list").requires(QuizCommands::manage)
                        .executes(ctx -> list(ctx.getSource(), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("reload").requires(QuizCommands::manage)
                        .executes(ctx -> update(ctx.getSource(), null)))
                .then(Commands.literal("test").requires(QuizCommands::manage)
                        .executes(ctx -> QuizService.respond(ctx.getSource().getPlayerOrException(), null, false, true)))
                .then(Commands.literal("start").requires(QuizCommands::manage).executes(ctx -> {
                    var source = ctx.getSource();
                    if (QuizService.bank().questions().size() < QuizRound.COUNT) {
                        source.sendFailure(Component.literal("Для викторины нужно минимум пять вопросов."));
                        return 0;
                    }
                    int sent = QuizService.invite(source.getServer());
                    source.sendSuccess(() -> Component.literal("Отправлено приглашений в викторину — " + sent), false);
                    return sent;
                }));
        event.getDispatcher().register(root);
    }

    private static int info(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("§6Викторина §f· 5 вопросов по 15 секунд. Во время приглашения — /quiz join или /quiz decline."), false);
        if (manage(source)) {
            source.sendSuccess(() -> Component.literal("§7Загружено вопросов — " + QuizService.bank().questions().size()
                    + ". /quiz list, add, remove, reload, test, start"), false);
        }
        return 1;
    }

    private static int list(CommandSourceStack source, int page) {
        var questions = QuizService.bank().questions();
        int pages = Math.max(1, (questions.size() + 7) / 8);
        if (page > pages) {
            source.sendFailure(Component.literal("Всего страниц — " + pages));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§6Вопросы · " + questions.size() + " · стр. " + page + "/" + pages), false);
        for (var q : questions.subList((page - 1) * 8, Math.min(questions.size(), page * 8))) {
            source.sendSuccess(() -> Component.literal("§7#" + q.id() + " · " + q.category() + " §f" + q.question()
                    + "\n§a" + q.correct() + " §7· " + String.join(" / ", q.wrong())), false);
        }
        return 1;
    }

    private static int update(CommandSourceStack source, UnaryOperator<QuizBank> edit) {
        try {
            if (edit == null) QuizService.reload();
            else QuizService.edit(edit);
            return info(source);
        } catch (IllegalArgumentException error) {
            source.sendFailure(Component.literal(error.getMessage()));
        } catch (IOException error) {
            LogManager.getLogger("CointCoreGTO:Quiz").error("Could not update quiz questions", error);
            source.sendFailure(Component.literal("Не удалось обновить quiz-questions.json. Проверьте журнал сервера."));
        }
        return 0;
    }
}
