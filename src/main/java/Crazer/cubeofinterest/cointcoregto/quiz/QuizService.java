package Crazer.cubeofinterest.cointcoregto.quiz;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class QuizService {
    private static final long INTERVAL = TimeUnit.HOURS.toMillis(2);
    private static final long INVITE_WINDOW = TimeUnit.MINUTES.toMillis(10);
    private static final Random RANDOM = new Random();
    private static final Map<UUID, QuizRound> playing = new HashMap<>();
    private static final Set<UUID> invited = new HashSet<>();
    private static QuizBank bank = new QuizBank(List.of());
    private static UUID invitation;
    private static long nextInvite;
    private static long expires;

    private QuizService() {}

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("cointcoregto/quiz-questions.json");
    }

    static QuizBank bank() { return bank; }
    private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        nextInvite = now() + INTERVAL;
        try {
            Files.createDirectories(file().getParent());
            if (Files.notExists(file())) bank.save(file());
            reload();
        } catch (IOException | RuntimeException error) {
            LogManager.getLogger("CointCoreGTO:Quiz").error("Could not load {}. Fix the file and run /quiz reload", file(), error);
        }
    }

    static void reload() throws IOException {
        bank = QuizBank.load(file());
    }

    static void edit(UnaryOperator<QuizBank> update) throws IOException {
        if (!bank.equals(QuizBank.load(file())))
            throw new IllegalArgumentException("Файл изменился. Сначала выполните /quiz reload.");
        QuizBank updated = update.apply(bank);
        updated.save(file());
        bank = updated;
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        playing.clear();
        invited.clear();
        invitation = null;
        bank = new QuizBank(List.of());
    }

    @SubscribeEvent
    public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            playing.remove(player.getUUID());
            invited.remove(player.getUUID());
        }
    }

    static int invite(MinecraftServer server) {
        if (bank.questions().size() < QuizRound.COUNT) return 0;
        invitation = UUID.randomUUID();
        invited.clear();
        expires = now() + INVITE_WINDOW;
        var prompt = Component.literal("§6[Викторина] §fПринять участие в викторине?  ")
                .append(button("§a[Да]", "join")).append("  ").append(button("§c[Нет]", "decline"));
        for (var player : server.getPlayerList().getPlayers()) {
            if (!QuizNetwork.supports(player) || playing.containsKey(player.getUUID())) continue;
            invited.add(player.getUUID());
            player.sendSystemMessage(prompt);
        }
        return invited.size();
    }

    private static Component button(String text, String action) {
        return Component.literal(text).withStyle(style -> style.withClickEvent(
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/quiz " + action + " " + invitation)));
    }

    static int respond(ServerPlayer player, UUID request, boolean decline, boolean test) {
        UUID id = player.getUUID();
        long time = now();
        if (!test && (invitation == null || request != null && !request.equals(invitation)
                || time >= expires || !invited.contains(id))) {
            player.sendSystemMessage(Component.literal("§7Это приглашение уже недействительно."));
            return 0;
        }
        if (decline) {
            invited.remove(id);
            player.sendSystemMessage(Component.literal("§7Вы пропустили эту викторину."));
            return 1;
        }
        if (playing.containsKey(id)) return 0;
        if (!QuizNetwork.supports(player)) {
            player.sendSystemMessage(Component.literal("§eДля участия обновите сборку GTO в лаунчере."));
            return 0;
        }
        if (bank.questions().size() < QuizRound.COUNT) {
            player.sendSystemMessage(Component.literal("§eДля викторины нужно минимум пять вопросов."));
            return 0;
        }
        QuizRound round = new QuizRound(bank, RANDOM, time);
        if (!test) invited.remove(id);
        playing.put(id, round);
        QuizNetwork.question(player, round);
        return 1;
    }

    static void answer(ServerPlayer player, UUID roundId, int number, int choice) {
        QuizRound round = playing.get(player.getUUID());
        if (round == null || !round.id.equals(roundId) || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        if (choice == QuizNetwork.QUIT) {
            playing.remove(player.getUUID());
        } else if (round.answer(number, choice, now())) {
            QuizNetwork.feedback(player, round, choice);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long time = now();
        var server = event.getServer();
        if (time >= nextInvite) {
            nextInvite = time + INTERVAL;
            invite(server);
        }
        if (invitation != null && time >= expires) {
            invitation = null;
            invited.clear();
        }
        if (playing.isEmpty()) return;
        var it = playing.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            QuizRound round = entry.getValue();
            if (!round.due(time)) continue;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || !QuizNetwork.supports(player)) {
                it.remove();
            } else if (!round.revealing()) {
                round.reveal(time);
                QuizNetwork.feedback(player, round, QuizRound.TIMEOUT);
            } else {
                round.advance(time);
                if (round.finished()) {
                    it.remove();
                    QuizNetwork.finish(player, round);
                } else QuizNetwork.question(player, round);
            }
        }
    }
}
