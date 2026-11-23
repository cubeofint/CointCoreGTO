package Crazer.cubeofinterest.cointcoregto.kit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class KitPurchaseLedgerTest {
    @TempDir Path directory;
    @Test void offlineCreditAndReceiptSurviveRestartAndClaim() {
        Path file = directory.resolve("credits.json");
        UUID player = UUID.randomUUID(); String receipt = UUID.randomUUID().toString();
        KitPurchaseLedger store = new KitPurchaseLedger(file);
        assertEquals(3, store.credit(player, "starter", 3, receipt));
        assertTrue(store.consume(player, "starter"));
        KitPurchaseLedger reopened = new KitPurchaseLedger(file);
        assertEquals(2, reopened.credit(player, "starter", 3, receipt));
        assertEquals(2, reopened.balances(player).get("starter"));
        assertThrows(IllegalArgumentException.class, () -> reopened.credit(player, "starter", 4, receipt));
        assertThrows(IllegalArgumentException.class, () -> reopened.credit(UUID.randomUUID(), "starter", 3, receipt));
        assertTrue(reopened.consume(player, "starter"));
        assertTrue(reopened.consume(player, "starter"));
        assertFalse(reopened.consume(player, "starter"));
        assertTrue(new KitPurchaseLedger(file).balances(player).isEmpty());
    }
    @Test void corruptFileNeverResetsPaidBalance() throws Exception {
        Path file = directory.resolve("credits.json"); Files.writeString(file, "null");
        assertThrows(IllegalStateException.class, () -> new KitPurchaseLedger(file).balance(UUID.randomUUID(), "starter"));
    }
    @Test void failedWriteDoesNotCreditOrConsume() throws Exception {
        Path parent = directory.resolve("blocked"); Files.writeString(parent, "file");
        KitPurchaseLedger store = new KitPurchaseLedger(parent.resolve("credits.json"));
        UUID player = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> store.credit(player, "starter", 1, UUID.randomUUID().toString()));
        assertEquals(0, store.balance(player, "starter"));
    }
    @Test void overflowLeavesPreviousStateIntact() throws Exception {
        UUID player = UUID.randomUUID(); Path file = directory.resolve("credits.json");
        Files.writeString(file, "{\"balances\":{\"" + player + "/starter\":2147483647},\"receipts\":{}}");
        KitPurchaseLedger store = new KitPurchaseLedger(file);
        assertThrows(ArithmeticException.class, () -> store.credit(player, "starter", 1, UUID.randomUUID().toString()));
        assertEquals(Integer.MAX_VALUE, new KitPurchaseLedger(file).balance(player, "starter"));
    }
}
