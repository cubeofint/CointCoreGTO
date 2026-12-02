package Crazer.cubeofinterest.cointcoregto.poll.client;

import Crazer.cubeofinterest.cointcoregto.poll.PollNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class PollScreen extends Screen {
    private static final int LINE_HEIGHT = 12;
    final PollClient.Offer offer;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private final List<Button> answers = new ArrayList<>();
    private int questionLines, visibleLines, offset, left, right, top, bottom, textY;

    PollScreen(PollClient.Offer offer) {
        super(Component.literal(offer.definition.question()));
        this.offer = offer;
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(460, Math.max(32, width - 24));
        left = (width - panelWidth) / 2;
        right = left + panelWidth;
        int contentWidth = Math.max(12, panelWidth - 28);
        lines.clear();
        lines.addAll(font.split(Component.literal(offer.definition.question()), contentWidth));
        questionLines = lines.size();
        if (!offer.definition.details().isEmpty()) {
            lines.add(FormattedCharSequence.EMPTY);
            lines.addAll(font.split(Component.literal(offer.definition.details()), contentWidth));
        }
        int rows = offer.definition.answers().size();
        int buttonStep = Math.max(12, Math.min(24, (height - 70) / rows));
        visibleLines = Math.max(1, Math.min(lines.size(), (height - 68 - rows * buttonStep) / LINE_HEIGHT));
        int panelHeight = 52 + visibleLines * LINE_HEIGHT + rows * buttonStep;
        top = Math.max(2, (height - panelHeight) / 2);
        bottom = top + panelHeight;
        textY = top + 14;
        scroll(0);
        answers.clear();
        int buttonY = textY + visibleLines * LINE_HEIGHT + 12;
        for (int i = 0; i < rows; i++) {
            String answer = offer.definition.answers().get(i);
            String label = font.width(answer) <= contentWidth - 12 ? answer
                    : font.plainSubstrByWidth(answer, Math.max(1, contentWidth - 24)) + "…";
            final int choice = i;
            Button button = Button.builder(Component.literal(label), clicked -> vote(choice))
                    .bounds(left + 14, buttonY + i * buttonStep, contentWidth, buttonStep - 4).build();
            button.active = !offer.voting;
            if (!label.equals(answer)) button.setTooltip(Tooltip.create(Component.literal(answer)));
            answers.add(addRenderableWidget(button));
        }
    }

    private void scroll(int direction) {
        offset = Math.max(0, Math.min(lines.size() - visibleLines, offset + direction));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0) scroll(delta > 0 ? -3 : 3);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_UP) {
            scroll(-1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN) {
            scroll(1);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void vote(int choice) {
        if (!PollClient.isActive(offer) || offer.voting || offer.remainingMillis() <= 0) return;
        offer.voting = true;
        offer.retry = false;
        offer.sentAt = System.nanoTime();
        answers.forEach(button -> button.active = false);
        PollNetwork.vote(offer.definition.id(), choice);
    }

    @Override
    public void tick() {
        if (offer.voting && System.nanoTime() - offer.sentAt >= TimeUnit.SECONDS.toNanos(12)) {
            offer.voting = false;
            offer.retry = true;
        }
        answers.forEach(button -> button.active = !offer.voting);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(left, top, right, bottom, 0xF0141B24);
        graphics.fill(left, top, right, top + 2, 0xFF65A5E9);
        for (int i = 0; i < visibleLines && i + offset < lines.size(); i++) {
            int index = i + offset;
            graphics.drawString(font, lines.get(index), left + 14, textY + i * LINE_HEIGHT,
                    index < questionLines ? 0xFFFFFF : 0xCFDAE8);
        }
        long seconds = (offer.remainingMillis() + 999) / 1000;
        Component time = Component.translatable("cointcoregto.poll.time",
                String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60));
        int footerY = bottom - 16;
        int timeX = right - 14 - font.width(time);
        if (offer.voting || offer.retry || lines.size() > visibleLines) {
            String key = offer.voting ? "saving" : offer.retry ? "retry" : "scroll";
            String status = Component.translatable("cointcoregto.poll." + key).getString();
            graphics.drawString(font, font.plainSubstrByWidth(status, Math.max(1, timeX - left - 22)),
                    left + 14, footerY, 0xACBED1, false);
        }
        graphics.drawString(font, time, timeX, footerY, 0xACBED1, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
