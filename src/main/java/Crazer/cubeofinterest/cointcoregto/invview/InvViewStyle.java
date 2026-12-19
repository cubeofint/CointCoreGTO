package Crazer.cubeofinterest.cointcoregto.invview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class InvViewStyle {
    static final int TEXT = 0xffe6f4ff;
    static final int MUTED = 0xffa5bfd8;
    static final int ACCENT = 0xff48ddff;
    static final int PANEL = 0xff081321;
    static final int SURFACE = 0xff101f32;
    static final int BORDER = 0xff284463;

    private InvViewStyle() {}

    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, BORDER);
        graphics.fill(x, y, x + width, y + height, PANEL);
        graphics.fill(x, y, x + 3, y + 21, ACCENT);
        graphics.fill(x + 7, y + 41, x + width - 7, y + 42, BORDER);
    }

    static void slot(GuiGraphics graphics, int x, int y, boolean hover) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, hover ? ACCENT : BORDER);
        graphics.fill(x, y, x + 16, y + 16, hover ? 0xff1d3951 : SURFACE);
    }

    static Button button(int x, int y, int width, int height, Component title, Button.OnPress onPress) {
        return new Button(x, y, width, height, title, onPress, narration -> narration.get()) {
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                boolean hot = isHoveredOrFocused();
                int left = getX();
                int top = getY();
                int edge = !active ? ACCENT : hot ? 0xff497da7 : BORDER;
                int fill = !active ? 0xff163a50 : hot ? 0xff1d3951 : SURFACE;
                graphics.fill(left, top, left + getWidth(), top + getHeight(), edge);
                graphics.fill(left + 1, top + 1, left + getWidth() - 1, top + getHeight() - 1, fill);
                graphics.drawCenteredString(Minecraft.getInstance().font, getMessage(), left + getWidth() / 2,
                        top + (getHeight() - 8) / 2, !active ? ACCENT : TEXT);
            }
        };
    }
}
