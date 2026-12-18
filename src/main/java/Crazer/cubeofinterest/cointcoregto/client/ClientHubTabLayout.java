package Crazer.cubeofinterest.cointcoregto.client;

import java.util.Arrays;

final class ClientHubTabLayout {
    private ClientHubTabLayout() {}

    static int visibleRows(int height, int chatHeight) {
        // Vanilla anchors chat 40px above the bottom. Keep the header and scroll hint above it.
        return Math.max(1, Math.min(20, (height - 40 - chatHeight - 62) / 12));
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
