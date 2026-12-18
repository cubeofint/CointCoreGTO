package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHubTabLayoutTest {
    @Test void splitOnlyTheCrowdedServerInEitherProfile() {
        int rows = ClientHubTabLayout.visibleRows(480, 90);
        assertArrayEquals(new int[]{1, 2, 1}, ClientHubTabLayout.lanes(new int[]{3, 35, 3}, 470, rows));
        assertArrayEquals(new int[]{2, 1, 1}, ClientHubTabLayout.lanes(new int[]{35, 4, 1}, 440, rows));
        assertEquals(18, ClientHubTabLayout.start(35, 2, 1));
        assertEquals(35, ClientHubTabLayout.start(35, 2, 2));
    }

    @Test void largeAndNarrowWindowsLeaveSpaceForChatAndKeepEveryPlayer() {
        assertArrayEquals(new int[]{4, 2, 1}, ClientHubTabLayout.lanes(new int[]{75, 40, 0}, 900, 20));
        int rows = ClientHubTabLayout.visibleRows(300, 90);
        assertTrue(62 + rows * 12 <= 300 - 40 - 90);
        assertTrue(rows > 0);
        assertArrayEquals(new int[]{1, 1, 1}, ClientHubTabLayout.lanes(new int[]{75, 40, 3}, 310, rows));
        for (int count = 0; count <= 75; count++) {
            for (int lanes = 1; lanes <= 4; lanes++) {
                assertEquals(0, ClientHubTabLayout.start(count, lanes, 0));
                assertEquals(count, ClientHubTabLayout.start(count, lanes, lanes));
                for (int i = 0; i < lanes; i++) {
                    int height = ClientHubTabLayout.start(count, lanes, i + 1) - ClientHubTabLayout.start(count, lanes, i);
                    assertTrue(height == count / lanes || height == count / lanes + 1);
                }
            }
        }
    }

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
