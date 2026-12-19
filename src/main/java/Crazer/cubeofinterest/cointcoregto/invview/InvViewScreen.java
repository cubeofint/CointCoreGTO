package Crazer.cubeofinterest.cointcoregto.invview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.client.GuiText.text;

public final class InvViewScreen extends AbstractContainerScreen<InvViewMenu> {
    private Button mainButton;
    private Button enderButton;
    private Button curiosButton;
    private Button previousButton;
    private Button nextButton;

    public InvViewScreen(InvViewMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 220;
        imageHeight = menu.showsViewerInventory() ? 226 : 144;
    }

    @Override
    protected void init() {
        imageWidth = 220;
        imageHeight = menu.showsViewerInventory() ? 226 : 144;
        super.init();

        mainButton = addRenderableWidget(InvViewStyle.button(leftPos + 8, topPos + 21, 68, 18,
                label("inventory_view.main"), button -> switchMode(InvViewMode.MAIN, 0)));
        enderButton = addRenderableWidget(InvViewStyle.button(leftPos + 78, topPos + 21, 64, 18,
                label("inventory_view.ender"), button -> switchMode(InvViewMode.ENDER, 0)));
        curiosButton = addRenderableWidget(InvViewStyle.button(leftPos + 144, topPos + 21, 68, 18,
                Component.literal("Curios"), button -> switchMode(InvViewMode.CURIOS, 0)));

        if (menu.mode() == InvViewMode.CURIOS && menu.pageCount() > 1) {
            previousButton = addRenderableWidget(InvViewStyle.button(leftPos + 174, topPos + 2, 18, 16,
                    Component.literal("<"), button -> changePage(-1)));
            nextButton = addRenderableWidget(InvViewStyle.button(leftPos + 194, topPos + 2, 18, 16,
                    Component.literal(">"), button -> changePage(1)));
        }
        if (menu.mode() != InvViewMode.CURIOS || menu.pageCount() <= 1) {
            previousButton = null;
            nextButton = null;
        }
        updateButtons();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private void updateButtons() {
        if (mainButton != null) {
            mainButton.active = menu.mode() != InvViewMode.MAIN;
        }
        if (enderButton != null) {
            enderButton.active = menu.mode() != InvViewMode.ENDER;
        }
        if (curiosButton != null) {
            curiosButton.active = menu.mode() != InvViewMode.CURIOS;
        }
        if (previousButton != null) {
            previousButton.active = menu.page() > 0;
        }
        if (nextButton != null) {
            nextButton.active = menu.page() + 1 < menu.pageCount();
        }
    }

    private void switchMode(InvViewMode mode, int page) {
        InvViewNetwork.CHANNEL.sendToServer(new InvViewSwitchPacket(menu.targetId(), menu.targetName(), mode, page));
    }

    private void changePage(int delta) {
        int page = Math.max(0, Math.min(menu.pageCount() - 1, menu.page() + delta));
        if (page != menu.page()) {
            switchMode(InvViewMode.CURIOS, page);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        InvViewStyle.panel(graphics, leftPos, topPos, imageWidth, imageHeight);

        for (Slot slot : menu.slots) {
            InvViewStyle.slot(graphics, leftPos + slot.x, topPos + slot.y, slot == hoveredSlot);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        String state = menu.offline() ? "OFFLINE" : "ONLINE";
        int stateColor = menu.offline() ? 0xFFB45F : 0x62FF85;
        graphics.drawString(font, font.plainSubstrByWidth(menu.targetName(), 91), 9, 7, InvViewStyle.TEXT, false);
        graphics.drawString(font, state, 104, 7, stateColor, false);
        graphics.drawString(font, menu.editable() ? text("inventory_view.editable") : text("inventory_view.read_only"), 9, 124,
                menu.editable() ? 0x7DFF9A : 0xFFD36F, false);
        if (menu.showsViewerInventory()) {
            graphics.drawString(font, text("inventory_view.own_inventory"), 9, 135, 0xBFC9D8, false);
        }

        if (menu.mode() == InvViewMode.CURIOS) {
            if (menu.pageCount() > 1) {
                graphics.drawString(font, (menu.page() + 1) + "/" + menu.pageCount(), 153, 7, InvViewStyle.MUTED, false);
            }
            if (menu.targetSlotCount() == 0) {
                graphics.drawString(font, text("inventory_view.no_curios"), 12, 54, 0xBFC9D8, false);
            } else if (hoveredSlot != null) {
                int index = menu.slots.indexOf(hoveredSlot);
                String label = menu.targetSlotLabel(index);
                if (!label.isBlank()) {
                    graphics.drawString(font, font.plainSubstrByWidth(label, 100), 112, 124, InvViewStyle.ACCENT, false);
                }
            }
        }
    }
}
