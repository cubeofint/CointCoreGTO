package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TradeAuditTest {
    @Test void eitherCoinPaymentMustSurviveTheItemFilter() {
        ItemStack[] none = new ItemStack[0];
        assertTrue(TradeAudit.skip(none, none, 0, 0));
        assertFalse(TradeAudit.skip(none, none, 1, 0));
        assertFalse(TradeAudit.skip(none, none, 0, 1));
    }

    @Test void noRiskIsNotTheSameAsOmitted() {
        assertFalse(TradeAudit.omitted(List.of()));
        assertFalse(TradeAudit.omitted(new ArrayList<>()));
    }

    @Test void followsTheExistingCointUiWarningThreshold() {
        assertEquals("[Normal] Обмен завершён", TradeAudit.title("[Normal] ", "Обмен завершён", 39));
        assertEquals("[Expert] ⚠ Подозрительный обмен · 40/100", TradeAudit.title("[Expert] ", "Обмен завершён", 40));
        assertEquals("⚠ Подозрительный обмен · 70/100", TradeAudit.title("", "Обычный", 70));
    }
}
