package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.client.GuiText.text;

final class HubScreen extends Screen {
    private static final int PANEL = 0xEE1B2028;
    private static final int ACCENT = 0xFF78DACC;
    private static final int MUTED = 0xFFBEC7D5;
    private static final int ROW = 25;

    private final Connection connection;
    private final List<Entry> entries;
    private int page, rows, left, top, panelWidth, panelHeight;

    HubScreen(Connection connection, List<Entry> entries) {
        super(label("hub.title"));
        this.connection = connection;
        this.entries = entries;
    }

    @Override
    protected void init() {
        clearWidgets();
        panelWidth = Math.min(350, width - 16);
        rows = Math.max(1, Math.min(8, (height - 72) / ROW));
        panelHeight = 62 + rows * ROW;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        page = Math.min(page, pageCount() - 1);
        int right = left + panelWidth;
        int offset = page * rows;
        int footer = top + panelHeight - 23;
        for (int i = 0; i < rows && offset + i < entries.size(); i++) {
            Entry entry = entries.get(offset + i);
            Component status = entry.current() ? label("hub.current") : switch (entry.phase()) {
                case ONLINE -> label("hub.online", entry.players());
                case RESTARTING -> label("hub.restarting");
                case OFFLINE -> label("hub.offline");
            };
            String text = text(entry.home() ? "hub.home_entry" : "hub.entry", entry.name(), status);
            int textWidth = panelWidth - 32;
            String label = font.width(text) <= textWidth ? text : font.plainSubstrByWidth(text, textWidth - font.width("…")) + "…";
            Button button = Button.builder(Component.literal(label), ignored -> select(entry))
                    .bounds(left + 10, top + 32 + i * ROW, panelWidth - 20, 20)
                    .tooltip(Tooltip.create(Component.literal(text))).build();
            button.active = entry.available();
            addRenderableWidget(button);
        }
        addRenderableWidget(Button.builder(label("common.close"), ignored -> onClose())
                .bounds(right - 70, top + 6, 60, 18).build());
        addRenderableWidget(Button.builder(label("common.refresh"), ignored -> ClientHub.request())
                .bounds(left + 10, footer, 72, 18).build());
        Button previous = addRenderableWidget(Button.builder(Component.literal("<"), ignored -> setPage(page - 1))
                .bounds(right - 112, footer, 26, 18).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), ignored -> setPage(page + 1))
                .bounds(right - 36, footer, 26, 18).build());
        previous.active = page > 0;
        next.active = page + 1 < pageCount();
    }

    private int pageCount() {
        return Math.max(1, (entries.size() + rows - 1) / rows);
    }

    private void setPage(int value) {
        page = Math.max(0, Math.min(pageCount() - 1, value));
        init();
    }

    private void select(Entry entry) {
        if (entry.available() && connection == ClientHub.connection() && connection.isConnected()) {
            HubNetwork.request(entry.id());
            onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int right = left + panelWidth;
        graphics.fill(left, top, right, top + panelHeight, PANEL);
        graphics.fill(left, top, right, top + 1, ACCENT);
        graphics.drawString(font, title, left + 10, top + 11, 0xFFFFFFFF);
        if (entries.isEmpty()) graphics.drawCenteredString(font, label("hub.empty"), width / 2, top + 36, MUTED);
        graphics.drawCenteredString(font, (page + 1) + " / " + pageCount(), right - 61, top + panelHeight - 18, MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
