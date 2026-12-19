package Crazer.cubeofinterest.cointcoregto.invview;

import Crazer.cubeofinterest.cointcoregto.HubInvViewSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.invview.InvViewService.CURIOS_PAGE_SIZE;

/** A read-only view of the inventory captured on the target player's server. */
public final class InvViewSnapshotScreen extends Screen {
    private static final int WIDTH = 224;
    private static final int HEIGHT = 172;
    private static final ItemStack UNKNOWN = new ItemStack(Items.BARRIER);
    private final String name;
    private final String node;
    private final EnumMap<InvViewMode, List<Entry>> entries = new EnumMap<>(InvViewMode.class);
    private final EnumMap<InvViewMode, Button> tabs = new EnumMap<>(InvViewMode.class);
    private InvViewMode mode = InvViewMode.MAIN;
    private int page, left, top;
    private Button previous, next;

    private record Entry(ItemStack item, String name, int count, String label) {}

    private InvViewSnapshotScreen(String name, String node, CompoundTag snapshot) {
        super(Component.literal("COINT · " + name));
        this.name = name;
        this.node = node;
        entries.put(InvViewMode.MAIN, read(snapshot, "Main"));
        entries.put(InvViewMode.ENDER, read(snapshot, "Ender"));
        entries.put(InvViewMode.CURIOS, read(snapshot, "Curios"));
    }

    public static void open(Connection connection, String name, String node, byte[] payload) {
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null || client.getConnection().getConnection() != connection) return;
        try {
            client.setScreen(new InvViewSnapshotScreen(name, node, HubInvViewSnapshot.decode(payload)));
        } catch (IOException | RuntimeException invalid) {
            if (client.player != null) client.player.displayClientMessage(
                    Component.literal("§cНе удалось прочитать снимок инвентаря."), false);
        }
    }

    private static List<Entry> read(CompoundTag snapshot, String key) {
        var slots = snapshot.getList(key, Tag.TAG_COMPOUND);
        var result = new ArrayList<Entry>(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.getCompound(i);
            var tag = slot.getCompound("Item");
            var id = ResourceLocation.tryParse(tag.getString("id"));
            ItemStack item = id != null && ForgeRegistries.ITEMS.containsKey(id)
                    ? ItemStack.of(tag) : ItemStack.EMPTY;
            result.add(new Entry(item, slot.getString("Name"), slot.getInt("Count"), slot.getString("Label")));
        }
        return List.copyOf(result);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        tabs.clear();
        addTab(InvViewMode.MAIN, 9, 68, label("inventory_view.main"));
        addTab(InvViewMode.ENDER, 80, 63, label("inventory_view.ender"));
        addTab(InvViewMode.CURIOS, 146, 69, Component.literal("Curios"));
        previous = addRenderableWidget(InvViewStyle.button(left + 166, top + 148, 18, 17,
                Component.literal("<"), button -> select(mode, page - 1)));
        next = addRenderableWidget(InvViewStyle.button(left + 196, top + 148, 18, 17,
                Component.literal(">"), button -> select(mode, page + 1)));
        select(mode, page);
    }

    private void addTab(InvViewMode tab, int x, int w, Component title) {
        tabs.put(tab, addRenderableWidget(InvViewStyle.button(left + x, top + 21, w, 18, title,
                button -> select(tab, 0))));
    }

    private int pages() {
        return mode == InvViewMode.CURIOS
                ? Math.max(1, (entries.get(mode).size() + CURIOS_PAGE_SIZE - 1) / CURIOS_PAGE_SIZE) : 1;
    }

    private void select(InvViewMode mode, int page) {
        this.mode = mode;
        this.page = Math.max(0, Math.min(pages() - 1, page));
        tabs.forEach((tab, button) -> button.active = tab != mode);
        previous.visible = next.visible = pages() > 1;
        previous.active = this.page > 0;
        next.active = this.page + 1 < pages();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        InvViewStyle.panel(graphics, left, top, WIDTH, HEIGHT);
        graphics.drawString(font, "COINT  /  " + name, left + 10, top + 8, InvViewStyle.TEXT, false);
        graphics.drawString(font, node, left + WIDTH - font.width(node) - 10, top + 8, InvViewStyle.ACCENT, false);
        graphics.drawString(font, label("inventory_view.snapshot"), left + 10, top + 153, InvViewStyle.MUTED, false);

        var list = entries.get(mode);
        int start = mode == InvViewMode.CURIOS ? page * CURIOS_PAGE_SIZE : 0;
        int end = mode == InvViewMode.CURIOS ? Math.min(list.size(), start + CURIOS_PAGE_SIZE) : list.size();
        Entry hovered = null;
        for (int i = start; i < end; i++) {
            int position = i - start;
            boolean equipment = mode == InvViewMode.MAIN && position >= 36;
            int x = left + (equipment ? 194 : 14 + (position % 9) * 19);
            int y = top + 49 + (equipment ? position - 36 : position / 9) * 19;
            boolean hover = mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16;
            var entry = list.get(i);
            InvViewStyle.slot(graphics, x, y, hover);
            if (!entry.item().isEmpty()) {
                graphics.renderItem(entry.item(), x, y);
                graphics.renderItemDecorations(font, entry.item(), x, y);
            } else if (entry.count() > 0) {
                graphics.renderItem(UNKNOWN, x, y);
            }
            if (hover) hovered = entry;
        }
        if (mode == InvViewMode.CURIOS && list.isEmpty()) {
            graphics.drawString(font, label("inventory_view.no_curios"), left + 14, top + 51, InvViewStyle.MUTED, false);
        }
        if (pages() > 1) {
            graphics.drawCenteredString(font, Integer.toString(page + 1), left + 190, top + 153, InvViewStyle.MUTED);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hovered != null) renderEntryTooltip(graphics, hovered, mouseX, mouseY);
    }

    private void renderEntryTooltip(GuiGraphics graphics, Entry entry, int x, int y) {
        List<Component> details = new ArrayList<>();
        if (!entry.item().isEmpty()) {
            details.addAll(Screen.getTooltipFromItem(minecraft, entry.item()));
        } else if (entry.count() > 0) {
            details.add(Component.literal(entry.name() + " ×" + entry.count()));
        }
        if (!entry.label().isEmpty()) details.add(Component.literal(entry.label()));
        if (!details.isEmpty()) graphics.renderTooltip(font, details, Optional.empty(), x, y);
    }
}
