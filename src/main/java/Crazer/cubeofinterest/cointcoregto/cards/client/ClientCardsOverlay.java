package Crazer.cubeofinterest.cointcoregto.cards.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;


import Crazer.cubeofinterest.cointcoregto.cards.Cards;
import Crazer.cubeofinterest.cointcoregto.cards.PacketCardState;

/** While seated at a card table with its window closed: whose turn, the time left, the top card and your hand. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientCardsOverlay {

    private static final int W = 150, CARD_W = 14, CARD_H = 20;

    @SubscribeEvent
    public static void onOverlay(RenderGuiEvent.Post event) {
        PacketCardState state = ClientCards.state;
        Minecraft mc = Minecraft.getInstance();
        if (state == null || mc.player == null || mc.screen != null) {
            return;
        }
        Font font = mc.font;
        GuiGraphics graphics = event.getGuiGraphics();
        int right = graphics.guiWidth() - 4;
        int x = right - W, y = graphics.guiHeight() / 2 - 60;

        boolean playing = state.phase == PacketCardState.PHASE_PLAYING;
        boolean mine = playing && state.turn == state.you;
        int h = playing ? 32 + CARD_H + 8 + 12 : 34;
        graphics.fill(x - 4, y - 4, right + 2, y + h, mine ? 0xB0403000 : 0xA0000000);

        graphics.drawString(font, "§6" + GuiCardTable.tr("cointcoregto.cards.title"), x, y, 0xFFFFFF);
        y += 11;
        if (!playing) {
            graphics.drawString(font, 
                "§7" + I18n.get("cointcoregto.cards.hud.seated", state.names.size()),
                x,
                y,
                0xFFFFFF);
            graphics.drawString(font, "§8" + GuiCardTable.tr("cointcoregto.cards.hud.open"), x, y + 10, 0xFFFFFF);
            return;
        }

        long left = Math.max(0, state.msLeft - (System.currentTimeMillis() - ClientCards.receivedAt));
        String who = mine ? "§e" + GuiCardTable.tr("cointcoregto.cards.yourTurn")
            : state.turn >= 0 && state.turn < state.names.size()
                ? "§f"
                    + I18n.get("cointcoregto.cards.theirTurn", state.names.get(state.turn))
                : "";
        String time = (left <= 10_000 ? "§c" : "§7") + (left + 999) / 1000 + "s";
        graphics.drawString(font, who, x, y, 0xFFFFFF);
        graphics.drawString(font, time, right - font.width(time), y, 0xFFFFFF);
        y += 12;

        // The top card, the suit to follow, then the hand.
        if (state.top >= 0) {
            GuiCardTable.drawCard(graphics, font, state.top, x, y, CARD_W, CARD_H, 1F, false, state.suit);
        }
        if (state.suit >= 0 && state.suit < Cards.SUITS) {
            graphics.drawString(font, 
                GuiCardTable.suitName(state.suit),
                x + CARD_W + 4,
                y + 6,
                GuiCardTable.SUIT_COLORS[state.suit] & 0xFFFFFF);
        }
        int handX = x + 60;
        int n = state.hand.size();
        int step = n <= 1 ? CARD_W : Math.min(CARD_W + 1, (right - handX - CARD_W) / (n - 1));
        for (int i = 0; i < n; i++) {
            int card = state.hand.get(i);
            boolean fits = mine && Cards.playable(card, state.top, state.suit) && (!state.drew || i == n - 1);
            GuiCardTable.drawCard(graphics, font, card, handX + i * step, y - (fits ? 3 : 0), CARD_W, CARD_H, 1F, mine && !fits);
        }
        y += CARD_H + 8;
        graphics.drawString(font, "§8" + GuiCardTable.tr("cointcoregto.cards.hud.open"), x, y, 0xFFFFFF);
    }
}
