package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.commands.Commands.literal;

final class ServerVotes {
    enum Choice {
        DAY("day", "наступление дня", "time set day"),
        NIGHT("night", "наступление ночи", "time set night"),
        SUN("sun", "ясную погоду", "weather clear"),
        RAIN("rain", "дождь", "weather rain");

        final String key, title, command;
        Choice(String key, String title, String command) {
            this.key = key;
            this.title = title;
            this.command = command;
        }
    }

    private final GameplayConfig config;
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Boolean> ballots = new HashMap<>();
    private Choice active;
    private long deadline;

    ServerVotes(GameplayConfig config) { this.config = config; }

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = literal("vote").requires(s -> s.getPlayer() != null);
        for (var option : Choice.values()) {
            root.then(literal(option.key).executes(c -> start(c.getSource().getPlayerOrException(), option)));
        }
        dispatcher.register(root
                .then(literal("yes").executes(c -> cast(c.getSource().getPlayerOrException(), true)))
                .then(literal("no").executes(c -> cast(c.getSource().getPlayerOrException(), false))));
    }

    private int start(ServerPlayer player, Choice option) {
        if (!CointCoreGTO.hasLuckPermsPermissionOnly(player, "command.vote"))
            return fail(player, "Нет прав на запуск голосования.");
        long now = System.currentTimeMillis();
        if (active != null) return fail(player, "Уже идёт голосование.");
        cooldowns.values().removeIf(until -> until <= now);
        Long until = cooldowns.get(player.getUUID());
        if (until != null) return fail(player, "До следующего голосования " + (until - now + 999) / 1000 + " сек.");
        begin(option, player.getUUID(), now);
        broadcast(player.server, "§e" + player.getGameProfile().getName() + " §fначал голосование за " + option.title
                + ". §a/vote yes §7или §c/vote no§7. Время: §e" + config.voteSeconds() + " сек.");
        return 1;
    }

    void begin(Choice choice, UUID initiator, long now) {
        active = choice;
        deadline = now + config.voteSeconds() * 1000L;
        cooldowns.put(initiator, now + config.voteCooldownSeconds() * 1000L);
        ballots.clear();
        ballots.put(initiator, true);
    }

    private int cast(ServerPlayer player, boolean yes) {
        if (active == null || System.currentTimeMillis() >= deadline) return fail(player, "Сейчас нет активного голосования.");
        if (!record(player.getUUID(), yes)) return fail(player, "Вы уже проголосовали.");
        player.sendSystemMessage(Component.literal(yes ? "§aВы проголосовали ЗА." : "§cВы проголосовали ПРОТИВ."));
        return 1;
    }

    boolean record(UUID id, boolean yes) { return ballots.putIfAbsent(id, yes) == null; }
    int yesCount() { return (int) ballots.values().stream().filter(Boolean::booleanValue).count(); }
    boolean passed() { return yesCount() * 2 > ballots.size(); }

    void tick(MinecraftServer server) {
        if (active == null || System.currentTimeMillis() < deadline) return;
        var finished = active;
        active = null;
        int yes = yesCount();
        boolean won = passed();
        broadcast(server, (won ? "§aГолосование прошло." : "§cГолосование не прошло.")
                + " §aЗа: " + yes + " §cПротив: " + (ballots.size() - yes));
        if (won) server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), finished.command);
    }

    private static void broadcast(MinecraftServer server, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal("§6[VOTE] " + text), false);
    }

    private static int fail(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("§c" + text));
        return 0;
    }
}
