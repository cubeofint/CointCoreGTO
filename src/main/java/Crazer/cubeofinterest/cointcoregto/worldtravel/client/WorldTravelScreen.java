package Crazer.cubeofinterest.cointcoregto.worldtravel.client;

import Crazer.cubeofinterest.cointcoregto.client.ClientHub;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Entry;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Status;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;

final class WorldTravelScreen extends Screen {
    private static final int PANEL = 0xEE1B2028;
    private static final int CARD = 0xFF2D3440;
    private static final int CARD_HOVER = 0xFF425264;
    private static final int ACCENT = 0xFF78DACC;
    private static final int LOCKED = 0xFFFF9C81;
    private static final int MUTED = 0xFFBEC7D5;
    private static final int HEADER = 31;
    private static final int FOOTER = 30;
    private static final int CARD_HEIGHT = 56;
    private static final int GAP = 6;

    private final Connection connection;
    private final List<Entry> entries;
    private final List<DestinationCard> cards = new ArrayList<>();
    private List<Entry> filtered;
    private int tier = -1;
    private int page;
    private int left, top, panelWidth, panelHeight, pageY;
    private Button previous, next;

    WorldTravelScreen(Connection connection, List<Entry> entries) {
        super(label("world_travel.title"));
        this.connection = connection;
        this.entries = entries;
        filtered = entries;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(570, width - 16);
        int contentWidth = panelWidth - 20;
        int columns = Math.max(1, Math.min(3, (contentWidth + GAP) / (120 + GAP)));
        int rows = Math.max(1, Math.min(4, (height - HEADER - FOOTER - 12) / (CARD_HEIGHT + GAP)));
        int cardWidth = (contentWidth - (columns - 1) * GAP) / columns;
        panelHeight = HEADER + rows * (CARD_HEIGHT + GAP) + FOOTER;
        left = (width - panelWidth) / 2;
        top = Math.max(4, (height - panelHeight) / 2);
        pageY = top + panelHeight - 24;
        int right = left + panelWidth;

        addRenderableWidget(Button.builder(label("common.close"), button -> onClose())
                .bounds(right - 70, top + 6, 60, 18).build());
        if (ClientHub.available())
            addRenderableWidget(Button.builder(label("hub.title"), button -> ClientHub.request())
                    .bounds(right - 136, top + 6, 60, 18).build());

        cards.clear();
        for (int i = 0; i < columns * rows; i++) {
            int x = left + 10 + (i % columns) * (cardWidth + GAP);
            int y = top + HEADER + (i / columns) * (CARD_HEIGHT + GAP);
            cards.add(addRenderableWidget(new DestinationCard(x, y, cardWidth)));
        }

        List<Integer> tiers = new ArrayList<>();
        tiers.add(-1);
        entries.stream().map(Entry::tier).distinct().sorted().forEach(tiers::add);
        CycleButton<Integer> filter = CycleButton.<Integer>builder(value ->
                        value < 0 ? label("world_travel.all") : label("world_travel.tier_value", value))
                .withValues(tiers).withInitialValue(tier).displayOnlyValue()
                .create(left + 10, pageY, 78, 18, label("world_travel.tier"), (button, value) -> {
                    tier = value;
                    filtered = tier < 0 ? entries : entries.stream().filter(entry -> entry.tier() == tier).toList();
                    setPage(0);
                });
        filter.active = tiers.size() > 1;
        addRenderableWidget(filter);

        previous = addRenderableWidget(Button.builder(Component.literal("<"), button -> setPage(page - 1))
                .bounds(right - 112, pageY, 24, 18).tooltip(Tooltip.create(label("common.previous_page"))).build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), button -> setPage(page + 1))
                .bounds(right - 34, pageY, 24, 18).tooltip(Tooltip.create(label("common.next_page"))).build());
        setPage(page);
    }

    private int pageCount() {
        return Math.max(1, (filtered.size() + cards.size() - 1) / cards.size());
    }

    private void setPage(int value) {
        page = Math.max(0, Math.min(value, pageCount() - 1));
        int start = page * cards.size();
        for (int i = 0; i < cards.size(); i++) {
            int index = start + i;
            cards.get(i).bind(index < filtered.size() ? filtered.get(index) : null);
        }
        previous.active = page > 0;
        next.active = page + 1 < pageCount();
    }

    @Override
    public void tick() {
        if (connection != WorldTravelClient.connection() || !connection.isConnected()) onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0 && pageCount() > 1 && mouseX >= left && mouseX < left + panelWidth
                && mouseY >= top + HEADER && mouseY < pageY) {
            setPage(page + (delta > 0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, PANEL);
        graphics.fill(left, top, left + panelWidth, top + 1, ACCENT);
        graphics.drawString(font, title, left + 10, top + 11, 0xFFFFFFFF);
        if (filtered.isEmpty()) {
            graphics.drawCenteredString(font, label("world_travel.empty"), width / 2, top + HEADER + 15, MUTED);
        }
        graphics.drawCenteredString(font, (page + 1) + " / " + pageCount(), left + panelWidth - 61, pageY + 5, MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static ItemStack icon(ResourceLocation dimension) {
        if (Level.OVERWORLD.location().equals(dimension)) return new ItemStack(Items.GRASS_BLOCK);
        if (Level.NETHER.location().equals(dimension)) return new ItemStack(Items.NETHERRACK);
        if (Level.END.location().equals(dimension)) return new ItemStack(Items.END_STONE);
        if ("ad_astra".equals(dimension.getNamespace()) || "gtocore".equals(dimension.getNamespace())) {
            ResourceLocation globe = ResourceLocation.tryParse("ad_astra:" + dimension.getPath() + "_globe");
            if (globe != null && BuiltInRegistries.ITEM.containsKey(globe)) return new ItemStack(BuiltInRegistries.ITEM.get(globe));
        }
        return new ItemStack(Items.COMPASS);
    }

    private final class DestinationCard extends AbstractButton {
        private Entry entry;
        private ItemStack icon = ItemStack.EMPTY;
        private List<FormattedCharSequence> detail = List.of();

        DestinationCard(int x, int y, int width) {
            super(x, y, width, CARD_HEIGHT, Component.empty());
        }

        private void bind(Entry value) {
            entry = value;
            visible = value != null;
            active = visible && value.status() == Status.OPEN;
            if (!visible) {
                setTooltip(null);
                return;
            }
            icon = icon(value.dimension());
            Component name = Component.literal(value.name());
            setMessage(name);
            Component description = switch (value.status()) {
                case OPEN -> Component.empty();
                case LOCKED -> Component.literal(value.detail());
                case UNAVAILABLE -> label("world_travel.unavailable_detail");
            };
            detail = font.split(description, getWidth() - 16);
            setTooltip(Tooltip.create(description.getString().isEmpty() ? name : name.copy().append("\n").append(description)));
        }

        @Override
        public void onPress() {
            if (entry == null || !active || connection != WorldTravelClient.connection()
                    || !WorldTravelNetwork.supports(connection)) return;
            WorldTravelNetwork.requestTravel(entry);
            onClose();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (entry == null) return;
            int x = getX();
            int y = getY();
            int end = x + getWidth();
            int color = switch (entry.status()) {
                case OPEN -> ACCENT;
                case LOCKED -> LOCKED;
                case UNAVAILABLE -> MUTED;
            };
            graphics.fill(x, y, end, y + getHeight(), isHoveredOrFocused() ? CARD_HOVER : CARD);
            graphics.fill(x, y, x + 2, y + getHeight(), color);
            graphics.renderItem(icon, x + 7, y + 7);
            String tierLabel = "T" + entry.tier();
            int tierWidth = font.width(tierLabel);
            graphics.drawString(font, tierLabel, end - 7 - tierWidth, y + 7, MUTED, false);
            int nameWidth = getWidth() - 38 - tierWidth;
            String name = entry.name();
            if (font.width(name) > nameWidth) {
                name = font.plainSubstrByWidth(name, Math.max(1, nameWidth - font.width("…"))) + "…";
            }
            graphics.drawString(font, name, x + 28, y + 7, 0xFFFFFFFF);
            graphics.drawString(font, switch (entry.status()) {
                case OPEN -> label("world_travel.open");
                case LOCKED -> label("world_travel.locked");
                case UNAVAILABLE -> label("world_travel.unavailable");
            }, x + 28, y + 20, color, false);
            for (int i = 0; i < Math.min(2, detail.size()); i++) {
                graphics.drawString(font, detail.get(i), x + 8, y + 33 + i * 10, MUTED, false);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
