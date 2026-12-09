package Crazer.cubeofinterest.cointcoregto.cards;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardSnapshotTest {
    @Test
    void unoSendsOnlyTheViewersHand() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        CardGame game = new CardGame(42, ResourceLocation.tryParse("minecraft:overworld"), 1, 2, 3);
        assertNull(game.join(alice, "Alice"));
        assertNull(game.join(bob, "Bob"));
        assertNull(game.start(alice));
        game.watch(observer);

        PacketCardState player = roundTrip(PacketCardState.of(game, alice, true, null));
        PacketCardState spectator = roundTrip(PacketCardState.of(game, observer, true, null));

        assertEquals(42, player.session);
        assertTrue(player.open);
        assertEquals(PacketCardState.PHASE_PLAYING, player.phase);
        assertEquals(game.hands.get(alice), player.hand);
        assertEquals(List.of(7, 7), player.counts);
        assertEquals(player.counts, spectator.counts);
        assertEquals(-1, spectator.you);
        assertTrue(spectator.hand.isEmpty());
    }

    @Test
    void pokerHidesOpponentAndSpectatorHandsBeforeShowdown() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        PokerGame game = new PokerGame();
        assertNull(game.join(alice, "Alice", false));
        assertNull(game.join(bob, "Bob", false));
        assertNull(game.start(System.currentTimeMillis()));

        PacketTableState player = roundTrip(TableGames.pokerState(game, alice, false));
        PacketTableState spectator = roundTrip(TableGames.pokerState(game, UUID.randomUUID(), true));

        assertArrayEquals(game.seat(alice).cards.stream().mapToInt(Integer::intValue).toArray(), player.hands.get(0));
        assertEquals(0, player.hands.get(1).length);
        assertEquals(-1, spectator.you);
        for (int[] hand : spectator.hands) assertEquals(0, hand.length);
    }

    @Test
    void blackjackRevealsDealerOnlyAfterTheRound() {
        BlackjackGame game = new BlackjackGame(new Random(5));
        assertNull(game.act(PacketTableAction.DEAL, game.revision));
        assertEquals(BlackjackGame.PLAYING, game.phase);
        PacketTableState playing = roundTrip(TableGames.blackjackState(game, "Alice"));
        assertArrayEquals(new int[]{game.dealer.get(0), -1}, playing.hands.get(1));

        assertNull(game.act(PacketTableAction.STAND, game.revision));
        PacketTableState finished = roundTrip(TableGames.blackjackState(game, "Alice"));
        assertEquals(BlackjackGame.FINISHED, finished.phase);
        assertArrayEquals(game.dealer.stream().mapToInt(Integer::intValue).toArray(), finished.hands.get(1));
    }

    private static PacketCardState roundTrip(PacketCardState state) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            state.encode(buffer);
            return PacketCardState.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static PacketTableState roundTrip(PacketTableState state) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            state.encode(buffer);
            return PacketTableState.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
