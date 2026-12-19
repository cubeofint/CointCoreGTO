package Crazer.cubeofinterest.cointcoregto.client;

import java.util.Arrays;

final class ClientHubTabLayout {
    private static final double MAX_GUI_SCALE = 3.0;
    private static final int MIN_LAYOUT_WIDTH = 320;
    private static final int MIN_LAYOUT_HEIGHT = 108;
    private static final int FIRST_ROW_WITH_FOOTER = 74;

    private ClientHubTabLayout() {}

    record Viewport(int width, int tableWidth, int rows, float scale) {}

    static Viewport viewport(int framebufferWidth, int framebufferHeight, double guiScale, int chatHeight) {
        double guiWidth = framebufferWidth / guiScale;
        double guiHeight = framebufferHeight / guiScale;
        float scale = (float) Math.min(Math.min(1.0, MAX_GUI_SCALE / guiScale),
                Math.min(guiWidth / MIN_LAYOUT_WIDTH, guiHeight / MIN_LAYOUT_HEIGHT));
        int width = (int) (guiWidth / scale);
        int height = (int) (guiHeight / scale);
        int margin = Math.max(8, (width + 24) / 25);

        // Chat keeps Minecraft's scale and sits 40 GUI units above the bottom.
        int chatTop = (int) ((guiHeight - 40 - chatHeight) / scale);
        int bottom = Math.min(height - 8, Math.max(FIRST_ROW_WITH_FOOTER, chatTop));
        return new Viewport(width, width - 2 * margin, visibleRows(bottom), scale);
    }

    static int visibleRows(int bottom) {
        return Math.max(1, Math.min(20, (bottom - 62) / 12));
    }

    static int[] lanes(int[] counts, int width, int rows) {
        int[] lanes = new int[counts.length];
        Arrays.fill(lanes, 1);
        // Give the tallest server the next column, while leaving room for a nickname and ping.
        for (int used = counts.length; used < width / 86; used++) {
            int split = -1, tallest = rows;
            for (int i = 0; i < counts.length; i++) {
                int height = start(counts[i], lanes[i], 1);
                if (height > tallest && lanes[i] < 4) {
                    tallest = height;
                    split = i;
                }
            }
            if (split < 0) break;
            lanes[split]++;
        }
        return lanes;
    }

    // Consecutive slices preserve rank order and differ in height by at most one.
    static int start(int count, int lanes, int lane) {
        return lane * (count / lanes) + Math.min(lane, count % lanes);
    }

    // Leave compact columns unchanged and share the remaining space among the widest ones.
    static void fit(int[] widths, int available) {
        int[] sorted = widths.clone();
        Arrays.sort(sorted);
        int remaining = widths.length;
        for (int width : sorted) {
            int cap = Math.max(0, available / remaining);
            if (width > cap) {
                for (int i = 0; i < widths.length; i++) widths[i] = Math.min(widths[i], cap);
                return;
            }
            available -= width;
            remaining--;
        }
    }
}
