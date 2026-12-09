package Crazer.cubeofinterest.cointcoregto.cards;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.ClusterTransferGuard;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The card tables in play on this server, by place. Games live in memory only: a restart or breaking the table ends
 * them. Everything a player does comes here from {@link PacketCardAction}; every change is sent to everyone seated.
 */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CardTables {

    static final int ACTION_OPEN = 0, ACTION_LEAVE = 1, ACTION_START = 2, ACTION_PLAY = 3, ACTION_DRAW = 4,
        ACTION_PASS = 5, ACTION_ADD_BOT = 6, ACTION_REMOVE_BOT = 7, ACTION_CALL = 8, ACTION_MODE = 9, ACTION_WATCH = 10,
        ACTION_JUMP_IN = 11, ACTION_SEVEN_ZERO = 12, ACTION_SWAP = 13;

    private static final Map<String, CardGame> games = new HashMap<>();
    private static int tick;
    private static long nextSession;

    private CardTables() {}

    private static String key(ResourceLocation dim, int x, int y, int z) {
        return dim + ":" + x + ":" + y + ":" + z;
    }

    /** A player used a table: he sits down (if there is a seat) and its window opens. */
    public static void use(ServerPlayer player, int x, int y, int z) {
        if (CardNetwork.supports(player) && !ClusterTransferGuard.isLocked(player)) TableGames.use(player, x, y, z);
    }

    static boolean at(ResourceLocation dim, int x, int y, int z) {
        return games.containsKey(key(dim, x, y, z));
    }

    static void leaveCurrent(UUID id) {
        CardGame game = gameOf(id);
        if (game == null) return;
        game.leave(id);
        ServerPlayer player = player(id);
        if (player != null) send(player, PacketCardState.closed(null));
        changed(game);
    }

    static void useUno(ServerPlayer player, int x, int y, int z) {
        TableGames.leave(player.getUUID());
        ResourceLocation dim = player.level().dimension().location();
        CardGame game = games.computeIfAbsent(key(dim, x, y, z), k -> new CardGame(++nextSession, dim, x, y, z));
        CardGame other = gameOf(player.getUUID());
        if (other != null && other != game) {
            other.leave(player.getUUID());
            changed(other);
        }
        if (game.spectators.contains(player.getUUID())
            || game.phase != CardGame.Phase.LOBBY && !game.players.contains(player.getUUID())) {
            game.watch(player.getUUID());
            changed(game);
            send(player, PacketCardState.of(game, player.getUUID(), true, null));
            return;
        }
        String error = game.join(player.getUUID(), player.getGameProfile().getName());
        if (error != null && !game.players.contains(player.getUUID())) {
            if (game.isEmpty()) {
                games.remove(key(dim, x, y, z));
            }
            send(player, PacketCardState.closed(error));
            return;
        }
        changed(game);
        send(player, PacketCardState.of(game, player.getUUID(), true, null));
    }

    /** The table at this place is gone: its game ends. */
    static void removed(ResourceLocation dim, int x, int y, int z) {
        TableGames.removed(dim, x, y, z);
        CardGame game = games.remove(key(dim, x, y, z));
        if (game == null) {
            return;
        }
        for (UUID uuid : game.viewers()) {
            ServerPlayer player = player(uuid);
            if (player != null) {
                send(player, PacketCardState.closed("cointcoregto.cards.error.tableGone"));
            }
        }
    }

    /** An action sent from a player's table window; run on the server thread. */
    static void act(ServerPlayer player, long session, int action, int index, int suit, int revision) {
        CardGame game = gameOf(player.getUUID());
        if (game == null || game.session != session || ClusterTransferGuard.isLocked(player)) return;
        if (!TableGames.exists(game.dim, game.x, game.y, game.z)) {
            removed(game.dim, game.x, game.y, game.z);
            return;
        }
        if (action != ACTION_LEAVE && !game.spectators.contains(player.getUUID())
            && !TableGames.near(player, game.dim, game.x, game.y, game.z)) {
            leaveCurrent(player.getUUID());
            return;
        }
        if (game.spectators.contains(player.getUUID()) && action != ACTION_LEAVE && action != ACTION_OPEN) return;
        if ((action == ACTION_PLAY || action == ACTION_SWAP) && revision < 0) return;
        UUID id = player.getUUID();
        String error = switch (action) {
            case ACTION_OPEN -> null;
            case ACTION_LEAVE -> {
                game.leave(id);
                send(player, PacketCardState.closed(null));
                yield null;
            }
            case ACTION_START -> game.start(id);
            case ACTION_PLAY -> game.play(id, index, suit, revision);
            case ACTION_DRAW -> game.draw(id);
            case ACTION_PASS -> game.pass(id);
            case ACTION_ADD_BOT -> game.addBot(id);
            case ACTION_REMOVE_BOT -> game.removeBot(id);
            case ACTION_CALL -> game.call(id);
            case ACTION_MODE -> game.mode(id);
            case ACTION_JUMP_IN -> game.toggleJumpIn(id);
            case ACTION_SEVEN_ZERO -> game.toggleSevenZero(id);
            case ACTION_SWAP -> game.swapHands(id, index, revision);
            case ACTION_WATCH -> {
                game.watch(id);
                yield null;
            }
            default -> null;
        };
        if (action == ACTION_OPEN || error != null) {
            send(player, PacketCardState.of(game, id, action == ACTION_OPEN, error));
            return;
        }
        changed(game);
    }

    private static CardGame gameOf(UUID player) {
        for (CardGame game : games.values()) {
            if (game.players.contains(player) || game.spectators.contains(player)) {
                return game;
            }
        }
        return null;
    }

    /** Sends the table to everyone seated; an empty table is dropped. */
    private static void changed(CardGame game) {
        showOnTable(game);
        if (game.isEmpty()) {
            games.values()
                .remove(game);
            return;
        }
        for (UUID uuid : game.viewers()) {
            ServerPlayer player = player(uuid);
            if (player != null) {
                send(player, PacketCardState.of(game, uuid, false, null));
            }
        }
    }

    /** Lays the round out on the table block for everyone around. */
    private static void showOnTable(CardGame game) {
        ServerLevel world = level(game.dim);
        BlockPos pos = new BlockPos(game.x, game.y, game.z);
        if (world == null || !world.hasChunkAt(pos) || !(world.getBlockEntity(pos) instanceof TileCardTable tile)) {
            return;
        }
        if (game.phase != CardGame.Phase.PLAYING) {
            tile.show(-1, new int[0]);
            return;
        }
        int[] counts = new int[game.players.size()];
        for (int i = 0; i < counts.length; i++) {
            List<Integer> hand = game.hands.get(game.players.get(i));
            counts[i] = hand == null ? 0 : hand.size();
        }
        tile.show(game.top(), counts);
    }

    private static void send(ServerPlayer player, PacketCardState state) {
        CardNetwork.send(player, state);
    }

    static ServerPlayer player(UUID uuid) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(uuid);
    }

    static ServerLevel level(ResourceLocation dimension) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null || dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    /** Once a second: turns that ran out of time, and players gone from their tables. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || games.isEmpty() || ++tick % 5 != 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (tick % 20 != 0) {
            // Bots move four times a second; the rest is checked once a second.
            for (CardGame game : new ArrayList<>(games.values())) {
                if (game.botMove(now) | game.checkCall(now)) {
                    changed(game);
                }
            }
            return;
        }
        for (Iterator<CardGame> it = new ArrayList<>(games.values()).iterator(); it.hasNext();) {
            CardGame game = it.next();
            if (!TableGames.exists(game.dim, game.x, game.y, game.z)) {
                removed(game.dim, game.x, game.y, game.z);
                continue;
            }
            boolean changed = game.timeout(now) | game.botMove(now) | game.checkCall(now);
            List<UUID> gone = new ArrayList<>();
            for (UUID uuid : game.spectators) if (player(uuid) == null) gone.add(uuid);
            for (UUID uuid : game.players) {
                if (game.bots.contains(uuid)) {
                    continue;
                }
                ServerPlayer player = player(uuid);
                if (player == null || !TableGames.near(player, game.dim, game.x, game.y, game.z)) {
                    gone.add(uuid);
                }
            }
            for (UUID uuid : gone) {
                game.leave(uuid);
                ServerPlayer player = player(uuid);
                if (player != null) {
                    send(player, PacketCardState.closed("cointcoregto.cards.error.walkedAway"));
                }
                changed = true;
            }
            if (changed) {
                changed(game);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CardGame game = gameOf(event.getEntity().getUUID());
        if (game != null) {
            game.leave(event.getEntity().getUUID());
            changed(game);
        }
    }

    /** All games end with the server. */
    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        games.clear();
        TableGames.clear();
    }

    public static void list(ServerPlayer viewer) {
        viewer.sendSystemMessage(Component.literal("Активные карточные столы").withStyle(ChatFormatting.GOLD));
        for (Map.Entry<String, CardGame> entry : games.entrySet()) {
            CardGame game = entry.getValue();
            String players = String.join(", ", game.players.stream().map(game.names::get).toList());
            viewer.sendSystemMessage(watchLink(entry.getKey()).append(" UNO — " + players));
        }
        TableGames.list(viewer);
    }

    static net.minecraft.network.chat.MutableComponent watchLink(String key) {
        return Component.literal("[" + key + "]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cards watch " + key)));
    }

    public static void watch(ServerPlayer viewer, String key) {
        if (!CardNetwork.supports(viewer) || ClusterTransferGuard.isLocked(viewer)) return;
        CardGame game = games.get(key);
        if (game == null) {
            if (TableGames.watch(viewer, key)) return;
            list(viewer);
            return;
        }
        CardGame old = gameOf(viewer.getUUID());
        if (old != null && old != game) {
            old.leave(viewer.getUUID());
            changed(old);
        }
        TableGames.leave(viewer.getUUID());
        if (!game.players.contains(viewer.getUUID())) game.watch(viewer.getUUID());
        changed(game);
        send(viewer, PacketCardState.of(game, viewer.getUUID(), true, null));
    }
}
