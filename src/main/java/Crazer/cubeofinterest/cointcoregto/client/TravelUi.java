package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

public final class TravelUi {
    public static final int TEXT = 0xFFE9F2FF;
    public static final int MUTED = 0xFFA5BBDC;
    public static final int BLUE = 0xFF6BABFF;
    public static final int GREEN = 0xFF45E6AB;
    public static final int GOLD = 0xFFFFCF78;
    public static final int RED = 0xFFFF9E9B;
    public static final int GAP = 7;
    private static final ResourceLocation LOGO = ResourceLocation.tryParse("coint_ui:textures/gui/coint_logo.png");
    private static final ResourceLocation TITLE_FONT = ResourceLocation.tryParse("coint_ui:title");
    private static final ResourceLocation BODY_FONT = ResourceLocation.tryParse("coint_ui:body");
    private static final ResourceLocation BODY_CONFIG = ResourceLocation.tryParse("coint_ui:font/body.json");

    private TravelUi() {}

    public static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        rounded(graphics, x, y, width, height, 12, 0xFF254575);
        roundedGradient(graphics, x + 1, y + 1, width - 2, height - 2, 11, 0xF812293D, 0xFB060F20);
    }

    public static void header(GuiGraphics graphics, Font font, Component title, int x, int y, int width) {
        header(graphics, font, title, x, y, width, null);
    }

    public static void header(GuiGraphics graphics, Font font, Component title, int x, int y, int width, Control firstAction) {
        int end = firstAction == null ? x + width - 13 : firstAction.getX() - GAP;
        Component caption = body(title);
        int titleWidth = font.width(caption);
        int titleX = Math.max(x + 13, Math.min(x + width / 2 - titleWidth / 2, end - titleWidth));
        if (width >= 280 && Minecraft.getInstance().getResourceManager().getResource(LOGO).isPresent()) {
            Component brand = Component.literal("COINT GTO").withStyle(style -> style.withFont(TITLE_FONT));
            if (x + 44 + font.width(brand) + GAP <= titleX)
                graphics.drawString(font, brand, x + 44, y + 15, TEXT, false);
            if (x + 37 + GAP <= titleX)
                graphics.blit(LOGO, x + 13, y + 7, 24, 24, 0, 0, 128, 128, 128, 128);
        }
        graphics.drawString(font, titleWidth <= end - titleX ? caption.getVisualOrderText() : line(font, title, end - titleX),
                titleX, y + 15, TEXT, true);
        graphics.fill(x + 12, y + 37, x + width - 12, y + 38, 0xFF203859);
    }

    public static Control projectButton(Connection connection, int right, int y) {
        var client = Minecraft.getInstance();
        var listener = client.getConnection();
        if (listener == null || listener.getConnection() != connection
                || listener.getCommands().getRoot().getChild("project") == null) return null;
        Component text = GuiText.label("hub.projects");
        int width = Math.min(120, client.font.width(body(text)) + 22);
        return new Control(text, right - width, y, width, true, () -> {
            if (client.getConnection() == listener && connection.isConnected())
                listener.sendCommand("project");
        });
    }

    public static void card(GuiGraphics graphics, int x, int y, int w, int h, boolean current, boolean highlighted) {
        rounded(graphics, x, y, w, h, 7, current || highlighted ? 0xFF508FFF : 0xFF243E65);
        rounded(graphics, x + 1, y + 1, w - 2, h - 2, 6, current ? 0xFF132D57 : highlighted ? 0xFF142B4A : 0xFF0B182D);
    }

    public static void shortened(GuiGraphics graphics, Font font, Component text, int x, int y, int maxWidth, int color) {
        if (maxWidth < 8) return;
        graphics.drawString(font, line(font, text, maxWidth), x, y, color, false);
    }

    private static Component body(Component text) {
        return Minecraft.getInstance().getResourceManager().getResource(BODY_CONFIG).isPresent()
                ? text.copy().withStyle(style -> style.withFont(BODY_FONT)) : text;
    }

    static int bodyWidth(Font font, String text) {
        return font.width(body(Component.literal(text)));
    }

    private static FormattedCharSequence line(Font font, Component text, int maxWidth) {
        Component styled = body(text);
        if (font.width(styled) <= maxWidth) return styled.getVisualOrderText();
        Component ellipsis = body(Component.literal("…"));
        return Language.getInstance().getVisualOrder(FormattedText.composite(
                font.substrByWidth(styled, Math.max(0, maxWidth - font.width(ellipsis))), ellipsis));
    }

    private static void rounded(GuiGraphics graphics, int x, int y, int width, int height, int requestedRadius, int color) {
        roundedGradient(graphics, x, y, width, height, requestedRadius, color, color);
    }

    private static void roundedGradient(GuiGraphics graphics, int x, int y, int width, int height, int requestedRadius,
                                        int first, int last) {
        int radius = Math.max(0, Math.min(requestedRadius, Math.min(width, height) / 2));
        graphics.fillGradient(x, y + radius, x + width, y + height - radius,
                mix(first, last, (float) radius / height), mix(first, last, 1 - (float) radius / height));
        for (int row = 0; row < radius; row++) {
            double dy = radius - row - .5;
            int inset = (int) Math.round(radius - Math.sqrt(radius * radius - dy * dy));
            float position = (row + .5F) / height;
            graphics.fill(x + inset, y + row, x + width - inset, y + row + 1, mix(first, last, position));
            graphics.fill(x + inset, y + height - row - 1, x + width - inset, y + height - row, mix(first, last, 1 - position));
        }
    }

    private static int mix(int first, int last, float position) {
        if (first == last) return first;
        int color = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = (first >>> shift) & 255;
            int b = (last >>> shift) & 255;
            color |= Math.round(a + (b - a) * position) << shift;
        }
        return color;
    }

    public static final class Control extends AbstractButton {
        private final Runnable handler;
        private final boolean selected;

        public Control(Component message, int x, int y, int width, Runnable handler) {
            this(message, x, y, width, false, handler);
        }

        public Control(Component message, int x, int y, int width, boolean selected, Runnable handler) {
            super(x, y, width, 20, message);
            this.handler = handler;
            this.selected = selected;
        }

        @Override
        public void onPress() {
            handler.run();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            boolean hover = active && isHoveredOrFocused();
            int x = getX();
            int y = getY();
            rounded(graphics, x, y, width, height, 5, hover || selected ? 0xFF649EFF : 0xFF1E3556);
            rounded(graphics, x + 1, y + 1, width - 2, height - 2, 4,
                    selected ? 0xFF2158E9 : hover ? 0xFF193A6B : 0xFF0A1730);
            Font font = Minecraft.getInstance().font;
            graphics.drawCenteredString(font, line(font, getMessage(), width - 8), x + width / 2,
                    y + (height - 8) / 2, active ? TEXT : MUTED);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
