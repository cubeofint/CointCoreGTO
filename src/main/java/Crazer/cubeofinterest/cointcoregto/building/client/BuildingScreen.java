package Crazer.cubeofinterest.cointcoregto.building.client;

import Crazer.cubeofinterest.cointcoregto.building.BuildingNetwork;
import Crazer.cubeofinterest.cointcoregto.building.BuildingNetwork.Action;
import Crazer.cubeofinterest.cointcoregto.building.BuildingNetwork.View;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class BuildingScreen extends Screen {
    private static final int PANEL = 0xEE1B2028;
    private static final int SLOT = 0xFF2D3440;
    private static final int HOVER = 0xFF425264;
    private static final int SELECTED = 0xFF536983;
    private static final int ACCENT = 0xFF78DACC;
    private static final int MUTED = 0xFFBEC7D5;
    private static final int CELL_SIZE = 20;
    private static final int HEADER_HEIGHT = 48;
    private static final int FOOTER_HEIGHT = 123;
    private static final int REPLY_TIMEOUT = 100;

    private final ClientLevel level;
    private final List<Choice> palette;
    private final List<PaletteSlot> slots = new ArrayList<>();
    private List<Choice> filtered;
    private View view;
    private Choice selected;
    private Component status = Component.empty();
    private EditBox search;
    private Button previous, next, firstPoint, secondPoint, fill, stop, undo;
    private int panelX, panelY, panelWidth, panelHeight, gridX, gridY, gridBottom, columns, rows, page, waiting;

    private BuildingScreen(ClientLevel level, View view, List<ResourceLocation> palette) {
        super(label("title"));
        this.level = level;
        this.view = view;
        this.palette = choices(palette);
        filtered = this.palette;
    }

    public static void receive(Connection connection, ResourceLocation dimension, boolean open, View view,
                               String message, List<ResourceLocation> palette) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.getConnection() == null
                || client.getConnection().getConnection() != connection || !connection.isConnected()
                || !client.level.dimension().location().equals(dimension)) return;
        if (open && view != null) {
            client.setScreen(new BuildingScreen(client.level, view, palette));
        } else if (client.screen instanceof BuildingScreen screen && screen.level == client.level) {
            screen.view = view;
            screen.status = Component.literal(message);
            screen.waiting = 0;
            screen.updateButtons();
        }
    }

    @Override
    protected void init() {
        panelWidth = Math.min(350, width - 16);
        columns = Math.max(1, (panelWidth - 24) / CELL_SIZE);
        rows = Math.max(1, Math.min(7, (height - HEADER_HEIGHT - FOOTER_HEIGHT - 12) / CELL_SIZE));
        panelHeight = HEADER_HEIGHT + rows * CELL_SIZE + FOOTER_HEIGHT;
        panelX = (width - panelWidth) / 2;
        panelY = Math.max(4, (height - panelHeight) / 2);
        gridX = (width - columns * CELL_SIZE) / 2;
        gridY = panelY + HEADER_HEIGHT;
        gridBottom = gridY + rows * CELL_SIZE;

        addRenderableWidget(Button.builder(label("close"), button -> onClose())
                .bounds(panelX + panelWidth - 66, panelY + 5, 54, 18).build());
        int searchWidth = font.width(label("search")) + 8;
        String query = search == null ? "" : search.getValue();
        search = addRenderableWidget(new EditBox(font, panelX + 12 + searchWidth, panelY + 26,
                panelWidth - 24 - searchWidth, 16, label("search")));
        search.setMaxLength(64);
        search.setValue(query);

        slots.clear();
        for (int i = 0; i < columns * rows; i++) {
            slots.add(addRenderableWidget(new PaletteSlot(gridX + (i % columns) * CELL_SIZE,
                    gridY + (i / columns) * CELL_SIZE)));
        }
        previous = pageButton("<", width / 2 - 68, -1, "previous");
        next = pageButton(">", width / 2 + 38, 1, "next");
        int half = (panelWidth - 30) / 2;
        firstPoint = button("point_one", panelX + 12, gridBottom + 32, half, Action.POINT_ONE);
        secondPoint = button("point_two", panelX + panelWidth - 12 - half, gridBottom + 32, half, Action.POINT_TWO);
        firstPoint.setTooltip(Tooltip.create(label("point_tip")));
        secondPoint.setTooltip(Tooltip.create(label("point_tip")));
        int third = (panelWidth - 36) / 3;
        fill = button("fill", panelX + 12, gridBottom + 77, third, Action.FILL);
        stop = button("stop", panelX + 18 + third, gridBottom + 77, third, Action.CANCEL);
        undo = button("undo", panelX + 24 + 2 * third, gridBottom + 77, third, Action.UNDO);
        search.setResponder(this::filter);
        changePage(0);
    }

    private Button pageButton(String arrow, int x, int direction, String tooltip) {
        return addRenderableWidget(Button.builder(Component.literal(arrow), button -> changePage(direction))
                .bounds(x, gridBottom + 2, 30, 16).tooltip(Tooltip.create(label(tooltip))).build());
    }

    private Button button(String key, int x, int y, int buttonWidth, Action action) {
        return addRenderableWidget(Button.builder(label(key), button -> request(action))
                .bounds(x, y, buttonWidth, 18).build());
    }

    private void filter(String input) {
        String query = input.strip().toLowerCase(Locale.ROOT);
        filtered = query.isEmpty() ? palette : palette.stream()
                .filter(choice -> choice.name.getString().toLowerCase(Locale.ROOT).contains(query)
                        || choice.id.toString().contains(query)).toList();
        page = 0;
        changePage(0);
    }

    private int pageCount() {
        return Math.max(1, (filtered.size() + slots.size() - 1) / slots.size());
    }

    private void changePage(int change) {
        page = Math.max(0, Math.min(page + change, pageCount() - 1));
        int start = page * slots.size();
        for (int i = 0; i < slots.size(); i++) {
            int index = start + i;
            slots.get(i).bind(index < filtered.size() ? filtered.get(index) : null);
        }
        updateButtons();
    }

    private void updateButtons() {
        previous.active = page > 0;
        next.active = page + 1 < pageCount();
        boolean ready = view != null && waiting == 0;
        boolean idle = ready && !view.active();
        firstPoint.active = idle;
        secondPoint.active = idle;
        fill.active = idle && selected != null && view.volume() > 0 && view.volume() <= view.limit();
        stop.active = ready && view.active();
        undo.active = idle && view.canUndo();
    }

    private void request(Action action) {
        waiting = REPLY_TIMEOUT;
        status = label("waiting");
        updateButtons();
        BuildingNetwork.request(level.dimension().location(), action, action == Action.FILL ? selected.id : null);
    }

    @Override
    public void tick() {
        if (minecraft.level != level || minecraft.getConnection() == null) {
            onClose();
            return;
        }
        search.tick();
        if (waiting > 0 && --waiting == 0) {
            status = label("no_reply");
            updateButtons();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0 && mouseX >= gridX && mouseX < gridX + columns * CELL_SIZE
                && mouseY >= gridY && mouseY < gridBottom) {
            changePage(delta > 0 ? -1 : 1);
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
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, PANEL);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, ACCENT);
        graphics.drawCenteredString(font, title, width / 2, panelY + 10, 0xFFFFFFFF);
        graphics.drawString(font, label("search"), panelX + 12, panelY + 30, MUTED);
        if (filtered.isEmpty()) graphics.drawCenteredString(font, label("empty"), width / 2, gridY + 5, MUTED);
        graphics.drawCenteredString(font, (page + 1) + " / " + pageCount(), width / 2, gridBottom + 6, MUTED);

        Component choice = selected == null ? label("choose_block") : selected.name;
        graphics.drawCenteredString(font, trim(choice, panelWidth - 24), width / 2, gridBottom + 21,
                selected == null ? MUTED : ACCENT);
        drawPoint(graphics, firstPoint, view == null ? null : view.first());
        drawPoint(graphics, secondPoint, view == null ? null : view.second());
        if (view != null) {
            boolean tooLarge = view.volume() > view.limit();
            Component volume = tooLarge ? label("too_large", view.limit()) : label("volume", view.volume(), view.limit());
            graphics.drawCenteredString(font, volume, width / 2, gridBottom + 64, tooLarge ? 0xFFFF9C81 : MUTED);
        }
        List<FormattedCharSequence> lines = font.split(status, panelWidth - 24);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            graphics.drawCenteredString(font, lines.get(i), width / 2, gridBottom + 100 + i * 10, MUTED);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawPoint(GuiGraphics graphics, Button button, BlockPos point) {
        Component position = point == null ? label("point_unset") : Component.literal(point.toShortString());
        graphics.drawCenteredString(font, trim(position, button.getWidth()), button.getX() + button.getWidth() / 2,
                gridBottom + 53, MUTED);
    }

    private String trim(Component text, int maxWidth) {
        String value = text.getString();
        if (font.width(value) <= maxWidth) return value;
        return font.plainSubstrByWidth(value, Math.max(0, maxWidth - font.width("…"))) + "…";
    }

    private static Component label(String key, Object... args) {
        // Keep this screen readable even when the pack does not load our language keys.
        String text = switch (key) {
            case "title" -> "Стройка";
            case "close" -> "Закрыть";
            case "search" -> "Поиск";
            case "previous" -> "Предыдущая страница";
            case "next" -> "Следующая страница";
            case "empty" -> "Блоки не найдены";
            case "choose_block" -> "Выберите блок";
            case "air" -> "Воздух (очистка)";
            case "point_one" -> "Точка 1";
            case "point_two" -> "Точка 2";
            case "point_tip" -> "Сохранить текущие координаты игрока";
            case "point_unset" -> "Не задана";
            case "volume" -> "%s / %s блоков";
            case "too_large" -> "Выделение превышает лимит в %s блоков";
            case "fill" -> "Заполнить";
            case "stop" -> "Остановить";
            case "undo" -> "Отменить";
            case "waiting" -> "Ждём ответ сервера…";
            case "no_reply" -> "Сервер пока не ответил";
            default -> key;
        };
        return Component.literal(args.length == 0 ? text : String.format(Locale.ROOT, text, args));
    }

    private static List<Choice> choices(List<ResourceLocation> palette) {
        List<Choice> result = new ArrayList<>();
        for (ResourceLocation id : palette) {
            var block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (block == null) continue;
            if (block == Blocks.AIR) {
                result.add(new Choice(id, label("air"), ItemStack.EMPTY));
                continue;
            }
            ItemStack icon = new ItemStack(block);
            if (!icon.isEmpty()) result.add(new Choice(id, icon.getHoverName(), icon));
        }
        result.sort(Comparator.comparing((Choice choice) -> choice.name.getString(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Choice::id));
        return result;
    }

    private record Choice(ResourceLocation id, Component name, ItemStack icon) {}

    private final class PaletteSlot extends AbstractButton {
        private Choice choice;

        PaletteSlot(int x, int y) {
            super(x, y, CELL_SIZE - 1, CELL_SIZE - 1, Component.empty());
        }

        void bind(Choice entry) {
            choice = entry;
            visible = active = entry != null;
            setMessage(entry == null ? Component.empty() : entry.name);
            setTooltip(entry == null ? null : Tooltip.create(Component.empty().append(entry.name)
                    .append("\n").append(Component.literal(entry.id.toString()).withStyle(ChatFormatting.GRAY))));
        }

        @Override
        public void onPress() {
            if (choice == null) return;
            selected = choice;
            updateButtons();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            boolean picked = selected == choice;
            graphics.fill(x, y, x + getWidth(), y + getHeight(), picked ? SELECTED : isHoveredOrFocused() ? HOVER : SLOT);
            if (picked) graphics.fill(x, y + getHeight() - 1, x + getWidth(), y + getHeight(), ACCENT);
            if (choice.icon.isEmpty()) graphics.drawCenteredString(font, "×", x + getWidth() / 2, y + 5, MUTED);
            else graphics.renderItem(choice.icon, x + 1, y + 1);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
