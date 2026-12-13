package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.Connection;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** Replaces only the list overlay while a current server snapshot is available. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientHubTab {
    private static final int PLAYER_ROW_BACKGROUND = 0x801A1C20;
    private static final int[] HEADER_INSETS = {3, 1, 1};
    private static final int[] ROW_INSETS = {2, 1};
    private static final int GAP = 3;
    private static final int NAME_MARGIN = 18;
    private static final int HEADER_MARGIN = 14;
    private static int[] widths;
    private static int measuredWidth;
    private static Connection origin;
    private static List<HubRoster.Node> nodes = List.of();
    private static long received;
    private static int offset, limit;

    private ClientHubTab() {}

    // Non-overlapping pixel strips keep the same opacity across the rounded edges.
    private static void roundedFill(GuiGraphics g, int left, int top, int right, int bottom, int color, int[] insets) {
        for (int inset : insets) {
            g.fill(left + inset, top, right - inset, top + 1, color);
            g.fill(left + inset, bottom - 1, right - inset, bottom, color);
            top++;
            bottom--;
        }
        g.fill(left, top, right, bottom, color);
    }

    public static void receive(Connection connection, HubRoster roster) {
        if (connection != ClientHub.connection()) return;
        origin = connection;
        received = System.nanoTime();
        nodes = roster.ordered(ClientHubLogin.profileNode());
        widths = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        origin = null;
        nodes = List.of();
        widths = null;
        offset = limit = 0;
    }

    private static boolean active() {
        return !nodes.isEmpty() && origin != null && origin == ClientHub.connection()
                && System.nanoTime() - received < 20_000_000_000L;
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (limit == 0 || !active() || mc.screen != null || !mc.options.keyPlayerList.isDown()) return;
        offset = Mth.clamp(offset - (int) Math.signum(event.getScrollDelta()) * 3, 0, limit);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void render(RenderGuiOverlayEvent.Pre event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.PLAYER_LIST.id()) || !active()) return;
        event.setCanceled(true);
        var mc = Minecraft.getInstance();
        boolean visible = mc.options.keyPlayerList.isDown() && mc.player != null && !mc.options.hideGui;
        // Jade and other HUDs check the vanilla flag even when our overlay replaces the list.
        mc.gui.getTabList().setVisible(visible);
        if (!visible) {
            offset = 0;
            return;
        }
        var g = event.getGuiGraphics();
        var font = mc.font;
        int count = nodes.size(), width = g.guiWidth();
        if (widths == null || measuredWidth != width) {
            widths = new int[count];
            for (int i = 0; i < count; i++) {
                var node = nodes.get(i);
                String online = node.rows().size() + "/" + node.slots();
                int wanted = font.width(node.label()) + font.width(online) + HEADER_MARGIN;
                for (var row : node.rows()) wanted = Math.max(wanted, font.width(row.display()) + NAME_MARGIN);
                widths[i] = Math.max(wanted, 64);
            }
            ClientHubTabLayout.fit(widths, width - 10 - GAP * (count - 1));
            measuredWidth = width;
        }
        int span = GAP * (count - 1);
        for (int column : widths) span += column;
        int start = (width - span) / 2;
        int total = 0, longest = 1;
        for (var node : nodes) {
            total += node.rows().size();
            longest = Math.max(longest, node.rows().size());
        }
        int lines = Math.min(longest, Math.max(1, (g.guiHeight() - 69) / 12));
        limit = longest - lines;
        offset = Math.min(offset, limit);
        roundedFill(g, start, 6, start + span, 24, 0xEF081A31, HEADER_INSETS);
        g.drawCenteredString(font, "COINT  GTO   §b•   §f" + total, width / 2, 11, 0xFFFFFF);
        int left = start;
        for (int i = 0; i < count; i++) {
            var node = nodes.get(i);
            int column = widths[i], x = left, right = x + column;
            left = right + GAP;
            int first = Math.min(offset, Math.max(0, node.rows().size() - lines));
            int end = Math.min(node.rows().size(), first + lines);
            roundedFill(g, x, 26, right, 43, node.lobby() ? 0xED154558 : 0xED174895, HEADER_INSETS);
            String online = node.rows().size() + "/" + node.slots();
            g.drawString(font, font.plainSubstrByWidth(node.label(), Math.max(0, column - font.width(online) - HEADER_MARGIN)),
                    x + 5, 31, 0xFFFFFF, false);
            g.drawString(font, online, right - font.width(online) - 4, 31, 0x7DF5CE, false);
            if (end == 0) {
                roundedFill(g, x, 45, right, 56, PLAYER_ROW_BACKGROUND, ROW_INSETS);
                g.drawCenteredString(font, "—", (x + right) / 2, 47, 0xE1EDFF);
            }
            for (int j = first; j < end; j++) {
                var row = node.rows().get(j);
                int y = 47 + (j - first) * 12;
                roundedFill(g, x, y - 2, right, y + 9, PLAYER_ROW_BACKGROUND, ROW_INSETS);
                if (row.uuid().equals(mc.player.getUUID())) g.fill(x + 1, y - 1, x + 2, y + 8, 0xFF7DB9FF);
                int available = Math.max(0, column - NAME_MARGIN);
                String name = font.width(row.display()) <= available ? row.display() : font.plainSubstrByWidth(row.name(), available);
                g.drawString(font, name, x + 4, y, 0xFFFFFF, true);
                int bars = row.ping() < 150 ? 3 : row.ping() < 300 ? 2 : 1;
                for (int k = 0; k < bars; k++) g.fill(right - 10 + k * 3, y + 5 - k * 2,
                        right - 8 + k * 3, y + 8, bars == 3 ? 0xFF40ECB6 : 0xFFFFBB54);
            }
        }
        if (limit > 0) g.drawCenteredString(font, "↕  " + (offset + 1) + "–" + (offset + lines) + " / " + longest,
                width / 2, 51 + 12 * lines, 0xDAEAFF);
    }
}
