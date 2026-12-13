package Crazer.cubeofinterest.cointcoregto.client;

import java.util.Arrays;

final class ClientHubTabLayout {
    private ClientHubTabLayout() {}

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
