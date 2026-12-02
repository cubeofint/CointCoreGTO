package Crazer.cubeofinterest.cointcoregto.poll;

import com.google.gson.Gson;

import java.util.HashSet;
import java.util.List;

public record PollDefinition(String id, String question, String details, List<String> answers) {
    private static final Gson JSON = new Gson();
    public static final int MAX_JSON_LENGTH = 16_384;

    public PollDefinition {
        if (!validId(id)) {
            throw new IllegalArgumentException("ID опроса: 1–48 символов a-z, 0-9, точка, дефис или подчёркивание.");
        }
        question = line(question, 160, "вопрос");
        details = details == null ? "" : details.trim();
        if (details.length() > 1600) throw new IllegalArgumentException("Описание: не более 1600 символов.");
        if (answers == null || answers.size() < 2 || answers.size() > 6) {
            throw new IllegalArgumentException("Нужно от двух до шести вариантов ответа.");
        }
        answers = answers.stream().map(answer -> line(answer, 64, "вариант ответа")).toList();
        if (new HashSet<>(answers).size() != answers.size()) {
            throw new IllegalArgumentException("Варианты ответа должны различаться.");
        }
    }

    public static boolean validId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9._-]{0,47}");
    }

    private static String line(String value, int limit, String name) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty() || text.length() > limit || text.contains("\n") || text.contains("\r")) {
            throw new IllegalArgumentException("Проверьте " + name + ": одна непустая строка до " + limit + " символов.");
        }
        return text;
    }

    public static PollDefinition parse(String json) {
        if (json == null || json.length() > MAX_JSON_LENGTH) {
            throw new IllegalArgumentException("Слишком большой черновик опроса.");
        }
        PollDefinition result = JSON.fromJson(json, PollDefinition.class);
        if (result == null) throw new IllegalArgumentException("Пустой черновик опроса.");
        return result;
    }

    public String toJson() {
        return JSON.toJson(this);
    }
}
