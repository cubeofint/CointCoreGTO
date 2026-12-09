package Crazer.cubeofinterest.cointcoregto.worldtravel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;
import java.util.regex.Pattern;

public final class QuestRequirement {
    private static final Pattern QUEST_ID = Pattern.compile("(?:0[xX])?[0-9a-fA-F]{1,16}");
    private static final int MAX_LENGTH = 768;

    private final String expression;
    private final List<List<Long>> alternatives;

    private QuestRequirement(String expression, List<List<Long>> alternatives) {
        this.expression = expression;
        this.alternatives = alternatives;
    }

    public static QuestRequirement parse(String expression) {
        String text = expression.strip();
        if (text.isEmpty() || text.length() > MAX_LENGTH)
            throw new IllegalArgumentException("Укажи ID квестов FTB Quests (до " + MAX_LENGTH + " символов).");

        List<List<Long>> alternatives = new ArrayList<>();
        for (String alternative : text.split("[|,]", -1)) {
            List<Long> required = new ArrayList<>();
            for (String part : alternative.split("&", -1)) {
                String id = part.strip();
                if (!QUEST_ID.matcher(id).matches())
                    throw new IllegalArgumentException("Некорректное условие. Используй ID квестов, & для «и» и | для «или».");
                if (id.startsWith("0x") || id.startsWith("0X")) id = id.substring(2);
                required.add(Long.parseUnsignedLong(id, 16));
            }
            alternatives.add(List.copyOf(required));
        }
        return new QuestRequirement(text, List.copyOf(alternatives));
    }

    static QuestRequirement invalid(String expression) {
        return new QuestRequirement(expression, List.of());
    }

    String expression() {
        return expression;
    }

    List<Long> quests() {
        return alternatives.stream().flatMap(List::stream).distinct().toList();
    }

    public boolean isMet(LongPredicate completed) {
        return alternatives.stream().anyMatch(group -> group.stream().allMatch(completed::test));
    }

    public String describe(LongFunction<String> title) {
        if (alternatives.isEmpty()) return "Условие доступа требует настройки.";
        List<String> groups = new ArrayList<>();
        for (List<Long> group : alternatives) {
            String names = String.join(" и ", group.stream().map(id -> title.apply(id)).toList());
            groups.add(group.size() > 1 && alternatives.size() > 1 ? "(" + names + ")" : names);
        }
        return "Выполните " + String.join(" или ", groups);
    }

    public static String code(long id) {
        return String.format(Locale.ROOT, "%016X", id);
    }
}
