package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.HistoryPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

final class HubHistoryScreen extends Screen {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy  HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final int ROW_HEIGHT = 32;
    private static int sequence;
    private final Connection connection;
    private final Deque<Long> newer = new ArrayDeque<>();
    private HistoryPage history;
    private long before;
    private int waiting, request, offset, visibleRows, left, top, panelWidth, panelHeight;
    private Control previous, next, refresh;

    private HubHistoryScreen(Connection connection) {
        super(label("hub.team_history"));
        this.connection = connection;
    }

    static void open(Connection connection) {
        if (!HubNetwork.hasDirectory(connection)) return;
        var screen = new HubHistoryScreen(connection);
        Minecraft.getInstance().setScreen(screen);
        screen.fetch();
    }

    private void fetch() {
        waiting = 240;
        request = ++sequence;
        HubNetwork.requestHistory(ClientHubLogin.profileNode(), before, request);
        updateButtons();
    }

    void receive(Connection source, int response, HistoryPage page) {
        if (source != connection || response != request) return;
        history = page;
        offset = 0;
        waiting = 0;
        updateButtons();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(506, width - 16);
        visibleRows = Math.max(1, Math.min(8, (height - 110) / ROW_HEIGHT));
        panelHeight = 94 + visibleRows * ROW_HEIGHT;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int w = Math.min(92, (panelWidth - 24 - GAP * 3) / 4);
        int x = (width - w * 4 - GAP * 3) / 2;
        int y = top + panelHeight - 31;
        previous = addRenderableWidget(new Control(label("hub.history_recent"), x, y, w, () -> {
            before = newer.pop();
            fetch();
        }));
        next = addRenderableWidget(new Control(label("hub.history_older"), x + w + GAP, y, w, () -> {
            newer.push(before);
            before = history.events().get(history.events().size() - 1).row();
            fetch();
        }));
        refresh = addRenderableWidget(new Control(label("common.refresh"), x + (w + GAP) * 2, y, w, () -> {
            before = 0;
            newer.clear();
            fetch();
        }));
        addRenderableWidget(new Control(label("hub.history_back"), x + (w + GAP) * 3, y, w, this::onClose));
        updateButtons();
    }

    private void updateButtons() {
        if (previous == null) return;
        previous.active = waiting == 0 && !newer.isEmpty();
        next.active = waiting == 0 && history != null && history.more() && !history.events().isEmpty();
        refresh.active = waiting == 0;
    }

    @Override
    public void onClose() {
        super.onClose();
        ClientHub.request();
    }

    @Override
    public void tick() {
        if (connection != ClientHub.connection() || !connection.isConnected()) {
            super.onClose();
        } else if (waiting > 0 && --waiting == 0) {
            history = null;
            updateButtons();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta == 0 || history == null) return false;
        int max = Math.max(0, history.events().size() - visibleRows);
        offset = Math.max(0, Math.min(max, offset + (delta < 0 ? 1 : -1)));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderBackground(graphics);
        panel(graphics, left, top, panelWidth, panelHeight);
        header(graphics, font, title, left, top, panelWidth);
        if (waiting > 0 || history == null || history.unavailable() || history.team().isEmpty()) {
            String key = waiting > 0 ? "hub.history_loading" : history == null || history.unavailable()
                    ? "hub.history_unavailable" : "hub.history_no_team";
            shortened(graphics, font, label(key), left + 14, top + 55, panelWidth - 28, MUTED);
        } else {
            shortened(graphics, font, Component.literal(history.team()), left + 14, top + 47, panelWidth - 28, BLUE);
            if (history.events().isEmpty())
                shortened(graphics, font, label("hub.history_empty"), left + 14, top + 72, panelWidth - 28, MUTED);
            for (int i = 0; i < visibleRows && offset + i < history.events().size(); i++) {
                var event = history.events().get(offset + i);
                int y = top + 62 + i * ROW_HEIGHT;
                card(graphics, left + 12, y, panelWidth - 24, ROW_HEIGHT - 4, false, false);
                Component detail = label("hub.history." + event.kind().name().toLowerCase(Locale.ROOT));
                if (!event.detail().isEmpty()) detail = detail.copy().append(" · ").append(Component.literal(event.detail()));
                shortened(graphics, font, detail, left + 20, y + 5, panelWidth - 40, TEXT);
                graphics.drawString(font, DATE.format(Instant.ofEpochMilli(event.time())), left + 20, y + 16, MUTED, false);
            }
        }
        super.render(graphics, mouseX, mouseY, delta);
    }
}
