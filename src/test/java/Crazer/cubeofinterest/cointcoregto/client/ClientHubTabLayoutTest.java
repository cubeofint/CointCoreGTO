package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class ClientHubTabLayoutTest {
    @Test void compactAtLargeGuiWidths() {
        int[] widths = {93, 87, 136};
        ClientHubTabLayout.fit(widths, 800);
        assertArrayEquals(new int[]{93, 87, 136}, widths);
    }

    @Test void narrowWindowLeavesRoomForPrefix() {
        int[] widths = {138, 82, 88};
        ClientHubTabLayout.fit(widths, 304);
        assertArrayEquals(new int[]{134, 82, 88}, widths);
    }

    @Test void longDisplayNamesShareRemainingWidth() {
        int[] widths = {256, 85, 200};
        ClientHubTabLayout.fit(widths, 270);
        assertArrayEquals(new int[]{92, 85, 92}, widths);
    }
}
