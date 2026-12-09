package Crazer.cubeofinterest.cointcoregto.cards.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;

/** Common drawing and button setup for the two table screens. */
abstract class CardScreen extends Screen {
    protected final List<CardButton> buttons = new ArrayList<>();
    protected GuiGraphics graphics;

    CardScreen(String titleKey) {
        super(Component.translatable(titleKey));
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.graphics = graphics;
        try {
            renderTable(mouseX, mouseY, partialTick);
        } finally {
            this.graphics = null;
        }
    }

    protected abstract void renderTable(int mouseX, int mouseY, float partialTick);

    protected final void renderWidgets(int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    protected final void resetButtons() {
        clearWidgets();
        setFocused(null);
        buttons.clear();
    }

    protected final void addCardButton(CardButton button) {
        buttons.add(addRenderableWidget(button));
    }

    protected abstract void actionPerformed(CardButton button);

    protected final class CardButton extends Button {
        final int id;

        CardButton(int id, int x, int y, int width, int height, String text) {
            super(x, y, width, height, Component.literal(text), button -> actionPerformed((CardButton) button), DEFAULT_NARRATION);
            this.id = id;
        }
    }

    static List<String> wrap(Font font, String text, int width) {
        return font.getSplitter().splitLines(text, width, Style.EMPTY).stream().map(FormattedText::getString).toList();
    }

    protected final void drawHoveringText(List<String> lines, int x, int y, Font font) {
        graphics.renderComponentTooltip(font, lines.stream().<Component>map(Component::literal).toList(), x, y);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
