package Crazer.cubeofinterest.cointcoregto.cards.client;

import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;



import Crazer.cubeofinterest.cointcoregto.cards.CardNetwork;
import Crazer.cubeofinterest.cointcoregto.cards.Cards;
import Crazer.cubeofinterest.cointcoregto.cards.PacketCardAction;
import Crazer.cubeofinterest.cointcoregto.cards.PacketCardState;

/**
 * The card table window: the players sit around the table (you at the bottom, then left, top and right in turn order),
 * the draw pile and the top card in the middle, your hand below, and what happened in the corner. Played cards fly from
 * the player to the table and drawn cards from the pile to the player.
 */
public class GuiCardTable extends CardScreen {

    static final int[] SUIT_COLORS = { 0xFFC87533, 0xFF8A9BA8, 0xFF80C8F0, 0xFFDCA0F0 };
    private static final int WILD_COLOR = 0xFF2A2A2A;
    private static final int CARD_W = 26, CARD_H = 38, BIG_W = 44, BIG_H = 64, BACK_W = 14, BACK_H = 20;
    private static final int TURN_MS = 30_000;
    private static final int PULSE_MS = 520;

    private static final int B_START = 0, B_DRAW = 1, B_PASS = 2, B_LEAVE = 3, B_ADD_BOT = 4, B_REMOVE_BOT = 5,
        B_CALL = 6, B_MODE = 7, B_WATCH = 8, B_GAMES = 9, B_SUIT = 10, B_JUMP_IN = 15, B_SEVEN_ZERO = 16, B_SWAP = 20;

    /** A card on its way across the table. */
    private static final class Fly {

        final int card;
        final boolean back, landsOnTop;
        final float x0, y0, x1, y1;
        final long start;
        final int duration;

        Fly(int card, boolean back, boolean landsOnTop, float x0, float y0, float x1, float y1, long start,
            int duration) {
            this.card = card;
            this.back = back;
            this.landsOnTop = landsOnTop;
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.start = start;
            this.duration = duration;
        }
    }

    private static final class CardPulse {

        final int card;
        final long start;

        CardPulse(int card, long start) {
            this.card = card;
            this.start = start;
        }
    }

    private PacketCardState state;
    /** The hand index of the wild card waiting for a suit, or -1. */
    private int pickingFor = -1;
    private final List<Fly> flies = new ArrayList<>();
    private final List<CardPulse> pulses = new ArrayList<>();
    private final List<HandExchangeAnimation> exchanges = new ArrayList<>();
    /** The top card shown while played cards are still flying to the table. */
    private int shownTop;
    private long nextFlyAt;
    /** The turn order the arrows show: it flips when a reverse card lands, not when the server says so. */
    private int shownDirection = 1;
    private int pendingReverses;
    private long flashUntil;
    /** The arrows' angle and spin (radians, radians a second), eased toward the shown direction. */
    private double arrowAngle, arrowSpeed;
    private long lastFrame;
    private String winner = "";
    private long winnerFrom, winnerUntil;
    /** Sounds and speech bubbles waiting for their card to fly, by when. */
    private final List<long[]> cueTimes = new ArrayList<>();
    private final List<Runnable> cues = new ArrayList<>();
    /** "Last card!" bubbles over players, until when. */
    private final java.util.Map<String, Long> bubbles = new java.util.HashMap<>();

    private void cue(long at, Runnable action) {
        cueTimes.add(new long[] { at });
        cues.add(action);
    }

    /** Your turn begins: a ping once the cards before it have landed. */
    void cueYourTurn() {
        cue(Math.max(System.currentTimeMillis(), nextFlyAt), () -> ClientCards.sound("note.pling", 1.2F));
    }

    private void runCues(long now) {
        for (int i = 0; i < cues.size(); i++) {
            if (now >= cueTimes.get(i)[0]) {
                Runnable action = cues.remove(i);
                cueTimes.remove(i--);
                action.run();
            }
        }
    }

    public GuiCardTable(PacketCardState state) {
        super("cointcoregto.cards.title");
        this.state = state;
        this.shownTop = state.top;
    }

    void update(PacketCardState m) {
        PacketCardState old = state;
        shownTop = displayedTop();
        state = m;
        pickingFor = -1;
        animate(old, m);
        init();
    }

    private boolean myTurn() {
        return state.phase == PacketCardState.PHASE_PLAYING && state.turn == state.you;
    }

    // ---- seats

    /** Where seat {@code index} is drawn: you at the bottom, then clockwise in turn order. */
    private int[] seat(int index) {
        int n = state.names.size();
        int you = Math.max(0, state.you);
        int r = Math.floorMod(index - you, Math.max(1, n));
        int place; // 0 bottom, 1 left, 2 top, 3 right
        if (r == 0) {
            place = 0;
        } else if (n == 2) {
            place = 2;
        } else if (n == 3) {
            place = r == 1 ? 1 : 3;
        } else {
            place = r;
        }
        int cy = centerY();
        return switch (place) {
            case 1 -> new int[] { 70, cy };
            case 2 -> new int[] { width / 2, 36 };
            case 3 -> new int[] { width - 70, cy };
            default -> new int[] { width / 2, handTop() + CARD_H / 2 };
        };
    }

    private int centerY() {
        return height / 2 - 24;
    }

    private int seatOf(String name) {
        return state.names.indexOf(name);
    }

    private long msLeft() {
        return Math.max(0, state.msLeft - (System.currentTimeMillis() - ClientCards.receivedAt));
    }

    // ---- animations

    private String viewerName() {
        return state.you >= 0 && state.you < state.names.size() ? state.names.get(state.you) : "";
    }

    private HandExchangeAnimation exchangeFor(String player, long now) {
        for (HandExchangeAnimation exchange : exchanges) {
            if (now < exchange.end && exchange.involves(player)) return exchange;
        }
        return null;
    }

