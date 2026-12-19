package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.Collection;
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
    private record Column(int width, int[] lanes, FormattedCharSequence label, Component online, int onlineWidth,
                          FormattedCharSequence[] names) {
        int start(int lane) { return ClientHubTabLayout.start(names.length, lanes.length, lane); }
    }
    private static Column[] columns;
    private static Component title, empty, footer;
    private static int footerStart, footerLines;
    private static int measuredTableWidth, measuredRows;
    private static double measuredScale;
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
        ClientHub.updateGround(connection, roster);
        ClientHubBoard.receive(connection, roster);
        origin = connection;
        received = System.nanoTime();
        nodes = roster.ordered(ClientHubLogin.profileNode());
        invalidate();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        origin = null;
        nodes = List.of();
        invalidate();
        offset = limit = 0;
    }

    static void invalidate() {
        columns = null;
        footer = null;
    }

    private static Component heading(String value) {
        return Component.literal(value).withStyle(ClientHubTabFonts.heading());
    }

    private static Component body(String value) {
        return Component.literal(value).withStyle(ClientHubTabFonts.body());
    }

    private static FormattedCharSequence fit(Font font, Component text, int space) {
        if (font.width(text) <= space) return text.getVisualOrderText();
        return Language.getInstance().getVisualOrder(font.substrByWidth(text, Math.max(0, space)));
    }

    // Measure the styled text once per roster or GUI change. Keep the same font when clipping.
    private static void measure(Font font, int tableWidth, int maxRows, double scale) {
        int count = nodes.size(), total = 0;
        int[] sizes = nodes.stream().mapToInt(node -> node.rows().size()).toArray();
        int[] lanes = ClientHubTabLayout.lanes(sizes, tableWidth, maxRows);
        int[] widths = new int[Arrays.stream(lanes).sum()];
        int index = 0;
        Component[] labels = new Component[count], online = new Component[count];
        Component[][] names = new Component[count][];
        for (int i = 0; i < count; i++) {
            var node = nodes.get(i);
            total += node.rows().size();
            labels[i] = heading(node.label());
            online[i] = heading(node.rows().size() + "/" + node.slots());
            int header = font.width(labels[i]) + font.width(online[i]) + HEADER_MARGIN;
            names[i] = new Component[node.rows().size()];
            for (int lane = 0; lane < lanes[i]; lane++) {
                int wanted = Math.max(64, (header + lanes[i] - 1) / lanes[i]);
                int end = ClientHubTabLayout.start(sizes[i], lanes[i], lane + 1);
                for (int j = ClientHubTabLayout.start(sizes[i], lanes[i], lane); j < end; j++) {
                    names[i][j] = body(node.rows().get(j).display());
                    wanted = Math.max(wanted, font.width(names[i][j]) + NAME_MARGIN);
                }
                widths[index++] = wanted;
            }
        }
        ClientHubTabLayout.fit(widths, tableWidth - GAP * (widths.length - 1));
        Column[] result = new Column[count];
        index = 0;
        for (int i = 0; i < count; i++) {
            int[] parts = Arrays.copyOfRange(widths, index, index + lanes[i]);
            index += lanes[i];
            int span = Arrays.stream(parts).sum() + GAP * (parts.length - 1);
            int counter = font.width(online[i]);
            var rows = new FormattedCharSequence[names[i].length];
            var column = new Column(span, parts, fit(font, labels[i], span - counter - HEADER_MARGIN),
                    online[i], counter, rows);
            for (int lane = 0; lane < parts.length; lane++) {
                int available = parts[lane] - NAME_MARGIN;
                for (int j = column.start(lane); j < column.start(lane + 1); j++) {
                    Component name = names[i][j];
                    rows[j] = font.width(name) <= available ? name.getVisualOrderText()
                            : fit(font, body(nodes.get(i).rows().get(j).name()), available);
                }
            }
            result[i] = column;
        }
        title = heading("COINT  GTO   §b•   §f" + total);
        empty = body("—");
        columns = result;
        measuredTableWidth = tableWidth;
        measuredRows = maxRows;
        measuredScale = scale;
    }

    private static boolean active() {
        return !nodes.isEmpty() && origin != null && origin == ClientHub.connection()
                && System.nanoTime() - received < 20_000_000_000L;
    }

    public static Collection<String> suggestions(Collection<String> local, String input) {
        return active() ? ClientHubChatNames.merge(local, input, nodes) : local;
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
            offset = limit = 0;
            return;
        }
        var g = event.getGuiGraphics();
        var window = mc.getWindow();
        if (window.getWidth() <= 0 || window.getHeight() <= 0) return;
        double guiScale = window.getGuiScale();
        var chat = mc.gui.getChat();
        var viewport = ClientHubTabLayout.viewport(window.getWidth(), window.getHeight(), guiScale,
                Mth.ceil(chat.getHeight() * chat.getScale()));
        if (columns == null || measuredTableWidth != viewport.tableWidth()
                || measuredRows != viewport.rows() || measuredScale != guiScale) {
            measure(mc.font, viewport.tableWidth(), viewport.rows(), guiScale);
        }

        g.pose().pushPose();
        try {
            g.pose().scale(viewport.scale(), viewport.scale(), 1);
            renderTable(g, mc, viewport.width(), viewport.rows());
        } finally {
            g.pose().popPose();
        }
    }

    private static void renderTable(GuiGraphics g, Minecraft mc, int width, int maxRows) {
        var font = mc.font;
        int count = nodes.size();
        int span = GAP * (count - 1);
        int longest = 1;
        for (Column column : columns) {
            span += column.width();
            longest = Math.max(longest, column.start(1));
        }
        int start = (width - span) / 2;
        int lines = Math.min(longest, maxRows);
        limit = longest - lines;
        offset = Math.min(offset, limit);
        roundedFill(g, start, 6, start + span, 24, 0xEF081A31, HEADER_INSETS);
        g.drawCenteredString(font, title, width / 2, 11, 0xFFFFFF);
        int left = start;
        for (int i = 0; i < count; i++) {
            var node = nodes.get(i);
            Column column = columns[i];
            int x = left, right = x + column.width();
            left = right + GAP;
            roundedFill(g, x, 26, right, 43, node.lobby() ? 0xED154558 : 0xED174895, HEADER_INSETS);
            g.drawString(font, column.label(), x + 5, 31, 0xFFFFFF, false);
            g.drawString(font, column.online(), right - column.onlineWidth() - 4, 31, 0x7DF5CE, false);
            if (node.rows().isEmpty()) {
                roundedFill(g, x, 45, right, 56, PLAYER_ROW_BACKGROUND, ROW_INSETS);
                g.drawCenteredString(font, empty, (x + right) / 2, 47, 0xE1EDFF);
            }
            for (int lane = 0; lane < column.lanes().length; lane++) {
                int end = column.start(lane + 1);
                int first = Math.min(column.start(lane) + offset, Math.max(column.start(lane), end - lines));
                int edge = x + column.lanes()[lane];
                for (int j = first; j < Math.min(end, first + lines); j++) {
                    var row = node.rows().get(j);
                    int y = 47 + (j - first) * 12;
                    roundedFill(g, x, y - 2, edge, y + 9, PLAYER_ROW_BACKGROUND, ROW_INSETS);
                    if (row.uuid().equals(mc.player.getUUID())) g.fill(x + 1, y - 1, x + 2, y + 8, 0xFF7DB9FF);
                    g.drawString(font, column.names()[j], x + 4, y, 0xFFFFFF, true);
                    int bars = row.ping() < 150 ? 3 : row.ping() < 300 ? 2 : 1;
                    for (int k = 0; k < bars; k++) g.fill(edge - 10 + k * 3, y + 5 - k * 2,
                            edge - 8 + k * 3, y + 8, bars == 3 ? 0xFF40ECB6 : 0xFFFFBB54);
                }
                x = edge + GAP;
            }
        }
        if (limit > 0) {
            if (footer == null || footerStart != offset || footerLines != lines) {
                footer = heading("↕  " + (offset + 1) + "–" + (offset + lines) + " / " + longest);
                footerStart = offset;
                footerLines = lines;
            }
            g.drawCenteredString(font, footer, width / 2, 51 + 12 * lines, 0xDAEAFF);
        }
    }
}
