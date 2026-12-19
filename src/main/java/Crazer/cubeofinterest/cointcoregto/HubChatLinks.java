package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;

/** Builds vanilla chat components from the legacy-formatted text used by the game and hub. */
final class HubChatLinks {
    private static final Pattern URL = Pattern.compile(
            "(?:(?<![\\w:/@.+-])|(?<=§[0-9a-fk-or]))https?://[^\\s\\p{Cntrl}§<>\"{}`«»“”]+",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    private HubChatLinks() {}

    static Component format(String text) {
        var matches = URL.matcher(text);
        MutableComponent message = null;
        int previousEnd = 0;
        Style style = Style.EMPTY;
        while (matches.find()) {
            int start = matches.start();
            int end = trimEnd(text, start, matches.end());
            String url = text.substring(start, end);
            if (!hasHost(url)) continue;

            if (message == null) message = Component.empty();
            if (previousEnd < start) {
                String plain = text.substring(previousEnd, start);
                message.append(Component.literal(plain).withStyle(style));
                style = afterLegacyCodes(plain, style);
            }
            message.append(Component.literal(url).withStyle(style
                    .withColor(ChatFormatting.AQUA)
                    .withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Открыть ссылку")))));
            previousEnd = end;
        }

        if (message == null) return Component.literal(text);
        if (previousEnd < text.length()) {
            message.append(Component.literal(text.substring(previousEnd)).withStyle(style));
        }
        return message;
    }

    private static Style afterLegacyCodes(String text, Style style) {
        for (int i = 0; i + 1 < text.length(); i++) {
            if (text.charAt(i) != '§') continue;
            ChatFormatting format = ChatFormatting.getByCode(text.charAt(++i));
            if (format == ChatFormatting.RESET) style = Style.EMPTY;
            else if (format != null) style = style.applyLegacyFormat(format);
        }
        return style;
    }

    private static int trimEnd(String text, int start, int end) {
        int parentheses = 0;
        int brackets = 0;
        for (int i = start; i < end; i++) {
            switch (text.charAt(i)) {
                case '(' -> parentheses++;
                case ')' -> parentheses--;
                case '[' -> brackets++;
                case ']' -> brackets--;
            }
        }
        while (end > start) {
            char last = text.charAt(end - 1);
            if (last == ')' && parentheses < 0) parentheses++;
            else if (last == ']' && brackets < 0) brackets++;
            else if (".,;:!?'".indexOf(last) < 0) break;
            end--;
        }
        return end;
    }

    private static boolean hasHost(String url) {
        try {
            URI uri = new URI(url);
            return uri.getHost() != null && uri.getRawUserInfo() == null;
        } catch (URISyntaxException invalid) {
            return false;
        }
    }
}
