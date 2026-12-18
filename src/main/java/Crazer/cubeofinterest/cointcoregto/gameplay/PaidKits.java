package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.kit.AzLinkKitBridge;
import com.google.gson.JsonParser;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class PaidKits {
    private final GameplayConfig.Kits config;
    private final Set<String> cachedNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private PaidKitStore store;

    PaidKits(Path root, GameplayConfig.Kits config) {
        this.config = config;
        try {
            store = new PaidKitStore(root, config.suggestions());
        } catch (IOException | RuntimeException error) {
            GameplayEvents.LOG.error("Paid kit commands disabled. Check cointcore/paid-kits.json and kubejs/data", error);
        }
        Path cache = root.resolve("usercache.json");
        if (Files.exists(cache)) {
            try {
                for (var entry : JsonParser.parseString(Files.readString(cache)).getAsJsonArray())
                    cachedNames.add(entry.getAsJsonObject().get("name").getAsString());
            } catch (IOException | RuntimeException error) {
                GameplayEvents.LOG.warn("Cannot read player names for paid kit suggestions", error);
            }
        }
    }

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        for (boolean add : List.of(true, false)) {
            dispatcher.register(literal(add ? "addkituses" : "setkituses").requires(s -> s.hasPermission(2))
                    .then(playerArg().then(kitArg().then(argument("amount", IntegerArgumentType.integer(add ? 1 : 0))
                            .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("1", "2", "3", "5", "10", "25", "50", "100"), b))
                            .executes(command(c -> {
                                String player = StringArgumentType.getString(c, "player");
                                int balance = store.update(player, kit(c), IntegerArgumentType.getInteger(c, "amount"), add);
                                return player + " • " + kit(c) + " × " + balance;
                            }))))));
            dispatcher.register(literal(add ? "paidkitsaddkit" : "paidkitsremovekit").requires(s -> s.hasPermission(2))
                    .then(kitArg().executes(command(c -> {
                        store.remember(kit(c), add);
                        return "Подсказки китов: " + new TreeSet<>(store.kits());
                    }))));
        }
        dispatcher.register(literal("paidkitsdebug").requires(s -> s.hasPermission(2))
                .executes(command(c -> "cointcore/paid-kits.json • " + new TreeSet<>(store.kits()))));
        dispatcher.register(literal("checkkituses").requires(s -> s.hasPermission(2))
                .then(playerArg().executes(command(c -> balance(c, true, false)))
                        .then(kitArg().executes(command(c -> balance(c, true, true))))));
        dispatcher.register(literal("kitbalance").requires(s -> s.getPlayer() != null)
                .executes(command(c -> balance(c, false, false)))
                .then(kitArg().executes(command(c -> balance(c, false, true)))));
        dispatcher.register(literal("claimkit").requires(s -> s.getPlayer() != null)
                .then(kitArg().executes(command(c -> claim(c.getSource().getPlayer(), kit(c))))));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> playerArg() {
        return argument("player", StringArgumentType.word()).suggests((context, builder) -> {
            var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            names.addAll(context.getSource().getOnlinePlayerNames());
            names.addAll(cachedNames);
            if (store != null) names.addAll(store.players());
            return SharedSuggestionProvider.suggest(names, builder);
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> kitArg() {
        return argument("kit", StringArgumentType.word()).suggests((c, b) ->
                SharedSuggestionProvider.suggest(store == null ? Set.<String>of() : store.kits(), b));
    }

    private static String kit(CommandContext<CommandSourceStack> c) {
        return PaidKitStore.kit(StringArgumentType.getString(c, "kit"));
    }

    private String balance(CommandContext<CommandSourceStack> c, boolean admin, boolean single) {
        String player = admin ? StringArgumentType.getString(c, "player") : c.getSource().getPlayer().getGameProfile().getName();
        if (single) return player + " • " + kit(c) + " × " + store.balance(player, kit(c));
        var balances = new TreeMap<>(store.balances(player));
        balances.values().removeIf(value -> value == 0);
        return player + " • " + (balances.isEmpty() ? "Нет доступных китов." : balances);
    }

    private String claim(ServerPlayer player, String id) throws IOException {
        String name = player.getGameProfile().getName();
        if (store.balance(name, id) <= 0) throw new IllegalArgumentException("Нет доступных получений " + id);
        var items = AzLinkKitBridge.resolve(id).getItems().stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
        if (items.isEmpty()) throw new IllegalArgumentException("Набор пуст.");
        int required = config.slots().getOrDefault(id, config.defaultSlots());
        long free = player.getInventory().items.stream().filter(ItemStack::isEmpty).count();
        if (free < required) throw new IllegalArgumentException("Нужно свободных слотов: " + required + ". Сейчас: " + free);
        if (!store.consume(name, id)) throw new IllegalArgumentException("Нет доступных получений " + id);
        try {
            AzLinkKitBridge.deliver(player, items);
        } catch (RuntimeException error) {
            // Some items may already have reached the player. Never automatically duplicate the claim.
            throw new IllegalStateException("Verify reserved claim for " + name + " / " + id, error);
        }
        return "Получен набор " + id + ". Осталось: " + store.balance(name, id);
    }

    private interface Action {
        String run(CommandContext<CommandSourceStack> c) throws IOException;
    }

    private Command<CommandSourceStack> command(Action action) {
        return c -> {
            var source = c.getSource();
            try {
                if (store == null) throw new IllegalArgumentException("Балансы недоступны. Обратитесь к администрации.");
                String message = action.run(c);
                source.sendSuccess(() -> Component.literal("§a" + message), false);
                return 1;
            } catch (IllegalArgumentException | UnsupportedOperationException error) {
                source.sendFailure(Component.literal(error.getMessage()));
            } catch (IOException | RuntimeException error) {
                GameplayEvents.LOG.error("Paid kit operation failed", error);
                source.sendFailure(Component.literal("Ошибка выдачи или записи кита. Обратитесь к администрации."));
            }
            return 0;
        };
    }
}