    private boolean handMoving() {
        return exchangeFor(viewerName(), System.currentTimeMillis()) != null;
    }

    private List<Integer> visibleHand() {
        HandExchangeAnimation exchange = exchangeFor(viewerName(), System.currentTimeMillis());
        return exchange == null ? state.hand : exchange.beforeHand;
    }

    private void clearMotion(PacketCardState snapshot) {
        flies.clear();
        pulses.clear();
        exchanges.clear();
        cues.clear();
        cueTimes.clear();
        bubbles.clear();
        pendingReverses = 0;
        flashUntil = 0;
        winnerUntil = 0;
        nextFlyAt = 0;
        shownTop = snapshot.top;
        shownDirection = snapshot.direction;
    }

    private int displayedTop() {
        for (Fly fly : flies) {
            if (fly.landsOnTop) {
                return shownTop;
            }
        }
        return state.top;
    }

    /** Turns the log lines new since the last state into cards flying, one move after another. */
    private void animate(PacketCardState old, PacketCardState m) {
        int fresh = Math.min(m.logSeq - old.logSeq, m.log.size());
        boolean changedTable = !old.names.equals(m.names) || old.you != m.you || m.logSeq < old.logSeq;
        if (fresh <= 0 || old.logSeq == 0 && old.log.isEmpty()) {
            if (changedTable) clearMotion(m);
            return;
        }
        long now = System.currentTimeMillis();
        boolean newRound = m.log.subList(m.log.size() - fresh, m.log.size())
            .stream()
            .anyMatch(line -> line.kind == 2);
        if (changedTable || newRound || m.logSeq - old.logSeq > m.log.size()) {
            clearMotion(m);
            for (int i = m.log.size() - fresh; i < m.log.size(); i++) {
                if (m.log.get(i).kind == 7) {
                    winner = m.log.get(i).name;
                    winnerFrom = now;
                    winnerUntil = now + 3500;
                    cue(now, () -> ClientCards.sound("random.levelup", 1F));
                }
            }
            return;
        }
        if (nextFlyAt > now + 5000) clearMotion(old);
        long at = Math.max(now, nextFlyAt);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < old.names.size(); i++) counts.put(old.names.get(i), old.counts.get(i));
        List<Integer> hand = new ArrayList<>(old.hand);
        String viewer = viewerName();
        int cx = width / 2, cy = centerY();
        float topX = cx + 6 + BIG_W / 2F, topY = cy;
        float deckX = cx - 6 - BIG_W / 2F, deckY = cy;
        for (int i = m.log.size() - fresh; i < m.log.size(); i++) {
            PacketCardState.Line line = m.log.get(i);
            int who = seatOf(line.name);
            switch (line.kind) {
                case 3 -> { // played
                    if (who < 0) {
                        break;
                    }
                    int[] from = seat(who);
                    counts.computeIfPresent(line.name, (name, count) -> Math.max(0, count - 1));
                    if (line.name.equals(viewer) && !hand.remove(Integer.valueOf(line.card)))
                        hand.remove(Integer.valueOf(-1));
                    flies.add(new Fly(line.card, false, true, from[0], from[1], topX, topY, at, 380));
                    cue(at, () -> ClientCards.sound("dig.cloth", 1.4F));
                    if (m.sevenZero && (Cards.value(line.card) == 0 || Cards.value(line.card) == 7)) {
                        pulses.add(new CardPulse(line.card, at + 380));
                        at += 380 + PULSE_MS;
                    } else if (Cards.value(line.card) == Cards.REVERSE) {
                        // The arrows turn round when the card lands.
                        pendingReverses++;
                        cue(at + 380, () -> {
                            pendingReverses--;
                            shownDirection = -shownDirection;
                            // A whip the other way, easing back to the usual spin.
                            arrowSpeed = shownDirection * 9;
                            flashUntil = System.currentTimeMillis() + 900;
                            ClientCards.sound("mob.bat.takeoff", 0.8F);
                        });
                        at += 700;
                    } else at += 380;
                }
                case 4, 9 -> { // drew, or missed saying "last card"
                    if (who < 0) {
                        break;
                    }
                    counts.computeIfPresent(line.name, (name, count) -> count + line.card);
                    if (line.name.equals(viewer)) for (int n = 0; n < line.card; n++) hand.add(-1);
                    if (line.kind == 9) {
                        cue(at, () -> ClientCards.sound("note.bass", 0.6F));
                        at += 250;
                    }
                    int[] to = seat(who);
                    int shown = Math.min(line.card, 6);
                    for (int c = 0; c < shown; c++) {
                        long when = at + c * 90L;
                        flies.add(new Fly(-1, true, false, deckX, deckY, to[0], to[1], when, 320));
                        cue(when, () -> ClientCards.sound("random.pop", 0.8F));
                    }
                    at += 150 + shown * 90L;
                }
                case 8, 10 -> { // "last card!", said or caught someone
                    String name = line.name;
                    cue(at, () -> {
                        bubbles.put(name, System.currentTimeMillis() + 2500);
                        ClientCards.sound("note.pling", 2F);
                    });
                }
                case 7 -> { // won
                    winner = line.name;
                    winnerFrom = at;
                    winnerUntil = at + 3500;
                    cue(at, () -> ClientCards.sound("random.levelup", 1F));
                }
                case 13, 14 -> {
                    HandExchangeAnimation exchange;
                    if (line.kind == 13) {
                        String[] names = line.name.split(" ↔ ", 2);
                        exchange = names.length == 2 ? HandExchangeAnimation.swap(names[0], names[1], counts, hand, at)
                            : null;
                    } else {
                        int direction = line.suit >= 0 && Math.abs(line.card) == 1 ? line.card : old.direction;
                        exchange = HandExchangeAnimation.rotate(m.names, direction, counts, hand, at);
                    }
                    if (exchange != null) {
                        exchanges.add(exchange);
                        exchange.applyCounts(counts);
                        // Intermediate hands in a batched update are not known; show backs, never invent faces.
                        if (exchange.involves(viewer))
                            hand = new ArrayList<>(java.util.Collections.nCopies(counts.get(viewer), -1));
                        cue(at, () -> ClientCards.sound("dig.cloth", 0.7F));
                        at = exchange.end;
                        cue(at, () -> ClientCards.sound("random.pop", 1.1F));
                    }
                }
                default -> {}
            }
        }
        nextFlyAt = at;
    }

    // ---- buttons

    @Override
    public void init() {
        resetButtons();
        int y = height - 26;
        int cx = width / 2;
        int actionWidth = Math.min(100, (width - 24) / 4);
        int actionStart = (width - 4 * actionWidth - 15) / 2;
        int suitWidth = Math.min(80, (width - 20) / 4);
        if (state.swapping >= 0 && state.swapping == state.you) {
            int row = 0;
            for (int i = 0; i < state.names.size(); i++) {
                if (i == state.you) continue;
                addCardButton(
                    new CardButton(
                        B_SWAP + i,
                        cx - 105,
                        height / 2 + 18 + row++ * 22,
                        210,
                        20,
                        state.names.get(i) + " (" + state.counts.get(i) + ")"));
            }
            addCardButton(new CardButton(B_LEAVE, cx - 50, y, 100, 20, tr("cointcoregto.cards.leave")));
            updateActionAvailability();
            return;
        }
        if (pickingFor >= 0) {
            for (int s = 0; s < Cards.SUITS; s++) {
                addCardButton(new CardButton(B_SUIT + s, cx - 2 * (suitWidth + 4) + s * (suitWidth + 4), height / 2 + 30, suitWidth, 20, suitName(s)));
            }
            addCardButton(new CardButton(B_SUIT + 4, cx - 40, height / 2 + 54, 80, 20, tr("cointcoregto.cards.cancel")));
            return;
        }
        if (state.phase == PacketCardState.PHASE_LOBBY) {
            CardButton start = new CardButton(B_START, cx - 105, y, 100, 20, tr("cointcoregto.cards.start"));
            start.active = state.host && state.names.size() >= 2;
            addCardButton(start);
            if (state.host) {
                addCardButton(
                    new CardButton(B_JUMP_IN, cx - 105, centerY() + 24, 210, 20, ruleLabel("jumpIn", state.jumpIn)));
                addCardButton(
                    new CardButton(
                        B_SEVEN_ZERO,
                        cx - 105,
                        centerY() + 48,
                        210,
                        20,
                        ruleLabel("sevenZero", state.sevenZero)));
                addCardButton(
                    new CardButton(
                        B_MODE,
                        cx - 105,
                        y - 48,
                        210,
                        20,
                        tr(state.elimination ? "cointcoregto.cards.mode.elimination" : "cointcoregto.cards.mode.normal")));
                CardButton add = new CardButton(B_ADD_BOT, cx - 105, y - 24, 100, 20, tr("cointcoregto.cards.addBot"));
                add.active = state.names.size() < 4;
                addCardButton(add);
                CardButton remove = new CardButton(
                    B_REMOVE_BOT,
                    cx + 5,
                    y - 24,
                    100,
                    20,
                    tr("cointcoregto.cards.removeBot"));
                remove.active = state.bots.contains(true);
                addCardButton(remove);
            }
        } else {
            CardButton draw = new CardButton(B_DRAW, actionStart, y, actionWidth, 20, tr("cointcoregto.cards.draw"));
            draw.active = myTurn() && state.swapping < 0 && !state.drew;
            addCardButton(draw);
            CardButton pass = new CardButton(B_PASS, actionStart + actionWidth + 5, y, actionWidth, 20, tr("cointcoregto.cards.pass"));
            pass.active = myTurn() && state.swapping < 0 && state.drew;
            addCardButton(pass);
            String label = state.canCatch ? "§6§l" + tr("cointcoregto.cards.catch")
                : state.called ? "§a✔ " + tr("cointcoregto.cards.call")
                    : state.callMsLeft > 0 ? "§c§l" + tr("cointcoregto.cards.call") : tr("cointcoregto.cards.call");
            CardButton call = new CardButton(B_CALL, actionStart + 2 * (actionWidth + 5), y, actionWidth, 20, label);
            call.active = state.callOpen;
            addCardButton(call);
        }
        addCardButton(
            new CardButton(
                B_LEAVE,
                state.phase == PacketCardState.PHASE_LOBBY ? cx + 5 : actionStart + 3 * (actionWidth + 5),
                y,
                state.phase == PacketCardState.PHASE_LOBBY ? 100 : actionWidth,
                20,
                tr("cointcoregto.cards.leave")));
        if (state.you >= 0) addCardButton(new CardButton(B_WATCH, width - 110, 5, 105, 20, I18n.get("cointcoregto.cards.watch")));
        addCardButton(new CardButton(B_GAMES, 5, 5, 105, 20, I18n.get("cointcoregto.cards.games")));
        updateActionAvailability();
    }

    private void updateActionAvailability() {
        boolean moving = handMoving();
        for (CardButton button : buttons) {
            if (button.id == B_DRAW) button.active = myTurn() && state.swapping < 0 && !state.drew && !moving;
            else if (button.id == B_PASS) button.active = myTurn() && state.swapping < 0 && state.drew && !moving;
            else if (button.id >= B_SWAP && button.id < B_SWAP + 4) button.active = !moving;
        }
    }

    @Override
    protected void actionPerformed(CardButton button) {
        if (button.id >= B_SWAP && button.id < B_SWAP + 4) {
            send(PacketCardAction.SWAP, button.id - B_SWAP, 0);
            return;
        }
        if (button.id >= B_SUIT && button.id <= B_SUIT + Cards.SUITS) {
            int suit = button.id - B_SUIT;
            int index = pickingFor;
            pickingFor = -1;
            if (suit < Cards.SUITS && index >= 0) {
                send(PacketCardAction.PLAY, index, suit);
            }
            init();
            return;
        }
        switch (button.id) {
            case B_GAMES -> {
                minecraft.setScreen(null);
                if (minecraft.getConnection() != null) minecraft.getConnection().sendCommand("cards");
            }
            case B_MODE -> send(PacketCardAction.MODE, 0, 0);
            case B_JUMP_IN -> send(PacketCardAction.JUMP_IN, 0, 0);
            case B_SEVEN_ZERO -> send(PacketCardAction.SEVEN_ZERO, 0, 0);
            case B_WATCH -> send(PacketCardAction.WATCH, 0, 0);
            case B_START -> send(PacketCardAction.START, 0, 0);
            case B_DRAW -> send(PacketCardAction.DRAW, 0, 0);
            case B_PASS -> send(PacketCardAction.PASS, 0, 0);
            case B_CALL -> send(PacketCardAction.CALL, 0, 0);
            case B_ADD_BOT -> send(PacketCardAction.ADD_BOT, 0, 0);
            case B_REMOVE_BOT -> send(PacketCardAction.REMOVE_BOT, 0, 0);
            case B_LEAVE -> {
                send(PacketCardAction.LEAVE, 0, 0);
                minecraft.setScreen(null);
            }
            default -> {}
        }
    }

    private void send(int action, int index, int suit) {
        if (CardNetwork.supports(ClientCards.connection()))
            CardNetwork.send(new PacketCardAction(state.session, action, index, suit, state.logSeq));
    }

    // ---- your hand

    private int handStep() {
        int n = Math.max(1, visibleHand().size());
        return Math.max(8, Math.min(CARD_W + 3, (width - 180 - CARD_W) / n));
    }

    private int handLeft() {
        int n = visibleHand().size();
        return width / 2 - ((n - 1) * handStep() + CARD_W) / 2;
    }

    private int handTop() {
        return height - 34 - CARD_H - 8;
    }

    /** The hand card under the mouse (the rightmost drawn one wins where they overlap), or -1. */
    private int cardAt(int mx, int my) {
        if (handMoving()) return -1;
        int top = handTop();
        for (int i = state.hand.size() - 1; i >= 0; i--) {
            int left = handLeft() + i * handStep();
            int lift = liftOf(i) ? -6 : 0;
            if (mx >= left && mx < left + CARD_W && my >= top + lift && my < top + lift + CARD_H) {
                return i;
            }
        }
        return -1;
    }

    private boolean canPlay(int index) {
        if (state.phase != PacketCardState.PHASE_PLAYING || state.you < 0
            || state.swapping >= 0
            || handMoving()
            || index < 0
            || index >= state.hand.size()) {
            return false;
        }
        if (!myTurn()) return state.canJump && Cards.identicalForJump(state.hand.get(index), state.top);
        if (state.drew && index != state.hand.size() - 1) {
            return false;
        }
        return Cards.playable(state.hand.get(index), state.top, state.suit);
    }

    private boolean liftOf(int index) {
        return pickingFor < 0 && canPlay(index);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        int mx = (int) mouseX, my = (int) mouseY;
        if (button != 0 || pickingFor >= 0 || state.swapping >= 0) {
            return false;
        }
        int index = cardAt(mx, my);
        if (index >= 0 && canPlay(index)) {
            if (Cards.isWild(state.hand.get(index))) {
                pickingFor = index;
                init();
            } else {
                send(PacketCardAction.PLAY, index, -1);
            }
            return true;
        }
        return false;
    }

    // ---- drawing

    @Override
    protected void renderTable(int mx, int my, float partial) {
        renderBackground(graphics);
        if (state.you < 0) graphics.drawCenteredString(font, I18n.get("cointcoregto.table.spectator"), width / 2, 8, 0xDDDDDD);
        long now = System.currentTimeMillis();
        pulses.removeIf(pulse -> now >= pulse.start + PULSE_MS);
        exchanges.removeIf(exchange -> now >= exchange.end);
        runCues(now);
        updateActionAvailability();
        drawLog();
        for (int i = 0; i < state.names.size(); i++) {
            if (i != state.you) {
                drawSeat(i, now);
            }
        }
        if (state.phase == PacketCardState.PHASE_LOBBY) {
            String wait = state.names.size() < 2 ? tr("cointcoregto.cards.waiting")
                : state.host ? tr("cointcoregto.cards.youStart") : tr("cointcoregto.cards.hostStarts");
            graphics.drawCenteredString(font, wait, width / 2, centerY(), 0xDDDDDD);
            if (!state.host) {
                graphics.drawCenteredString(
                    font,
                    ruleLabel("jumpIn", state.jumpIn),
                    width / 2,
                    centerY() + 28,
                    0xAAAAAA);
                graphics.drawCenteredString(
                    font,
                    ruleLabel("sevenZero", state.sevenZero),
                    width / 2,
                    centerY() + 42,
                    0xAAAAAA);
            }
        } else {
            drawTable();
            drawHand(mx, my, now);
        }
        drawFlies(now);
        drawCardPulses(now);
        drawExchanges(now);
        for (int i = 0; i < state.names.size(); i++) {
            Long until = bubbles.get(state.names.get(i));
            if (until != null && now < until) {
                int[] at = seat(i);
                bubble(at[0], i == state.you ? handTop() - 36 : at[1] - 38);
            }
        }
        if (now >= winnerFrom && now < winnerUntil) {
            drawBanner(now);
        }
        if (pickingFor >= 0) {
            graphics.fill(width / 2 - 172, height / 2 + 14, width / 2 + 172, height / 2 + 80, 0xE0101010);
            graphics.drawCenteredString(font, tr("cointcoregto.cards.pickSuit"), width / 2, height / 2 + 18, 0xFFFF55);
        }
        if (state.swapping >= 0) {
            boolean choosing = state.swapping == state.you;
            String text = choosing ? tr("cointcoregto.cards.pickPlayer") + " §7" + (msLeft() + 999) / 1000 + "s"
                : I18n.get("cointcoregto.cards.choosingPlayer", state.names.get(state.swapping));
            int panel = choosing ? 224 : Math.min(width - 16, Math.max(224, font.width(text) + 16));
            int bottom = height / 2 + (choosing ? 20 + 22 * (state.names.size() - 1) : 18);
            graphics.fill(width / 2 - panel / 2, height / 2, width / 2 + panel / 2, bottom, 0xF0101010);
            graphics.drawCenteredString(font, text, width / 2, height / 2 + 4, 0xFFFF55);
        }
        renderWidgets(mx, my, partial);

        int hover = pickingFor < 0 && state.swapping < 0 && state.phase == PacketCardState.PHASE_PLAYING
            ? cardAt(mx, my)
            : -1;
        if (hover >= 0) {
            List<String> tip = new ArrayList<>();
            tip.add(cardName(state.hand.get(hover)));
            if (!myTurn() && canPlay(hover)) tip.add("§e" + tr("cointcoregto.cards.jumpNow"));
            drawHoveringText(tip, mx, my, font);
        }
        drawRuleTooltip(mx, my);
    }

    private void drawRuleTooltip(int mx, int my) {
        if (state.phase != PacketCardState.PHASE_LOBBY) return;
        for (CardButton button : buttons) {
            if (!button.visible || mx < button.getX()
                || my < button.getY()
                || mx >= button.getX() + button.getWidth()
                || my >= button.getY() + button.getHeight()) continue;
            String[] keys = switch (button.id) {
                case B_JUMP_IN -> new String[] { "rule.jumpIn", "rule.jumpIn.tip1", "rule.jumpIn.tip2" };
                case B_SEVEN_ZERO -> new String[] { "rule.sevenZero", "rule.sevenZero.tip1", "rule.sevenZero.tip2",
                    "rule.sevenZero.tip3" };
                case B_MODE -> new String[] { "mode.title", "mode.normalTip", "mode.eliminationTip" };
                default -> null;
            };
            if (keys == null) continue;
            // Fit the side with more room: vanilla tooltip placement otherwise clips wide text near the centre.
            int wrapWidth = Math.max(80, Math.min(240, Math.max(mx - 20, width - mx - 20)));
            List<String> tip = new ArrayList<>();
            for (int i = 0; i < keys.length; i++) {
                tip.addAll(
                    wrap(font, 
                        (i == 0 ? "§e" : "§7") + tr("cointcoregto.cards." + keys[i]),
                        wrapWidth));
            }
            drawHoveringText(tip, mx, my, font);
            return;
        }
    }

    /** Another player's place: name, cards face down, and when it is his turn a blinking frame and his time. */
    private void drawSeat(int index, long now) {
        int[] at = seat(index);
        int sx = at[0], sy = at[1];
        boolean turn = state.phase == PacketCardState.PHASE_PLAYING && index == state.turn;
        String name = state.names.get(index);
        HandExchangeAnimation exchange = exchangeFor(name, now);
        int count = state.phase == PacketCardState.PHASE_PLAYING
            ? exchange == null ? state.counts.get(index) : exchange.beforeCounts.get(name)
            : 0;
        if (turn) {
            int glow = 0x50 + (int) (0x50 * (0.5 + 0.5 * Math.sin(now / 160.0)));
            frame(sx - 48, sy - 26, sx + 48, sy + 22, (glow << 24) | 0xFFDD33);
            graphics.fill(sx - 47, sy - 25, sx + 47, sy + 21, 0x40000000);
        }
        String color = turn ? "§e" : state.bots.get(index) ? "§b" : "§f";
        String label = (turn ? "▶ " : "") + color
            + name
            + (state.phase == PacketCardState.PHASE_PLAYING ? " §7(" + count + ")" : "");
        graphics.drawCenteredString(font, label, sx, sy - 22, 0xFFFFFF);
        int shown = exchange != null && now >= exchange.start ? 0 : Math.min(count, 8);
        int step = 5;
        int left = sx - ((shown - 1) * step + BACK_W) / 2;
        for (int c = 0; c < shown; c++) {
            drawBack(graphics, font, left + c * step, sy - 10, BACK_W, BACK_H, false);
        }
        if (turn) {
            timeBar(sx - 40, sy + 15, 80);
        }
    }

    /** A "Last card!" speech bubble centered on x. */
    private void bubble(int x, int y) {
        String text = "§l" + tr("cointcoregto.cards.call");
        int w = font.width(text) + 10;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 250);
        graphics.fill(x - w / 2 - 1, y - 1, x + w / 2 + 1, y + 15, 0xFF000000);
        graphics.fill(x - w / 2, y, x + w / 2, y + 14, 0xFFFFF4C0);
        graphics.fill(x - 3, y + 14, x + 3, y + 17, 0xFFFFF4C0);
        graphics.drawString(font, text, x - font.width(text) / 2, y + 3, 0xC03000);
        graphics.pose().popPose();
    }

    private void timeBar(int x, int y, int w) {
        long left = msLeft();
        int filled = (int) (w * Math.min(1F, left / (float) TURN_MS));
        graphics.fill(x, y, x + w, y + 3, 0xFF202020);
        graphics.fill(x, y, x + filled, y + 3, left <= 10_000 ? 0xFFE04040 : 0xFFFFDD33);
    }

    private void frame(int x0, int y0, int x1, int y1, int argb) {
        graphics.fill(x0, y0, x1, y0 + 1, argb);
        graphics.fill(x0, y1 - 1, x1, y1, argb);
        graphics.fill(x0, y0, x0 + 1, y1, argb);
        graphics.fill(x1 - 1, y0, x1, y1, argb);
    }

    private void drawLog() {
        int w = 140;
        int x = 8, y = 8;
        graphics.drawString(font, tr("cointcoregto.cards.log"), x, y, 0xAAAAAA);
        y += 11;
        for (PacketCardState.Line line : state.log) {
            for (Object part : wrap(font, logLine(line), w)) {
                graphics.drawString(font, (String) part, x, y, 0xDDDDDD);
                y += 9;
            }
        }
    }

    /** Four arrows circling the piles the way the turn goes; on a reverse they flash, slow down and turn round. */
    private void drawArrows(long now) {
        if (pendingReverses == 0) {
            shownDirection = state.direction;
        }
        float dt = lastFrame == 0 ? 0 : Math.min(0.1F, (now - lastFrame) / 1000F);
        lastFrame = now;
        double target = shownDirection * 1.2;
        arrowSpeed += (target - arrowSpeed) * Math.min(1, dt * 1.8);
        arrowAngle += arrowSpeed * dt;

        int cx = width / 2, cy = centerY();
        double rx = 92, ry = 60;
        boolean flash = now < flashUntil;
        int alpha = flash ? 0xFF : 0xA0;
        int rgb = flash && now / 90 % 2 == 0 ? 0xFFFFFF : 0xFFDD33;
        // The heads point the way the turn goes; on a reverse they flip at once and the spin whips round.
        int head = shownDirection;

        for (int k = 0; k < 4; k++) {
            double angle = arrowAngle + k * Math.PI / 2;
            float rotation = (float) Math.toDegrees(Math.atan2(head * Math.cos(angle) * ry, -head * Math.sin(angle) * rx));
            graphics.pose().pushPose();
            graphics.pose().translate(cx + Math.cos(angle) * rx, cy + Math.sin(angle) * ry, 0);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(rotation));
            graphics.drawCenteredString(font, "»", 0, -4, alpha << 24 | rgb);
            graphics.pose().popPose();
        }
    }

    private void drawTable() {
        int cx = width / 2, cy = centerY(), top = cy - BIG_H / 2;
        drawArrows(System.currentTimeMillis());
        drawBack(graphics, font, cx - BIG_W - 6, top, BIG_W, BIG_H, true);
        int shown = displayedTop();
        if (shown >= 0) {
            // A wild card takes the colour of the suit chosen for it once it has landed.
            int chosen = shown == state.top ? state.suit : -1;
            drawCard(graphics, font, shown, cx + 6, top, BIG_W, BIG_H, 2.5F, false, chosen);
        }
        int textY = top + BIG_H + 6;
        if (state.suit >= 0 && state.suit < Cards.SUITS) {
            String suit = tr("cointcoregto.cards.suitNow") + " " + suitName(state.suit);
            graphics.drawCenteredString(font, suit, cx, textY, SUIT_COLORS[state.suit] & 0xFFFFFF);
        }
    }

    private void drawHand(int mx, int my, long now) {
        HandExchangeAnimation exchange = exchangeFor(viewerName(), now);
        if (exchange != null && now >= exchange.start) {
            graphics.drawCenteredString(
                font,
                "§b" + tr("cointcoregto.cards.exchanging"),
                width / 2,
                handTop() + 12,
                0xFFFFFF);
            return;
        }
        List<Integer> hand = visibleHand();
        int hover = pickingFor < 0 && state.swapping < 0 ? cardAt(mx, my) : -1;
        int top = handTop();
        if (myTurn() && state.swapping < 0) {
            int n = hand.size();
            int x0 = handLeft() - 8, x1 = handLeft() + (n - 1) * handStep() + CARD_W + 8;
            int glow = 0x60 + (int) (0x60 * (0.5 + 0.5 * Math.sin(now / 160.0)));
            frame(x0, top - 22, x1, top + CARD_H + 6, (glow << 24) | 0xFFDD33);
            String text = "§e▶ " + tr("cointcoregto.cards.yourTurn") + " §7" + (msLeft() + 999) / 1000 + "s";
            if (state.drew) {
                text += "  §8" + tr("cointcoregto.cards.playOrPass");
            }
            graphics.drawCenteredString(font, text, width / 2, top - 19, 0xFFFFFF);
            timeBar(width / 2 - 40, top - 9, 80);
        } else if (state.canJump && state.hand.stream()
            .anyMatch(card -> Cards.identicalForJump(card, state.top))) {
                graphics.drawCenteredString(
                    font,
                    "§e" + tr("cointcoregto.cards.jumpNow"),
                    width / 2,
                    top - 19,
                    0xFFFFFF);
            }
        long callLeft = state.callMsLeft - (now - ClientCards.receivedAt);
        if (state.callMsLeft > 0 && callLeft > 0) {
            // Played down to one card without saying so: a few seconds to press the button.
            boolean blink = now / 250 % 2 == 0;
            String text = (blink ? "§c§l" : "§6§l") + I18n.get("cointcoregto.cards.callNow", String.format("%.1f", callLeft / 1000F));
            graphics.drawCenteredString(font, text, width / 2, top - 32, 0xFFFFFF);
        }
        for (int i = 0; i < hand.size(); i++) {
            int left = handLeft() + i * handStep();
            boolean playable = liftOf(i);
            int y = top - (playable ? 6 : 0) - (i == hover ? 2 : 0);
            int chosen = i == pickingFor ? hoveredSuit(mx, my) : -1;
            if (hand.get(i) < 0) {
                drawBack(graphics, font, left, y, CARD_W, CARD_H, false);
                continue;
            }
            drawCard(graphics, font,
                hand.get(i),
                left,
                y,
                CARD_W,
                CARD_H,
                1.5F,
                state.swapping >= 0 || myTurn() && !playable,
                chosen);
            if (playable) {
                graphics.fill(left, y + CARD_H, left + CARD_W, y + CARD_H + 2, 0xFFFFFF55);
            }
        }
    }

    private void drawFlies(long now) {
        for (Iterator<Fly> it = flies.iterator(); it.hasNext();) {
            Fly fly = it.next();
            if (now < fly.start) {
                continue;
            }
            float t = (now - fly.start) / (float) fly.duration;
            if (t >= 1) {
                if (fly.landsOnTop) {
                    shownTop = fly.card;
                }
                it.remove();
                continue;
            }
            float e = 1 - (1 - t) * (1 - t) * (1 - t);
            float x = fly.x0 + (fly.x1 - fly.x0) * e, y = fly.y0 + (fly.y1 - fly.y0) * e;
            if (fly.back) {
                drawBack(graphics, font, (int) x - BACK_W / 2, (int) y - BACK_H / 2, BACK_W, BACK_H, false);
            } else {
                int w = (int) (CARD_W + (BIG_W - CARD_W) * e), h = (int) (CARD_H + (BIG_H - CARD_H) * e);
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 200);
                drawCard(fly.card, (int) x - w / 2, (int) y - h / 2, w, h, e > 0.5F, false);
                graphics.pose().popPose();
            }
        }
    }

    /** A coloured 0/7 grows out of the landed card, then settles before the hands travel. */
    private void drawCardPulses(long now) {
        float cx = width / 2F + 6 + BIG_W / 2F, cy = centerY();
        for (CardPulse pulse : pulses) {
            if (now < pulse.start || now >= pulse.start + PULSE_MS) continue;
            float t = (now - pulse.start) / (float) PULSE_MS;
            float beat = (float) Math.sin(Math.PI * t);
            int color = SUIT_COLORS[Cards.suit(pulse.card)] & 0xFFFFFF;
            graphics.pose().pushPose();
            graphics.pose().translate(cx, cy, 220);
            graphics.pose().scale(1 + 0.35F * beat, 1 + 0.35F * beat, 1);
            frame(-BIG_W / 2 - 4, -BIG_H / 2 - 4, BIG_W / 2 + 4, BIG_H / 2 + 4, ((int) (210 * beat) << 24) | color);
            drawCard(graphics, font, pulse.card, -BIG_W / 2, -BIG_H / 2, BIG_W, BIG_H, 2.5F, false);
            graphics.pose().popPose();
            int alpha = (int) (230 * beat);
            if (alpha < 6) continue;
            String number = String.valueOf(Cards.value(pulse.card));
            for (int i = 0; i < Cards.SUITS; i++) {
                double angle = i * Math.PI / 2 + t * 0.8;
                float radius = 32 + 22 * HandExchangeAnimation.ease(t);
                float x = cx + (float) Math.cos(angle) * radius;
                float y = cy + (float) Math.sin(angle) * radius - 10 * t;
                graphics.pose().pushPose();
                graphics.pose().translate(x, y, 225);
                graphics.pose().scale(1 + beat * 0.5F, 1 + beat * 0.5F, 1);
                graphics.drawString(font, 
                    number,
                    -font.width(number) / 2,
                    -4,
                    (alpha << 24) | (SUIT_COLORS[i] & 0xFFFFFF));
                graphics.pose().popPose();
            }
        }
    }

    /** Closed fans fly on separate curved paths; only their already public sizes are labelled. */
    private void drawExchanges(long now) {
        for (HandExchangeAnimation exchange : exchanges) {
            if (now < exchange.start || now >= exchange.end) continue;
            for (HandExchangeAnimation.Transfer transfer : exchange.transfers) {
                int from = seatOf(transfer.from), to = seatOf(transfer.to);
                if (from < 0 || to < 0 || transfer.shown() == 0) continue;
                int[] a = seat(from), b = seat(to);
                for (int i = 0; i < transfer.shown(); i++) {
                    float progress = HandExchangeAnimation.progress(now, exchange.start, i);
                    float[] at = HandExchangeAnimation.position(
                        progress,
                        a[0],
                        a[1],
                        b[0],
                        b[1],
                        width / 2F,
                        centerY(),
                        exchange.rotation,
                        state.names.size());
                    float spread = (i - (transfer.shown() - 1) / 2F) * 3;
                    graphics.pose().pushPose();
                    graphics.pose().translate(at[0] + spread, at[1], 230 + i);
                    graphics.pose().mulPose(Axis.ZP.rotationDegrees(spread * 2 + (float) Math.sin(Math.PI * progress) * 12));
                    drawBack(graphics, font, -BACK_W / 2, -BACK_H / 2, BACK_W, BACK_H, false);
                    graphics.pose().popPose();
                    if (i == transfer.shown() - 1) {
                        graphics.drawString(font, 
                            String.valueOf(transfer.count),
                            (int) at[0] + 14,
                            (int) at[1] - 16,
                            0xBFEFFF);
                    }
                }
            }
        }
    }

    private void drawBanner(long now) {
        String text = I18n.get("cointcoregto.cards.log.win", winner);
        int cy = centerY() - 10;
        graphics.fill(0, cy - 16, width, cy + 20, 0xC0201000);
        graphics.pose().pushPose();
        graphics.pose().translate(width / 2F, cy, 300);
        float pulse = 2.5F + 0.15F * (float) Math.sin(now / 120.0);
        graphics.pose().scale(pulse, pulse, 1);
        graphics.drawString(font, text, -font.width(text) / 2, -4, 0xFFCC33);
        graphics.pose().popPose();
    }

    static void drawBack(GuiGraphics graphics, Font font, int x, int y, int w, int h, boolean mark) {
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        graphics.fill(x, y, x + w, y + h, 0xFF4A2E1A);
        graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF6B4226);
        if (mark) {
            graphics.drawString(font, "CC", x + w / 2 - font.width("CC") / 2, y + h / 2 - 4, 0xD8B070);
        }
    }

    private void drawCard(int card, int x, int y, int w, int h, boolean big, boolean dim) {
        drawCard(graphics, font, card, x, y, w, h, big ? 2.5F : 1.5F, dim);
    }

    /** The suit button under the mouse while choosing a suit for a wild card, or -1. */
    private int hoveredSuit(int mx, int my) {
        for (CardButton b : buttons) {
            int s = b.id - B_SUIT;
            if (s >= 0 && s < Cards.SUITS
                && mx >= b.getX()
                && my >= b.getY()
                && mx < b.getX() + b.getWidth()
                && my < b.getY() + b.getHeight()) {
                return s;
            }
        }
        return -1;
    }

    /** A card face; also drawn by the on-screen hand. */
    static void drawCard(GuiGraphics graphics, Font font, int card, int x, int y, int w, int h, float scale, boolean dim) {
        drawCard(graphics, font, card, x, y, w, h, scale, dim, -1);
    }

    /** A card face; a wild card with a chosen suit (0..3) is painted in that suit's colour. */
    static void drawCard(GuiGraphics graphics, Font font, int card, int x, int y, int w, int h, float scale, boolean dim,
        int chosen) {
        int suit = Cards.suit(card);
        boolean painted = Cards.isWild(card) && chosen >= 0 && chosen < Cards.SUITS;
        int color = suit < Cards.SUITS ? SUIT_COLORS[suit] : painted ? SUIT_COLORS[chosen] : WILD_COLOR;
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        graphics.fill(x, y, x + w, y + h, 0xFFF4F0E6);
        graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, color);
        if (Cards.isWild(card) && !painted) {
            // Four suit stripes so a wild card looks like it can be any suit.
            int stripe = (h - 8) / 4;
            for (int s = 0; s < Cards.SUITS; s++) {
                graphics.fill(x + 4, y + 4 + s * stripe, x + 7, y + 4 + (s + 1) * stripe, SUIT_COLORS[s]);
            }
        }
        String label = shortLabel(card);
        if (scale > 1.2F) {
            graphics.drawString(font, label, x + 3, y + 3, 0xFFFFFF);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x + w / 2F, y + h / 2F, 0);
        graphics.pose().scale(scale, scale, 1);
        int lw = font.width(label);
        graphics.drawString(font, label, -lw / 2, -4, 0xFFFFFF);
        graphics.pose().popPose();
        if (dim) {
            graphics.fill(x, y, x + w, y + h, 0x80000000);
        }
    }

    // ---- text

    static String tr(String key) {
        return I18n.get(key);
    }

    private static String ruleLabel(String key, boolean enabled) {
        return tr("cointcoregto.cards.rule." + key) + ": " + tr("cointcoregto.cards.rule." + (enabled ? "on" : "off"));
    }

    static String suitName(int suit) {
        return tr("cointcoregto.cards.suit." + suit);
    }

    static String shortLabel(int card) {
        int value = Cards.value(card);
        return switch (value) {
            case Cards.SKIP -> "Ø";
            case Cards.REVERSE -> "«»";
            case Cards.DRAW_TWO -> "+2";
            case Cards.WILD -> "*";
            case Cards.WILD_DRAW_FOUR -> "+4";
            default -> String.valueOf(value);
        };
    }

    static String cardName(int card) {
        int value = Cards.value(card);
        String name = value < 10 ? String.valueOf(value) : tr("cointcoregto.cards.value." + value);
        return Cards.isWild(card) ? name : suitName(Cards.suit(card)) + " " + name;
    }

    private static String logLine(PacketCardState.Line line) {
        String who = "§f" + line.name + "§7";
        return switch (line.kind) {
            case 0 -> I18n.get("cointcoregto.cards.log.join", who);
            case 1 -> I18n.get("cointcoregto.cards.log.leave", who);
            case 2 -> I18n.get("cointcoregto.cards.log.start", who);
            case 3 -> line.suit >= 0 && line.suit < Cards.SUITS
                ? I18n.get(
                    "cointcoregto.cards.log.playWild",
                    who,
                    cardName(line.card),
                    suitName(line.suit))
                : I18n.get("cointcoregto.cards.log.play", who, cardName(line.card));
            case 4 -> I18n.get("cointcoregto.cards.log.draw", who, line.card);
            case 5 -> I18n.get("cointcoregto.cards.log.pass", who);
            case 6 -> I18n.get("cointcoregto.cards.log.timeout", who);
            case 7 -> "§6" + I18n.get("cointcoregto.cards.log.win", line.name);
            case 11 -> "§c" + I18n.get("cointcoregto.cards.log.eliminate", line.name, line.card);
            case 8 -> "§e" + I18n.get("cointcoregto.cards.log.call", line.name);
            case 9 -> "§c"
                + I18n.get("cointcoregto.cards.log.missed", line.name, line.card);
            case 10 -> "§6" + I18n.get("cointcoregto.cards.log.caught", line.name);
            case 12 -> "§e" + I18n.get("cointcoregto.cards.log.jump", line.name);
            case 13 -> "§b" + I18n.get("cointcoregto.cards.log.swap", line.name);
            case 14 -> "§b" + I18n.get("cointcoregto.cards.log.rotate", line.name);
            default -> "";
        };
    }

}
