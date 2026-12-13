package Crazer.cubeofinterest.cointcoregto.quiz;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Same on-disk question format as the NeoForge quiz. Only the server reads this file. */
record QuizBank(List<Question> questions) {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    static final int QUESTION_LIMIT = 240;
    static final int ANSWER_LIMIT = 80;
    static final List<String> CATEGORIES = List.of("общие", "технические", "магические");

    record Question(int id, String category, String question, String correct, List<String> wrong) {
        Question {
            if (id <= 0) throw new IllegalArgumentException("Для каждого вопроса нужен положительный ID.");
            category = switch (key(category)) {
                case "общие", "general" -> CATEGORIES.get(0);
                case "технические", "technical" -> CATEGORIES.get(1);
                case "магические", "magic" -> CATEGORIES.get(2);
                default -> throw new IllegalArgumentException("Неизвестная категория вопроса №" + id);
            };
            question = line(question, QUESTION_LIMIT, id);
            correct = line(correct, ANSWER_LIMIT, id);
            if (wrong == null || wrong.size() != 3)
                throw new IllegalArgumentException("Вопросу №" + id + " нужны три неверных ответа.");
            wrong = wrong.stream().map(s -> line(s, ANSWER_LIMIT, id)).toList();
            Set<String> answers = new HashSet<>();
            answers.add(key(correct));
            for (String answer : wrong) {
                if (!answers.add(key(answer)))
                    throw new IllegalArgumentException("В вопросе №" + id + " повторяются варианты.");
            }
        }
    }

    QuizBank {
        if (questions == null) throw new IllegalArgumentException("В файле отсутствует список questions.");
        Set<Integer> ids = new HashSet<>();
        Set<String> texts = new HashSet<>();
        for (Question question : questions) {
            if (question == null) throw new IllegalArgumentException("В списке есть пустой вопрос.");
            if (!ids.add(question.id) || !texts.add(key(question.question)))
                throw new IllegalArgumentException("Повтор ID или текста вопроса №" + question.id);
        }
        questions = List.copyOf(questions);
    }

    private static String key(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String line(String text, int limit, int id) {
        if (text == null || text.isBlank() || text.strip().length() > limit || text.contains("§")
                || text.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Проверьте текст вопроса №" + id + ". Допустимо 1–" + limit + " символов без форматирования.");
        return text.strip();
    }

    QuizBank add(String category, String input) {
        String[] parts = input.split("\\|", -1);
        if (parts.length != 5) throw new IllegalArgumentException("Нужны вопрос | верный ответ | неверный | неверный | неверный");
        int id = questions.stream().mapToInt(Question::id).max().orElse(0) + 1;
        var copy = new ArrayList<>(questions);
        copy.add(new Question(id, category, parts[0], parts[1], List.of(parts[2], parts[3], parts[4])));
        return new QuizBank(copy);
    }

    QuizBank remove(int id) {
        var copy = new ArrayList<>(questions);
        if (!copy.removeIf(q -> q.id == id)) throw new IllegalArgumentException("Нет вопроса №" + id);
        return new QuizBank(copy);
    }

    static QuizBank load(Path path) throws IOException {
        if (Files.size(path) > 4_194_304) throw new IllegalArgumentException("Файл вопросов больше 4 МиБ.");
        try {
            QuizBank bank = JSON.fromJson(Files.readString(path), QuizBank.class);
            if (bank == null) throw new IllegalArgumentException("Пустой файл вопросов.");
            return bank;
        } catch (RuntimeException bad) {
            Throwable cause = bad;
            while (!(cause instanceof IllegalArgumentException) && cause.getCause() != null) cause = cause.getCause();
            if (cause instanceof IllegalArgumentException error && !(bad instanceof JsonParseException)) throw error;
            throw new IllegalArgumentException("Ошибка JSON. Проверьте структуру файла вопросов.", bad);
        }
    }

    void save(Path path) throws IOException {
        Path tmp = Files.createTempFile(path.getParent(), "quiz-", ".tmp");
        try {
            Files.writeString(tmp, JSON.toJson(this) + "\n");
            if (Files.size(tmp) > 4_194_304) throw new IllegalArgumentException("Файл вопросов больше 4 МиБ.");
            try {
                Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
