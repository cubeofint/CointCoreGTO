package Crazer.cubeofinterest.cointcoregto.cosmetic;

import java.util.Locale;

/** Values are plain text and one legacy colour digit, never formatting or command templates. */
public record CosmeticSelection(String prefix, String prefixColor, String nameColor, String chatColor) {
    public static final CosmeticSelection EMPTY = new CosmeticSelection("", "", "", "");

    public CosmeticSelection {
        validatePrefix(prefix);
        validateColor(prefixColor);
        validateColor(nameColor);
        validateColor(chatColor);
    }

    static void validatePrefix(String prefix) {
        if (prefix == null || prefix.codePointCount(0, prefix.length()) > 8) {
            throw new IllegalArgumentException("Префикс: до 8 печатных символов.");
        }
        prefix.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            if (cp == '§' || Character.isISOControl(cp) || type == Character.FORMAT
                    || type == Character.SURROGATE || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR) {
                throw new IllegalArgumentException("Префикс не может содержать коды форматирования или управляющие символы.");
            }
        });
    }

    /** TAB can parse these characters as placeholders, legacy colors or markup. */
    static boolean isTabLiteral(String prefix) {
        return prefix.chars().noneMatch(ch -> ch == '%' || ch == '&' || ch == '#' || ch == '<' || ch == '>');
    }

    public static void validateField(String field) {
        if (!java.util.Set.of("prefix", "prefix_color", "name_color", "chat_color").contains(field)) {
            throw new IllegalArgumentException("Неизвестный параметр оформления.");
        }
    }

    private static void validateColor(String value) {
        if (value == null || !value.matches("[0-9a-f]?")) {
            throw new IllegalArgumentException("Цвет: одна цифра 0–9, буква a–f или reset.");
        }
    }

    public CosmeticSelection with(String field, String value) {
        validateField(field);
        String text = "reset".equals(value) ? "" : value;
        if (text == null) throw new IllegalArgumentException("Не задано значение оформления.");
        if (!field.equals("prefix")) text = text.toLowerCase(Locale.ROOT);
        return switch (field) {
            case "prefix" -> new CosmeticSelection(text, prefixColor, nameColor, chatColor);
            case "prefix_color" -> new CosmeticSelection(prefix, text, nameColor, chatColor);
            case "name_color" -> new CosmeticSelection(prefix, prefixColor, text, chatColor);
            case "chat_color" -> new CosmeticSelection(prefix, prefixColor, nameColor, text);
            default -> throw new IllegalArgumentException("Неизвестный параметр оформления.");
        };
    }
}
