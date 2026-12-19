package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class HubChatLinksTest {
    @Test void playerLinkSurvivesTransferWithoutChangingSurroundingText() {
        String prefix = "§d[Expert] §6[G] §fLumenMD§7: §e";
        String url = "https://www.twitch.tv/lumenmd";
        String text = "Стрим онлайн (" + url + "), заходите";
        Component outgoing = CointCoreGTOItemPreview.buildMessage(null, prefix, text);
        Component incoming = Component.Serializer.fromJson(Component.Serializer.toJson(outgoing));

        assertEquals(prefix + text, incoming.getString());
        var link = incoming.getSiblings().get(1);
        assertEquals(url, link.getString());
        assertEquals(ClickEvent.Action.OPEN_URL, link.getStyle().getClickEvent().getAction());
        assertEquals(url, link.getStyle().getClickEvent().getValue());
        assertTrue(link.getStyle().isUnderlined());
        var suffix = incoming.getSiblings().get(2);
        assertEquals(ChatFormatting.YELLOW.getColor().intValue(), suffix.getStyle().getColor().getValue());
        assertNull(suffix.getStyle().getClickEvent());
    }

    @Test void onlyValidWebLinksGetClickActions() {
        String first = "http://example.org/wiki/Test_(game)";
        String second = "HTTPS://example.com/stream?video=1&t=2#now";
        String text = "example.com ftp://example.com/https://example.com https://[invalid] "
                + "(" + first + "), §f" + second + "! https://example.com@other.example";
        var message = HubChatLinks.format(text);

        assertEquals(text, message.getString());
        var targets = message.getSiblings().stream()
                .map(part -> part.getStyle().getClickEvent())
                .filter(Objects::nonNull)
                .map(ClickEvent::getValue)
                .toList();
        assertEquals(java.util.List.of(first, second), targets);
    }
}
