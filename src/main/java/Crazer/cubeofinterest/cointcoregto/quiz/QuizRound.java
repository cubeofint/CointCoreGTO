package Crazer.cubeofinterest.cointcoregto.quiz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** An independent snapshot for one player. Only the server knows the answer index before feedback. */
final class QuizRound {
    static final int COUNT = 5;
    static final long QUESTION_MS = 15_000;
    static final long REVEAL_MS = 2_000;
    static final int TIMEOUT = -1;
    record Card(String category, String text, List<String> answers, int correct) {}

    final UUID id = UUID.randomUUID();
    private final List<Card> cards = new ArrayList<>(COUNT);
    private int index;
    private int score;
    private boolean revealing;
    private long deadline;

    QuizRound(QuizBank bank, Random random, long now) {
        if (bank.questions().size() < COUNT) throw new IllegalArgumentException("Нужно хотя бы пять вопросов.");
        var pool = new ArrayList<>(bank.questions());
        Collections.shuffle(pool, random);
        for (var question : pool.subList(0, COUNT)) {
            var answers = new ArrayList<>(question.wrong());
            answers.add(question.correct());
            Collections.shuffle(answers, random);
            cards.add(new Card(question.category(), question.question(), List.copyOf(answers), answers.indexOf(question.correct())));
        }
        deadline = now + QUESTION_MS;
    }

    Card card() { return cards.get(index); }
    int number() { return index + 1; }
    int score() { return score; }
    boolean finished() { return index == COUNT; }
    boolean revealing() { return revealing; }
    boolean due(long now) { return !finished() && now >= deadline; }

    boolean answer(int number, int choice, long now) {
        if (finished() || revealing || number != number() || choice < 0 || choice >= 4 || due(now)) return false;
        if (choice == card().correct()) score++;
        reveal(now);
        return true;
    }

    void reveal(long now) {
        revealing = true;
        deadline = now + REVEAL_MS;
    }

    void advance(long now) {
        if (!revealing || !due(now)) return;
        index++;
        revealing = false;
        deadline = now + QUESTION_MS;
    }
}
