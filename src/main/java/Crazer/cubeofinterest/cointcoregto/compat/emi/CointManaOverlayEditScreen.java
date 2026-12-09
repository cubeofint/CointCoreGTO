package Crazer.cubeofinterest.cointcoregto.compat.emi;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;
import static Crazer.cubeofinterest.cointcoregto.client.GuiText.text;

public final class CointManaOverlayEditScreen extends Screen {

    public CointManaOverlayEditScreen() {
        super(label("mana_overlay.title"));
    }

    @Override
    protected void init() {
        this.addRenderableWidget(
                Button.builder(
                                label("mana_overlay.reset"),
                                button -> CointManaOverlayClientSettings.reset()
                        )
                        .bounds(this.width / 2 - 80, this.height - 56, 160, 20)
                        .build()
        );

        this.addRenderableWidget(
                Button.builder(
                                label("mana_overlay.done"),
                                button -> this.onClose()
                        )
                        .bounds(this.width / 2 - 80, this.height - 30, 160, 20)
                        .build()
        );
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        graphics.drawCenteredString(
                this.font,
                text("mana_overlay.title"),
                this.width / 2,
                20,
                0xFFFFFFFF
        );

        int x = this.width / 2 - 190;
        int y = 55;

        graphics.drawString(this.font, text("mana_overlay.move_title"), x, y, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_open"), x, y + 18, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_press"), x, y + 34, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_boxes"), x, y + 50, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_drag"), x, y + 66, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_save"), x, y + 82, 0xFFFFFFFF, true);

        graphics.drawString(this.font, text("mana_overlay.move_preview_a"), x, y + 116, 0xFFFFFFFF, true);
        graphics.drawString(this.font, text("mana_overlay.move_preview_b"), x, y + 132, 0xFFFFFFFF, true);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        CointManaOverlayClientSettings.save();
        super.onClose();
    }
}