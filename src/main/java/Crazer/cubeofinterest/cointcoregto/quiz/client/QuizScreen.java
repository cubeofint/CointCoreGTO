package Crazer.cubeofinterest.cointcoregto.quiz.client;

import Crazer.cubeofinterest.cointcoregto.quiz.QuizNetwork;
import Crazer.cubeofinterest.cointcoregto.quiz.QuizNetwork.Question;
import Crazer.cubeofinterest.cointcoregto.quiz.QuizNetwork.Result;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class QuizScreen extends Screen {
    private static final int LIGHT = 0xFFF4F7FF, MUTED = 0xFFADBFDC, GOLD = 0xFFFFC45B;
    private static final int GREEN = 0xFF6AE5B1, RED = 0xFFFF8C88, EDGE = 0xFF344669;
    private final Connection connection;
    private Question question;
    private Result result;
    private List<FormattedCharSequence> lines;
    private int left, top, panelWidth, panelHeight, answersY, visibleLines, offset, choice = -1;
    private long started;

    private QuizScreen(Connection connection, Question first) {
        super(Component.literal("Викторина GTO"));
        this.connection = connection;
        this.question = first;
        started = System.nanoTime();
    }

    private static boolean current(Connection connection) {
        var mc = Minecraft.getInstance();
        return mc.getConnection() != null && mc.getConnection().getConnection() == connection && connection.isConnected();
    }

    public static void receive(Connection connection, Question question) {
        if (!current(connection)) return;
        var mc = Minecraft.getInstance();
        if (question.number() == 1) {
            if (mc.screen == null || mc.screen instanceof ChatScreen || mc.screen instanceof QuizScreen) {
                mc.setScreen(new QuizScreen(connection, question));
            } else {
                // A different menu opened while waiting for the server. Never replace an inventory.
                QuizNetwork.answer(question, QuizNetwork.QUIT);
            }
        } else if (mc.screen instanceof QuizScreen screen && screen.connection == connection
                && screen.question.id().equals(question.id()) && screen.question.number() + 1 == question.number()) {
            screen.question = question;
            screen.result = null;
            screen.choice = -1;
            screen.offset = 0;
            screen.started = System.nanoTime();
            screen.rebuildWidgets();
        }
    }

    public static void receive(Connection connection, Result result) {
        if (!current(connection) || !(Minecraft.getInstance().screen instanceof QuizScreen screen)
                || screen.connection != connection || !screen.question.id().equals(result.id())
                || screen.question.number() != result.number()) return;
        screen.result = result;
        screen.rebuildWidgets();
    }

    private boolean finished() { return result != null && result.finished(); }
    private long remaining() {
        return Math.max(0, question.durationMs() - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }
    private boolean canAnswer() { return result == null && choice < 0 && remaining() > 0; }

    @Override protected void init() {
        panelWidth = Math.min(382, width - 18);
        panelHeight = Math.min(finished() ? 146 : 218, height - 14);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        if (finished()) {
            addRenderableWidget(Button.builder(Component.literal("Готово"), button -> onClose())
                    .bounds(width / 2 - 54, top + panelHeight - 34, 108, 20).build());
            return;
        }
        lines = font.split(Component.literal(question.text()), panelWidth - 32);
        int rowHeight = Math.min(42, Math.max(20, (panelHeight - 104) / 2));
        int colWidth = (panelWidth - 30) / 2;
        answersY = top + panelHeight - 31 - 2 * rowHeight;
        visibleLines = Math.max(1, (answersY - top - 52) / 11);
        scroll(0);
        for (int i = 0; i < 4; i++) {
            addRenderableWidget(new Option(i, left + 12 + i % 2 * (colWidth + 6),
                    answersY + i / 2 * (rowHeight + 6), colWidth, rowHeight));
        }
    }

    private void pick(int index) {
        if (!canAnswer() || !current(connection)) return;
        choice = index;
        QuizNetwork.answer(question, index);
    }

    private void scroll(int by) {
        offset = Math.max(0, Math.min(lines.size() - visibleLines, offset + by));
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (!finished() && delta != 0) scroll(delta > 0 ? -1 : 1);
        return true;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!finished() && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
            pick(key - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void removed() {
        if (!finished() && current(connection)) QuizNetwork.answer(question, QuizNetwork.QUIT);
    }

    @Override public boolean isPauseScreen() { return false; }

    private static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        box(g, left, top, panelWidth, panelHeight, EDGE);
        box(g, left + 1, top + 1, panelWidth - 2, panelHeight - 2, 0xFF101A30);
        int x = left + 13, right = left + panelWidth - 13;
        g.drawString(font, "ВИКТОРИНА", x, top + 12, GOLD, false);
        if (finished()) {
            g.drawCenteredString(font, "Правильных ответов", width / 2, top + 40, MUTED);
            g.pose().pushPose();
            g.pose().translate(width / 2f, top + 65, 0);
            g.pose().scale(2f, 2f, 1f);
            g.drawCenteredString(font, result.score() + " / " + question.total(), 0, 0, GREEN);
            g.pose().popPose();
        } else {
            long ms = remaining();
            int accent = result == null ? (ms <= 4000 ? RED : GREEN) : (result.correct() == result.chosen() ? GREEN : RED);
            String timer = result == null ? (ms + 999) / 1000 + " сек" : "Счёт  " + result.score() + " / " + question.total();
            g.drawString(font, timer, right - font.width(timer), top + 12, accent, false);
            g.drawCenteredString(font, question.number() + " / " + question.total(), width / 2, top + 12, LIGHT);
            g.fill(x, top + 26, right, top + 28, EDGE);
            g.fill(x, top + 26, x + (int) (ms * (right - x) / Math.max(1, question.durationMs())), top + 28, accent);
            String category = switch (question.category()) {
                case "магические" -> "Магия";
                case "технические" -> "Техника";
                default -> "Общие знания";
            };
            g.drawString(font, category, x, top + 35, MUTED, false);
            if (lines.size() > visibleLines) {
                String hint = "Прокрутка колёсиком";
                g.drawString(font, hint, right - font.width(hint), top + 35, MUTED, false);
            }
            for (int i = 0; i < visibleLines && offset + i < lines.size(); i++)
                g.drawString(font, lines.get(offset + i), x, top + 50 + i * 11, LIGHT, false);
            String status = result != null ? (result.chosen() < 0 ? "Время вышло" :
                    result.chosen() == result.correct() ? "Верно!" : "Неверно")
                    : canAnswer() ? "Выберите ответ мышью или клавишами 1–4" : "Ожидаем результат…";
            g.drawCenteredString(font, status, width / 2, top + panelHeight - 16, result == null ? MUTED : accent);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private final class Option extends Button {
        private final int index;
        private final List<FormattedCharSequence> text;
        private final int rows;

        Option(int index, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(question.options().get(index)),
                    button -> QuizScreen.this.pick(index), DEFAULT_NARRATION);
            this.index = index;
            text = font.split(getMessage(), w - 32);
            rows = Math.min(text.size(), Math.max(1, (h - 6) / 11));
            if (rows < text.size()) setTooltip(Tooltip.create(getMessage()));
        }

        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            active = canAnswer();
            boolean right = result != null && result.correct() == index;
            boolean wrong = result != null && result.chosen() == index && !right;
            boolean selected = result == null && (choice == index || (active && isHoveredOrFocused()));
            int border = right ? GREEN : wrong ? RED : selected ? GOLD : EDGE;
            int fill = right ? 0xFF124239 : wrong ? 0xFF502634 : selected ? 0xFF393345 : 0xFF1C2945;
            int x = getX(), y = getY();
            box(g, x, y, width, height, border);
            box(g, x + 1, y + 1, width - 2, height - 2, fill);
            g.drawString(font, Integer.toString(index + 1), x + 9, y + (height - 8) / 2,
                    border == EDGE ? MUTED : border, false);
            int startY = y + (height - rows * 11) / 2 + 1;
            for (int i = 0; i < rows; i++)
                g.drawString(font, text.get(i), x + 23, startY + i * 11, LIGHT, false);
            if (rows < text.size()) g.drawString(font, "…", x + width - 9, y + height - 11, MUTED, false);
        }
    }
}
