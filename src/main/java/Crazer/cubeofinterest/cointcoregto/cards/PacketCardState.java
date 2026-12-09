package Crazer.cubeofinterest.cointcoregto.cards;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;


/**
 * Server to client: a card table as one player may see it (his own hand only), or that he no longer sits at one.
 */
public class PacketCardState {

    public static final byte PHASE_NONE = 0, PHASE_LOBBY = 1, PHASE_PLAYING = 2;

    public long session;

    /** Open the table window (the player just used the table). */
    public boolean open;
    public byte phase;
    /** A translation key for what went wrong, or empty. */
    public String error = "";
    public boolean host;
    public boolean elimination;
    public boolean jumpIn, sevenZero, canJump;
    /** Seat choosing a hand after a seven, or -1. */
    public int swapping = -1;
    public int you = -1;
    public final List<String> names = new ArrayList<>();
    public final List<Integer> counts = new ArrayList<>();
    public final List<Boolean> bots = new ArrayList<>();
    public int turn = -1;
    public int direction = 1;
    public int top = -1;
    public int suit = -1;
    public boolean drew;
    public int msLeft;
    /** The table log's running line count. */
    public int logSeq;
    /** "Last card!" can be said now; said ahead; time left to say it after playing down to one. */
    public boolean callOpen, called;
    /** On my turn someone else has not said "last card" yet: pressing the button catches him. */
    public boolean canCatch;
    public int callMsLeft;
    public final List<Integer> hand = new ArrayList<>();
    public final List<Line> log = new ArrayList<>();

    /** A log line: what happened, who, and the card or count it was about. */
    public static final class Line {

        public final byte kind;
        public final String name;
        public final int card, suit;

        public Line(byte kind, String name, int card, int suit) {
            this.kind = kind;
            this.name = name;
            this.card = card;
            this.suit = suit;
        }
    }

    public PacketCardState() {}

    static PacketCardState closed(String error) {
        PacketCardState state = new PacketCardState();
        state.phase = PHASE_NONE;
        state.error = error == null ? "" : error;
        return state;
    }

    static PacketCardState of(CardGame game, UUID viewer, boolean open, String error) {
        PacketCardState state = new PacketCardState();
        state.session = game.session;
        state.open = open;
        state.error = error == null ? "" : error;
        state.phase = game.phase == CardGame.Phase.PLAYING ? PHASE_PLAYING : PHASE_LOBBY;
        state.host = viewer.equals(game.host);
        state.elimination = game.elimination;
        state.jumpIn = game.jumpIn;
        state.sevenZero = game.sevenZero;
        state.swapping = game.players.indexOf(game.pendingSwap);
        state.canJump = game.mayJump(viewer, game.top());
        state.logSeq = game.logSeq;
        state.you = game.players.indexOf(viewer);
        for (UUID p : game.players) {
            state.names.add(game.names.get(p));
            List<Integer> hand = game.hands.get(p);
            state.counts.add(hand == null ? 0 : hand.size());
            state.bots.add(game.bots.contains(p));
        }
        if (game.phase == CardGame.Phase.PLAYING) {
            state.turn = game.turn;
            state.direction = game.direction;
            state.top = game.top();
            state.suit = game.suit;
            state.drew = game.drew;
            long now = System.currentTimeMillis();
            state.msLeft = (int) Math.max(0, game.turnEndsAt - now);
            List<Integer> mine = game.hands.get(viewer);
            boolean pending = viewer.equals(game.pendingCall);
            state.called = game.called.contains(viewer);
            state.callMsLeft = pending ? (int) Math.max(0, game.callDeadline - now) : 0;
            state.canCatch = viewer.equals(game.current()) && game.canCatch(viewer);
            state.callOpen = pending || state.canCatch
                || viewer.equals(game.current()) && mine != null && mine.size() == 2 && !state.called;
            List<Integer> hand = game.hands.get(viewer);
            if (hand != null) {
                state.hand.addAll(hand);
            }
        }
        for (CardGame.Line line : game.log) {
            state.log.add(new Line(line.kind, line.name, line.card, line.suit));
        }
        return state;
    }

    private void read(FriendlyByteBuf buf) {
        session = buf.readLong();
        open = buf.readBoolean();
        phase = buf.readByte();
        error = buf.readUtf(512);
        host = buf.readBoolean();
        elimination = buf.readBoolean();
        you = buf.readByte();
        int players = buf.readUnsignedByte();
        if (players > 8) throw new IllegalArgumentException("Too many UNO seats");
        for (int i = 0; i < players; i++) {
            names.add(buf.readUtf(512));
            counts.add((int) buf.readShort());
            bots.add(buf.readBoolean());
        }
        turn = buf.readByte();
        direction = buf.readByte();
        top = buf.readShort();
        suit = buf.readByte();
        drew = buf.readBoolean();
        msLeft = buf.readInt();
        logSeq = buf.readInt();
        callOpen = buf.readBoolean();
        called = buf.readBoolean();
        canCatch = buf.readBoolean();
        callMsLeft = buf.readInt();
        int cards = buf.readUnsignedShort();
        if (cards > 108) throw new IllegalArgumentException("Too many UNO cards");
        for (int i = 0; i < cards; i++) {
            hand.add((int) buf.readUnsignedByte());
        }
        int lines = buf.readUnsignedByte();
        if (lines > 64) throw new IllegalArgumentException("Too many UNO log lines");
        for (int i = 0; i < lines; i++) {
            log.add(new Line(buf.readByte(), buf.readUtf(512), buf.readShort(), buf.readByte()));
        }
        jumpIn = buf.readBoolean();
        sevenZero = buf.readBoolean();
        canJump = buf.readBoolean();
        swapping = buf.readByte();
    }

    static PacketCardState decode(FriendlyByteBuf buf) {
        PacketCardState packet = new PacketCardState();
        packet.read(buf);
        return packet;
    }

    void encode(FriendlyByteBuf buf) {
        buf.writeLong(session);
        buf.writeBoolean(open);
        buf.writeByte(phase);
        buf.writeUtf(error, 512);
        buf.writeBoolean(host);
        buf.writeBoolean(elimination);
        buf.writeByte(you);
        buf.writeByte(names.size());
        for (int i = 0; i < names.size(); i++) {
            buf.writeUtf(names.get(i), 512);
            buf.writeShort(counts.get(i));
            buf.writeBoolean(bots.get(i));
        }
        buf.writeByte(turn);
        buf.writeByte(direction);
        buf.writeShort(top);
        buf.writeByte(suit);
        buf.writeBoolean(drew);
        buf.writeInt(msLeft);
        buf.writeInt(logSeq);
        buf.writeBoolean(callOpen);
        buf.writeBoolean(called);
        buf.writeBoolean(canCatch);
        buf.writeInt(callMsLeft);
        buf.writeShort(hand.size());
        for (int card : hand) {
            buf.writeByte(card);
        }
        buf.writeByte(log.size());
        for (Line line : log) {
            buf.writeByte(line.kind);
            buf.writeUtf(line.name, 512);
            buf.writeShort(line.card);
            buf.writeByte(line.suit);
        }
        buf.writeBoolean(jumpIn);
        buf.writeBoolean(sevenZero);
        buf.writeBoolean(canJump);
        buf.writeByte(swapping);
    }

}
