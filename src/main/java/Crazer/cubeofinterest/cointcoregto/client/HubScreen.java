package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.Entry;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

final class HubScreen extends Screen {
    private static final int CARD_HEIGHT = 72;
    private final Connection connection;
    private final List<ServerCard> cards = new ArrayList<>();
    private List<Entry> entries;
    private boolean travel;
    private Control projects;
    private int page, pageSize, ticks, left, top, panelWidth, panelHeight;

    HubScreen(Connection connection, List<Entry> entries, boolean travel) {
        super(label("hub.title"));
        this.connection = connection;
        this.entries = entries;
        this.travel = travel;
    }

    boolean receives(Connection source) {
        return connection == source;
    }

    void update(List<Entry> updated, boolean travelAvailable) {
        if (entries.equals(updated) && travel == travelAvailable) return;
        boolean sameCards = travel == travelAvailable
                && entries.stream().map(Entry::id).toList().equals(updated.stream().map(Entry::id).toList());
        entries = updated;
        travel = travelAvailable;
        if (sameCards) {
            for (int i = 0; i < cards.size(); i++) cards.get(i).bind(entries.get(page * pageSize + i));
        } else {
            rebuildWidgets();
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(625, width - 16);
        int content = panelWidth - 24;
        int columns = Math.max(1, Math.min(3, (content + GAP) / (126 + GAP)));
        int rows = Math.max(1, Math.min((entries.size() + columns - 1) / columns,
                (height - 109) / (CARD_HEIGHT + GAP)));
        pageSize = columns * rows;
        page = Math.min(page, pageCount() - 1);
        int cardWidth = (content - (columns - 1) * GAP) / columns;
        panelHeight = 91 + rows * (CARD_HEIGHT + GAP);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        projects = projectButton(connection, left + panelWidth - 13, top + 9);
        if (projects != null) addRenderableWidget(projects);
        cards.clear();
        int start = page * pageSize;
        int count = Math.min(pageSize, entries.size() - start);
        for (int i = 0; i < count; i++) {
            int row = i / columns;
            int rowCount = Math.min(columns, count - row * columns);
            int x = (width - rowCount * cardWidth - (rowCount - 1) * GAP) / 2 + i % columns * (cardWidth + GAP);
            int y = top + 49 + row * (CARD_HEIGHT + GAP);
            cards.add(addRenderableWidget(new ServerCard(x, y, cardWidth, entries.get(start + i))));
        }

        List<Component> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (travel) {
            labels.add(label("world_travel.title"));
            actions.add(() -> {
                if (!WorldTravelNetwork.supports(connection)) return;
                onClose();
                WorldTravelNetwork.requestOpen();
            });
        }
        if (HubNetwork.hasDirectory(connection)) {
            labels.add(label("hub.team_history"));
            actions.add(() -> HubHistoryScreen.open(connection));
        }
        labels.add(label("common.close"));
        actions.add(this::onClose);
        int navWidth = Math.min(108, (content - (labels.size() - 1) * GAP) / labels.size());
        int navLeft = (width - labels.size() * navWidth - (labels.size() - 1) * GAP) / 2;
        for (int i = 0; i < labels.size(); i++) {
            addRenderableWidget(new Control(labels.get(i), navLeft + i * (navWidth + GAP),
                    top + panelHeight - 33, navWidth, actions.get(i)));
        }
        if (pageCount() > 1) {
            addRenderableWidget(new Control(Component.literal("‹"), left + 12, top + panelHeight - 33, 22,
                    () -> setPage(page - 1))).active = page > 0;
            addRenderableWidget(new Control(Component.literal("›"), left + panelWidth - 34, top + panelHeight - 33, 22,
                    () -> setPage(page + 1))).active = page + 1 < pageCount();
        }
    }

    private int pageCount() {
        return Math.max(1, (entries.size() + pageSize - 1) / pageSize);
    }

    private void setPage(int value) {
        if (value >= 0 && value < pageCount() && value != page) {
            page = value;
            rebuildWidgets();
        }
    }

    @Override
    public void tick() {
        if (connection != ClientHub.connection() || !connection.isConnected()) {
            onClose();
        } else if (++ticks % 100 == 0) {
            ClientHub.request();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        panel(graphics, left, top, panelWidth, panelHeight);
        header(graphics, font, title, left, top, panelWidth, projects);
        if (entries.isEmpty()) graphics.drawCenteredString(font, label("hub.empty"), width / 2, top + 66, MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private final class ServerCard extends AbstractButton {
        private Entry entry;

        ServerCard(int x, int y, int width, Entry entry) {
            super(x, y, width, CARD_HEIGHT, Component.empty());
            bind(entry);
        }

        void bind(Entry value) {
            entry = value;
            active = entry.available();
            setMessage(Component.literal(entry.name()).append(" · ").append(status()));
            setTooltip(Tooltip.create(entry.otherProfile() ? label("hub.other_profile", entry.name()) : getMessage()));
        }

        private Component status() {
            return switch (entry.phase()) {
                case ONLINE -> entry.slots() > 0
                        ? label("hub.status_slots", entry.players(), entry.slots()) : label("hub.online", entry.players());
                case RESTARTING -> label("hub.restarting");
                case OFFLINE -> label("hub.offline");
            };
        }

        @Override
        public void onPress() {
            if (entry.available() && connection == ClientHub.connection() && connection.isConnected()) {
                ClientHub.select(entry.id());
                onClose();
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int pad = 9;
            card(graphics, x, y, getWidth(), getHeight(), entry.current(), active && isHoveredOrFocused());
            int available = getWidth() - pad * 2;
            shortened(graphics, font, Component.literal(entry.name()), x + pad, y + 9, available, TEXT);
            Component status = status();
            if (entry.phase() == HubNetwork.Phase.ONLINE && entry.tps10() > 0) {
                status = status.copy().append("  ·  TPS " + String.format(Locale.ROOT, "%.1f", entry.tps10() / 10.0));
            }
            int color = switch (entry.phase()) {
                case ONLINE -> GREEN;
                case RESTARTING -> GOLD;
                case OFFLINE -> MUTED;
            };
            shortened(graphics, font, status, x + pad, y + 24, available, color);
            if (entry.current()) shortened(graphics, font, label("hub.current"), x + pad, y + 38, available, BLUE);
            if (entry.home()) shortened(graphics, font, label("hub.home"), x + pad, y + (entry.current() ? 52 : 38), available, GOLD);
            if (entry.available() || entry.otherProfile()) shortened(graphics, font,
                    entry.otherProfile() ? label("hub.switch_profile") : label("hub.click_to_join"), x + pad, y + 53, available, MUTED);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
