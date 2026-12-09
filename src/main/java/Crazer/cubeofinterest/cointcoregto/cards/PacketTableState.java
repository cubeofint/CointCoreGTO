package Crazer.cubeofinterest.cointcoregto.cards;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;


/** Per-viewer snapshot. Covered solitaire, private poker and hidden dealer cards are never encoded. */
public class PacketTableState {

    public static final int SOLITAIRE = 1, POKER = 2, MENU = 3, BLACKJACK = 4;
    public int game = MENU, x, y, z, revision, phase, you = -1, turn = -1, dealer = -1;
    public ResourceLocation dim;
    public long session;
    public int pot, call, minRaise, maxRaise, msLeft, moves;
    public boolean open, closed, owner, canUndo, won, canRaise;
    public String error = "", result = "";
    public final List<String> names = new ArrayList<>();
    public final List<Integer> chips = new ArrayList<>(), wagers = new ArrayList<>();
    public final List<Boolean> folded = new ArrayList<>(), bots = new ArrayList<>();
    // Blackjack uses seat 0 for the player and seat 1 for the dealer, with chips/bet in seat 0.
    public final List<int[]> hands = new ArrayList<>(), piles = new ArrayList<>();
    public int[] board = new int[0];

    static PacketTableState decode(FriendlyByteBuf buf) {
        PacketTableState packet = new PacketTableState();
        packet.read(buf);
        return packet;
    }

    void encode(FriendlyByteBuf buf) {
        buf.writeByte(game);
        buf.writeNullable(dim, FriendlyByteBuf::writeResourceLocation);
        buf.writeInt(x)
            .writeInt(y)
            .writeInt(z)
            .writeInt(revision)
            .writeLong(session)
            .writeByte(phase)
            .writeByte(you)
            .writeByte(turn)
            .writeByte(dealer);
        buf.writeInt(pot)
            .writeInt(call)
            .writeInt(minRaise)
            .writeInt(maxRaise)
            .writeInt(msLeft)
            .writeInt(moves);
        buf.writeBoolean(open)
            .writeBoolean(closed)
            .writeBoolean(owner)
            .writeBoolean(canUndo)
            .writeBoolean(won)
            .writeBoolean(canRaise);
        buf.writeUtf(error, 512);
        buf.writeUtf(result, 512);
        buf.writeByte(names.size());
        for (int i = 0; i < names.size(); i++) {
            buf.writeUtf(names.get(i), 512);
            buf.writeInt(chips.get(i))
                .writeInt(wagers.get(i))
                .writeBoolean(folded.get(i))
                .writeBoolean(bots.get(i));
            cards(buf, hands.get(i));
        }
        cards(buf, board);
        buf.writeByte(piles.size());
        for (int[] pile : piles) cards(buf, pile);
    }

    private void read(FriendlyByteBuf buf) {
        game = buf.readUnsignedByte();
        dim = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        revision = buf.readInt();
        session = buf.readLong();
        phase = buf.readUnsignedByte();
        you = buf.readByte();
        turn = buf.readByte();
        dealer = buf.readByte();
        pot = buf.readInt();
        call = buf.readInt();
        minRaise = buf.readInt();
        maxRaise = buf.readInt();
        msLeft = buf.readInt();
        moves = buf.readInt();
        open = buf.readBoolean();
        closed = buf.readBoolean();
        owner = buf.readBoolean();
        canUndo = buf.readBoolean();
        won = buf.readBoolean();
        canRaise = buf.readBoolean();
        error = buf.readUtf(512);
        result = buf.readUtf(512);
        int count = buf.readUnsignedByte();
        if (count > PokerGame.MAX_PLAYERS) throw new IllegalArgumentException("Too many seats");
        for (int i = 0; i < count; i++) {
            names.add(buf.readUtf(512));
            chips.add(buf.readInt());
            wagers.add(buf.readInt());
            folded.add(buf.readBoolean());
            bots.add(buf.readBoolean());
            hands.add(cards(buf));
        }
        board = cards(buf);
        count = buf.readUnsignedByte();
        if (count > SolitaireGame.PILES) throw new IllegalArgumentException("Too many piles");
        for (int i = 0; i < count; i++) piles.add(cards(buf));
    }

    private static void cards(FriendlyByteBuf buf, int[] cards) {
        buf.writeByte(cards.length);
        for (int card : cards) buf.writeByte(card);
    }

    private static int[] cards(FriendlyByteBuf buf) {
        int length = buf.readUnsignedByte();
        if (length > 52) throw new IllegalArgumentException("Too many cards");
        int[] cards = new int[length];
        for (int i = 0; i < length; i++) {
            cards[i] = buf.readByte();
            if (cards[i] < -1 || cards[i] > 51) throw new IllegalArgumentException("Invalid card");
        }
        return cards;
    }

}
