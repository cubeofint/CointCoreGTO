package Crazer.cubeofinterest.cointcoregto.worldtravel.client;

import Crazer.cubeofinterest.cointcoregto.client.ClientHub;
import Crazer.cubeofinterest.cointcoregto.worldtravel.QuestRequirement;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Entry;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Status;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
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
import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

final class WorldTravelScreen extends Screen {
    private static final int HEADER = 48;
    private static final int CARD_HEIGHT = 61;

    private final Connection connection;
    private final List<Entry> entries;
    private final List<DestinationCard> cards = new ArrayList<>();
    private List<Entry> filtered;
    private int tier = -1;
    private int page;
    private int left, top, panelWidth, panelHeight, pageY;
    private Control previous, next, firstAction;

    WorldTravelScreen(Connection connection, List<Entry> entries) {
        super(label("world_travel.title"));
        this.connection = connection;
        this.entries = entries;
        filtered = entries;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(700, width - 16);
        int contentWidth = panelWidth - 24;
        List<Integer> tiers = new ArrayList<>();
        tiers.add(-1);
        entries.stream().map(Entry::tier).distinct().sorted().forEach(tiers::add);
        int filterColumns = Math.max(1, (contentWidth + 4) / 37);
        int filterRows = (tiers.size() + filterColumns - 1) / filterColumns;
        boolean compactFilter = filterRows > 2 || (filterRows > 1 && height < 215);
        int footer = 41 + 24 * (compactFilter ? 1 : filterRows);
        int columns = Math.max(1, Math.min(3, (contentWidth + GAP) / (126 + GAP)));
        int rows = Math.max(1, Math.min(3, (height - HEADER - footer - 14) / (CARD_HEIGHT + GAP)));
        int cardWidth = (contentWidth - (columns - 1) * GAP) / columns;
        panelHeight = HEADER + rows * (CARD_HEIGHT + GAP) + footer;
        left = (width - panelWidth) / 2;
        top = Math.max(4, (height - panelHeight) / 2);
        pageY = top + panelHeight - 32;
        int right = left + panelWidth;

        var commands = minecraft.getConnection();
        firstAction = null;
        if (commands != null && commands.getCommands().getRoot().getChild("dset") != null) {
            firstAction = addRenderableWidget(new Control(label("world_travel.build"), right - 83, top + 9, 70,
                    () -> commands.sendCommand("dset")));
        }
        Control projects = projectButton(connection, firstAction == null ? right - 13 : firstAction.getX() - GAP, top + 9);
        if (projects != null) firstAction = addRenderableWidget(projects);

        cards.clear();
        for (int i = 0; i < columns * rows; i++) {
            int x = left + 12 + (i % columns) * (cardWidth + GAP);
            int y = top + HEADER + (i / columns) * (CARD_HEIGHT + GAP);
            cards.add(addRenderableWidget(new DestinationCard(x, y, cardWidth)));
        }

        if (compactFilter) {
            addRenderableWidget(CycleButton.<Integer>builder(WorldTravelScreen::tierLabel)
                    .withValues(tiers).withInitialValue(tier).displayOnlyValue()
                    .create(width / 2 - 40, pageY - 25, 80, 20, label("world_travel.tier"), (button, value) -> selectTier(value)));
        } else {
            for (int i = 0; i < tiers.size(); i++) {
                int row = i / filterColumns;
                int count = Math.min(filterColumns, tiers.size() - row * filterColumns);
                int x = (width - (count * 37 - 4)) / 2 + i % filterColumns * 37;
                int selected = tiers.get(i);
                var button = new Control(tierLabel(selected), x, pageY - 25 - (filterRows - 1 - row) * 24,
                        33, tier == selected, () -> selectTier(selected));
                addRenderableWidget(button);
            }
        }

        boolean servers = ClientHub.available();
        int navWidth = Math.min(82, (contentWidth - (servers ? 3 : 2) * GAP) / (servers ? 4 : 3));
        int nav = (width - (servers ? 4 : 3) * navWidth - (servers ? 3 : 2) * GAP) / 2;
        previous = addRenderableWidget(new Control(Component.literal("‹"), nav, pageY, navWidth, () -> setPage(page - 1)));
        previous.setTooltip(Tooltip.create(label("common.previous_page")));
        nav += navWidth + GAP;
        addRenderableWidget(new Control(label("common.close"), nav, pageY, navWidth, this::onClose));
        nav += navWidth + GAP;
        next = addRenderableWidget(new Control(Component.literal("›"), nav, pageY, navWidth, () -> setPage(page + 1)));
        next.setTooltip(Tooltip.create(label("common.next_page")));
        if (servers) addRenderableWidget(new Control(label("hub.title"), nav + navWidth + GAP, pageY, navWidth,
                ClientHub::request));
        setPage(page);
    }

    private static Component tierLabel(int value) {
        return value < 0 ? label("world_travel.all") : Component.literal("T" + value);
    }

    private void selectTier(int value) {
        if (tier == value) return;
        tier = value;
        filtered = tier < 0 ? entries : entries.stream().filter(entry -> entry.tier() == tier).toList();
        page = 0;
        rebuildWidgets();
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
        panel(graphics, left, top, panelWidth, panelHeight);
        header(graphics, font, title, left, top, panelWidth, firstAction);
        if (filtered.isEmpty()) {
            graphics.drawCenteredString(font, label("world_travel.empty"), width / 2, top + HEADER + 15, MUTED);
        }
        if (pageCount() > 1) graphics.drawCenteredString(font, (page + 1) + " / " + pageCount(),
                left + panelWidth - 28, top + panelHeight - 24, MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static Component questDescription(String detail) {
        if (!ClientQuestFile.exists()) return Component.literal(detail);
        return Component.literal(QuestRequirement.resolveTitles(detail, id -> {
            var quest = ClientQuestFile.INSTANCE.getQuest(id);
            return quest == null ? null : quest.getTitle().getString();
        }));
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
                case LOCKED -> questDescription(value.detail());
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
                case OPEN -> GREEN;
                case LOCKED -> GOLD;
                case UNAVAILABLE -> MUTED;
            };
            card(graphics, x, y, getWidth(), getHeight(), false, active && isHoveredOrFocused());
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
