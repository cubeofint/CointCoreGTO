package Crazer.cubeofinterest.cointcoregto.quiz;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class QuizTest {
    private static QuizBank bank(int count) {
        QuizBank bank = new QuizBank(List.of());
        for (int i = 1; i <= count; i++)
            bank = bank.add(QuizBank.CATEGORIES.get(i % 3), "Вопрос " + i + " | Да | Нет | Возможно | Не помню");
        return bank;
    }

    @Test void formatAndCategoryAliases(@TempDir Path temp) throws IOException {
        var path = temp.resolve("quiz-questions.json");
        var bank = bank(5).add("magic", "Сколько? | Один | Два | Три | Четыре");
        bank.save(path);
        assertEquals(bank, QuizBank.load(path));
        assertEquals("магические", bank.questions().get(5).category());
        assertEquals(bank(5), bank.remove(6));
        Files.writeString(path, "{\"questions\":[null]}");
        assertThrows(IllegalArgumentException.class, () -> QuizBank.load(path));
        Files.writeString(path, "{bad");
        assertThrows(IllegalArgumentException.class, () -> QuizBank.load(path));
    }

    @Test void invalidAndAmbiguousQuestionsAreRefused() {
        var bank = bank(1);
        assertThrows(IllegalArgumentException.class, () -> bank.add("нет", "A|B|C|D|E"));
        assertThrows(IllegalArgumentException.class, () -> bank.add("общие", "A|B|C|D| b "));
        assertThrows(IllegalArgumentException.class, () -> bank.add("общие", "A|B|C|D|"));
        assertThrows(IllegalArgumentException.class, () -> bank.add("общие", "A|B|C|D"));
        assertThrows(IllegalArgumentException.class, () -> bank.add("общие", "A|" + "a".repeat(81) + "|C|D|E"));
        assertThrows(IllegalArgumentException.class, () -> bank.add("technical", "вопрос   1|B|C|D|E"));
        assertThrows(IllegalArgumentException.class, () -> new QuizBank(List.of(bank.questions().get(0), bank.questions().get(0))));
        assertThrows(IllegalArgumentException.class, () -> new QuizRound(bank, new Random(), 0));
    }

    @Test void fiveUniqueCardsWithAllOptionsShuffled() {
        var bank = bank(8);
        var random = new Random(219);
        Set<List<String>> permutations = new HashSet<>();
        Set<String> first = new HashSet<>();
        for (int game = 0; game < 200; game++) {
            var round = new QuizRound(bank, random, 0);
            Set<String> seen = new HashSet<>();
            first.add(round.card().text());
            long now = 0;
            for (int i = 1; i <= 5; i++) {
                var card = round.card();
                assertEquals(i, round.number());
                assertTrue(seen.add(card.text()));
                assertEquals(4, card.answers().size());
                assertEquals("Да", card.answers().get(card.correct()));
                permutations.add(card.answers());
                assertTrue(round.answer(i, card.correct(), now));
                assertFalse(round.answer(i, card.correct(), now));
                round.advance(now + 1999);
                assertTrue(round.revealing());
                round.advance(now += 2000);
            }
            assertTrue(round.finished());
            assertEquals(5, round.score());
            assertFalse(round.answer(5, 0, now));
        }
        assertEquals(24, permutations.size());
        assertEquals(8, first.size());
    }

    @Test void strictTimeoutReplayAndIndependentSessions() {
        var bank = bank(5);
        var a = new QuizRound(bank, new Random(1), 0);
        var b = new QuizRound(bank, new Random(1), 0);
        assertNotEquals(a.id, b.id);
        int right = a.card().correct();
        assertFalse(a.answer(2, right, 100));
        assertFalse(a.answer(1, -1, 200));
        assertFalse(a.answer(1, 4, 300));
        assertTrue(a.answer(1, right, 14_999));
        assertFalse(b.answer(1, right, 15_000));
        assertTrue(b.due(15_000));
        b.reveal(15_000);
        b.advance(17_000);
        assertFalse(b.answer(1, right, 17_001));
        assertTrue(b.answer(2, (b.card().correct() + 1) % 4, 17_002));
        assertEquals(0, b.score());
        assertEquals(1, a.score());
    }

    @Test void forgePacketsPreserveUnicodeAndNegativeChoices() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var id = UUID.randomUUID();
            var q = new QuizNetwork.Question(id, 1, 5, 15_000, "магические", "Я".repeat(240),
                    List.of("А".repeat(80), "Б", "В", "Г"));
            q.encode(buffer);
            assertEquals(q, QuizNetwork.Question.decode(buffer));
            var a = new QuizNetwork.Answer(id, 1, QuizNetwork.QUIT);
            a.encode(buffer);
            assertEquals(a, QuizNetwork.Answer.decode(buffer));
            var result = new QuizNetwork.Result(id, 1, -1, 3, 0, false);
            result.encode(buffer);
            assertEquals(result, QuizNetwork.Result.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
