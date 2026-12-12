package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import net.minecraft.client.Minecraft;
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
    private static final int NAME_COLOR = 0x801A1C20;
    private static final int NAME_BACKGROUND = 0xFFF1F5FB;
    private static Connection origin;
    private static List<HubRoster.Node> nodes = List.of();
    private static long received;
    private static int offset, limit;

    private ClientHubTab() {}

    public static void receive(Connection connection, HubRoster roster) {
        if (connection != ClientHub.connection()) return;
        origin = connection;
        received = System.nanoTime();
        nodes = roster.ordered(ClientHubLogin.profileNode());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        origin = null;
        nodes = List.of();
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
        if (!mc.options.keyPlayerList.isDown() || mc.player == null || mc.options.hideGui) {
            offset = 0;
            return;
        }
        var g = event.getGuiGraphics();
        var font = mc.font;
        int count = nodes.size(), width = g.guiWidth();
        int column = Math.min(196, (width - 10) / count);
        int start = (width - count * column) / 2;
        int total = 0, longest = 1;
        for (var node : nodes) {
            total += node.rows().size();
            longest = Math.max(longest, node.rows().size());
        }
        int lines = Math.min(longest, Math.max(1, (g.guiHeight() - 69) / 12));
        limit = longest - lines;
        offset = Math.min(offset, limit);
        g.fill(start, 6, start + count * column - 2, 24, 0xEF081A31);
        g.drawCenteredString(font, "COINT  GTO   §b•   §f" + total, width / 2, 11, 0xFFFFFF);
        for (int i = 0; i < count; i++) {
            var node = nodes.get(i);
            int x = start + i * column, right = x + column - 2;
            int first = Math.min(offset, Math.max(0, node.rows().size() - lines));
            int end = Math.min(node.rows().size(), first + lines);
            g.fill(x, 26, right, 43, node.lobby() ? 0xED154558 : 0xED174895);
            String online = node.rows().size() + "/" + node.slots();
            g.drawString(font, font.plainSubstrByWidth(node.label(), Math.max(0, column - font.width(online) - 16)),
                    x + 5, 31, 0xFFFFFF, false);
            g.drawString(font, online, right - font.width(online) - 4, 31, 0x7DF5CE, false);
            g.fill(x, 43, right, 47 + 12 * Math.max(1, end - first), 0xE5081225);
            if (end == 0) g.drawCenteredString(font, "—", (x + right) / 2, 47, 0x8FAFCF);
            for (int j = first; j < end; j++) {
                var row = node.rows().get(j);
                int y = 47 + (j - first) * 12;
                if (row.uuid().equals(mc.player.getUUID())) g.fill(x, y - 2, right, y + 10, 0x884971A4);
                // The profile can put a section-sign colour immediately before the name.
                // Keep formatting on ranks, but render the actual nickname independently.
                int nameX = x + 4;
                int available = Math.max(0, column - 19);
                int nameIndex = row.display().lastIndexOf(row.name());
                if (nameIndex > 0 && font.width(row.display()) <= available) {
                    String prefix = row.display().substring(0, nameIndex);
                    g.drawString(font, prefix, nameX, y, 0xE1EDFF, false);
                    nameX += font.width(prefix);
                }
                String name = font.plainSubstrByWidth(row.name(), available);
                if (!name.isEmpty()) {
                    g.fill(nameX - 1, y - 1, nameX + font.width(name), y + 9, NAME_BACKGROUND);
                    g.drawString(font, name, nameX, y, NAME_COLOR, false);
                }
                int bars = row.ping() < 150 ? 3 : row.ping() < 300 ? 2 : 1;
                for (int k = 0; k < bars; k++) g.fill(right - 10 + k * 3, y + 5 - k * 2,
                        right - 8 + k * 3, y + 8, bars == 3 ? 0xFF40ECB6 : 0xFFFFBB54);
            }
        }
        if (limit > 0) g.drawCenteredString(font, "↕  " + (offset + 1) + "–" + (offset + lines) + " / " + longest,
                width / 2, 51 + 12 * lines, 0xDAEAFF);
    }
}
