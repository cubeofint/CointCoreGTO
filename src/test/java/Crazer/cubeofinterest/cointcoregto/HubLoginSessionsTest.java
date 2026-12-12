package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HubLoginSessionsTest {
    @Test void reconnectNeverReusesThePreviousConnectionsToken() {
        UUID player = UUID.randomUUID();
        var first = new HubLoginStore.Key(player);
        var second = new HubLoginStore.Key(player);
        assertEquals(first.player(), second.player());
        assertNotEquals(first.token(), second.token());
    }

    @Test void localSessionMustExpireWellBeforeAnotherNodeCanClaimIt() {
        assertTrue(HubLoginSessions.HANDOFF < TimeUnit.MILLISECONDS.toNanos(45000));
        assertTrue(HubLoginSessions.RENEW_INTERVAL * 2 < HubLoginSessions.LOCAL_LIMIT);
        assertTrue(HubLoginSessions.LOCAL_LIMIT * 2 <= TimeUnit.SECONDS.toNanos(HubLoginStore.LEASE_SECONDS));
    }
}
