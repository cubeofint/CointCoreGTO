package Crazer.cubeofinterest.cointcoregto.cards;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.ClusterTransferGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Table selection and lifecycle for ordinary-deck games; UNO keeps its existing engine and packets. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TableGames {

    private static final Map<String, Session> games = new HashMap<>();
    private static int ticks;
    private static long nextSession;

    private TableGames() {}

    static String key(ResourceLocation dim, int x, int y, int z) {
        return dim + ":" + x + ":" + y + ":" + z;
    }

    private static final class Session {

        final ResourceLocation dim;
        final int x, y, z, kind;
        final long id = ++nextSession;
        final Set<UUID> viewers = new LinkedHashSet<>(), watchers = new LinkedHashSet<>();
        final SolitaireGame solitaire;
        final PokerGame poker;
        final BlackjackGame blackjack;
        UUID owner;

        Session(int kind, ServerPlayer owner, int x, int y, int z) {
            this.kind = kind;
            this.owner = owner.getUUID();
            dim = owner.level().dimension().location();
            this.x = x;
            this.y = y;
            this.z = z;
            solitaire = kind == PacketTableState.SOLITAIRE ? new SolitaireGame() : null;
            poker = kind == PacketTableState.POKER ? new PokerGame() : null;
            blackjack = kind == PacketTableState.BLACKJACK ? new BlackjackGame() : null;
        }
    }

    public static void use(ServerPlayer player, int x, int y, int z) {
        ResourceLocation dim = player.level().dimension().location();
        Session session = games.get(key(dim, x, y, z));
        if (session != null) {
            join(session, player, false);
        } else if (CardTables.at(dim, x, y, z)) {
            CardTables.useUno(player, x, y, z);
        } else {
            PacketTableState state = new PacketTableState();
            state.dim = dim;
            state.x = x;
            state.y = y;
            state.z = z;
            state.open = true;
            send(player, state);
        }
    }

    static boolean near(ServerPlayer player, ResourceLocation dim, int x, int y, int z) {
        return player.isAlive() && player.level().dimension().location().equals(dim)
                && player.distanceToSqr(x + 0.5, y + 0.5, z + 0.5) <= 64;
    }

    static boolean exists(ResourceLocation dim, int x, int y, int z) {
        ServerLevel level = CardTables.level(dim);
        BlockPos pos = new BlockPos(x, y, z);
        return level != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof TileCardTable;
    }

    static void act(ServerPlayer player, PacketTableAction action) {
        if (ClusterTransferGuard.isLocked(player)) return;
        UUID id = player.getUUID();
        Session session = games.get(key(action.dim, action.x, action.y, action.z));
        if (action.action == PacketTableAction.SELECT) {
            if (!(action.a == 0 || action.a == PacketTableState.SOLITAIRE
                || action.a == PacketTableState.POKER
                || action.a == PacketTableState.BLACKJACK) || !near(player, action.dim, action.x, action.y, action.z)
                || !exists(action.dim, action.x, action.y, action.z)) return;
            if (session != null || CardTables.at(action.dim, action.x, action.y, action.z)) {
                use(player, action.x, action.y, action.z);
                return;
            }
            leave(id);
            CardTables.leaveCurrent(id);
            if (action.a == 0) {
                CardTables.useUno(player, action.x, action.y, action.z);
                return;
            }
            session = new Session(action.a, player, action.x, action.y, action.z);
            games.put(key(session.dim, session.x, session.y, session.z), session);
            join(session, player, false);
            return;
        }
        if (session == null || session.id != action.session || !session.viewers.contains(id)) return;
        if (action.action == PacketTableAction.LEAVE) {
            leave(id);
            closed(player, null);
            return;
        }
        if (!near(player, session.dim, session.x, session.y, session.z)
            || !exists(session.dim, session.x, session.y, session.z)) {
            leave(id);
            closed(player, null);
            return;
        }
        if (session.watchers.contains(id)) {
            send(player, state(session, id, false, "cointcoregto.table.error.spectator"));
            return;
        }
        String error = null;
        int revision = session.solitaire != null ? session.solitaire.revision
            : session.blackjack != null ? session.blackjack.revision : session.poker.revision;
        if (action.revision != revision) error = "cointcoregto.table.error.stale";
        else if (session.solitaire != null) {
            SolitaireGame game = session.solitaire;
            if (!id.equals(session.owner)) error = "cointcoregto.table.error.spectator";
            else error = switch (action.action) {
                case PacketTableAction.DEAL -> {
                    game.deal();
                    yield null;
                }
                case PacketTableAction.DRAW -> game.draw(action.revision);
                case PacketTableAction.MOVE -> game.move(action.a, action.b, action.c, action.revision);
                case PacketTableAction.UNDO -> game.undo(action.revision);
                default -> "cointcoregto.table.error.move";
            };
        } else if (session.blackjack != null) {
            error = !id.equals(session.owner) ? "cointcoregto.table.error.spectator"
                : session.blackjack.act(action.action, action.revision);
        } else {
            PokerGame game = session.poker;
            if (action.action == PacketTableAction.DEAL || action.action == PacketTableAction.ADD_BOT
                || action.action == PacketTableAction.REMOVE_BOT) {
                if (!id.equals(session.owner)) error = "cointcoregto.cards.error.notHost";
                else if (game.playing()) error = "cointcoregto.cards.error.running";
                else if (action.action == PacketTableAction.DEAL) error = game.start(System.currentTimeMillis());
                else if (action.action == PacketTableAction.ADD_BOT)
                    error = game.join(UUID.randomUUID(), "Bot " + (game.seats.size() + 1), true);
                else {
                    PokerGame.Seat bot = null;
                    for (PokerGame.Seat seat : game.seats) if (seat.bot) bot = seat;
                    if (bot != null) game.leave(bot.id);
                }
            } else error = game.act(id, action.action, action.a, action.revision, System.currentTimeMillis());
        }
        if (error != null) send(player, state(session, id, false, error));
        else broadcast(session);
    }

    private static void join(Session session, ServerPlayer player, boolean watch) {
        UUID id = player.getUUID();
        Session previous = of(id);
        if (previous != session) {
            leave(id);
            CardTables.leaveCurrent(id);
        }
        if (session.solitaire != null || session.blackjack != null) watch |= !id.equals(session.owner);
        else if (!watch && session.poker.join(id, player.getGameProfile().getName(), false) != null) watch = true;
        if (watch) session.watchers.add(id);
        else session.watchers.remove(id);
        session.viewers.add(id);
        broadcast(session);
        send(player, state(session, id, true, null));
    }

    static PacketTableState pokerState(PokerGame game, UUID viewer, boolean watcher) {
        PacketTableState state = new PacketTableState();
        state.game = PacketTableState.POKER;
        state.phase = game.phase;
        state.revision = game.revision;
        state.turn = game.turn;
        state.dealer = game.dealer;
        state.pot = game.pot();
        state.msLeft = (int) Math.max(0, game.deadline - System.currentTimeMillis());
        state.result = game.result;
        PokerGame.Seat mine = watcher ? null : game.seat(viewer);
        state.you = mine == null ? -1 : game.seats.indexOf(mine);
        if (mine != null) {
            state.call = Math.min(mine.chips, game.toCall(mine));
            state.minRaise = game.bet + game.lastRaise;
            state.maxRaise = mine.street + mine.chips;
            state.canRaise = game.mayRaise(mine);
        }
        for (PokerGame.Seat seat : game.seats) {
            state.names.add(seat.name);
            state.chips.add(seat.chips);
            state.wagers.add(seat.street);
            state.folded.add(seat.folded);
            state.bots.add(seat.bot);
            state.hands.add(game.visibleHand(seat, watcher ? null : viewer));
        }
        state.board = new int[game.board.size()];
        for (int i = 0; i < state.board.length; i++) state.board[i] = game.board.get(i);
        return state;
    }

    static PacketTableState blackjackState(BlackjackGame game, String name) {
        PacketTableState state = new PacketTableState();
        state.game = PacketTableState.BLACKJACK;
        state.phase = game.phase;
        state.revision = game.revision;
        state.result = game.result;
        for (int i = 0; i < 2; i++) {
            state.names.add(i == 0 ? name : "Dealer");
            state.chips.add(i == 0 ? game.chips : 0);
            state.wagers.add(i == 0 ? BlackjackGame.BET : 0);
            state.folded.add(false);
            state.bots.add(i == 1);
            state.hands.add(game.visibleHand(i == 1));
        }
        return state;
    }

    private static PacketTableState state(Session session, UUID viewer, boolean open, String error) {
        PacketTableState state;
        if (session.poker != null) state = pokerState(session.poker, viewer, session.watchers.contains(viewer));
        else if (session.blackjack != null) {
            ServerPlayer owner = player(session.owner);
            state = blackjackState(session.blackjack, owner == null ? "" : owner.getGameProfile().getName());
        } else {
            state = new PacketTableState();
            state.game = PacketTableState.SOLITAIRE;
            state.revision = session.solitaire.revision;
            state.moves = session.solitaire.moves;
            state.won = session.solitaire.won;
            state.canUndo = session.solitaire.canUndo();
            state.piles.addAll(session.solitaire.visiblePiles());
        }
        state.dim = session.dim;
        state.session = session.id;
        state.x = session.x;
        state.y = session.y;
        state.z = session.z;
        state.open = open;
        state.owner = viewer.equals(session.owner) && !session.watchers.contains(viewer);
        state.error = error == null ? "" : error;
        return state;
    }

    private static Session of(UUID id) {
        for (Session session : games.values()) if (session.viewers.contains(id)) return session;
        return null;
    }

    static void leave(UUID id) {
        Session session = of(id);
        if (session == null) return;
        session.viewers.remove(id);
        session.watchers.remove(id);
        if (session.poker != null) session.poker.leave(id);
        if (id.equals(session.owner)) {
            if (session.solitaire != null || session.blackjack != null) {
                end(session);
                return;
            }
            session.owner = null;
            for (UUID candidate : session.viewers) {
                if (!session.watchers.contains(candidate)) {
                    session.owner = candidate;
                    break;
                }
            }
            if (session.owner == null) {
                end(session);
                return;
            }
        }
        if (session.viewers.isEmpty()) end(session);
        else broadcast(session);
    }

    private static void end(Session session) {
        games.remove(key(session.dim, session.x, session.y, session.z));
        for (UUID id : session.viewers) {
            ServerPlayer player = player(id);
            if (player != null) closed(player, "cointcoregto.table.ended");
        }
    }

    static void removed(ResourceLocation dim, int x, int y, int z) {
        Session session = games.get(key(dim, x, y, z));
        if (session != null) end(session);
    }

    static void clear() {
        games.clear();
    }

    private static void broadcast(Session session) {
        for (UUID id : session.viewers) {
            ServerPlayer player = player(id);
            if (player != null) send(player, state(session, id, false, null));
        }
    }

    private static void send(ServerPlayer player, PacketTableState state) {
        CardNetwork.send(player, state);
    }

    private static void closed(ServerPlayer player, String error) {
        PacketTableState state = new PacketTableState();
        state.closed = true;
        state.error = error == null ? "" : error;
        send(player, state);
    }

    private static ServerPlayer player(UUID id) {
        return CardTables.player(id);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || games.isEmpty() || ++ticks % 5 != 0) return;
        long now = System.currentTimeMillis();
        for (Session session : new ArrayList<>(games.values())) {
            if (ticks % 20 == 0) {
                if (!exists(session.dim, session.x, session.y, session.z)) {
                    end(session);
                    continue;
                }
                for (UUID id : new ArrayList<>(session.viewers)) {
                    ServerPlayer player = player(id);
                    if (player == null || !session.watchers.contains(id)
                        && !near(player, session.dim, session.x, session.y, session.z)) {
                        leave(id);
                        if (player != null) closed(player, "cointcoregto.cards.error.walkedAway");
                    }
                }
            }
            if (games.containsValue(session) && session.poker != null && session.poker.tick(now)) broadcast(session);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        leave(event.getEntity().getUUID());
    }

    static void list(ServerPlayer viewer) {
        for (Map.Entry<String, Session> entry : games.entrySet()) {
            viewer.sendSystemMessage(CardTables.watchLink(entry.getKey()).append(" ")
                    .append(Component.translatable("cointcoregto.table.game." + entry.getValue().kind)));
        }
    }

    static boolean watch(ServerPlayer viewer, String key) {
        Session session = games.get(key);
        if (session == null) return false;
        if (viewer.getUUID().equals(session.owner) || session.poker != null && session.poker.seat(viewer.getUUID()) != null) {
            join(session, viewer, false);
            return true;
        }
        join(session, viewer, true);
        return true;
    }
}
