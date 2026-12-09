package Crazer.cubeofinterest.cointcoregto.worldtravel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QuestRequirementTest {
    @Test
    void anyAlternativeUnlocksTheWorld() {
        QuestRequirement rule = QuestRequirement.parse("A1 | B2");
        assertTrue(rule.isMet(Set.of(0xA1L)::contains));
        assertTrue(rule.isMet(Set.of(0xB2L)::contains));
        assertFalse(rule.isMet(Set.of(0xC3L)::contains));
    }

    @Test
    void everyQuestInOneGroupIsRequired() {
        QuestRequirement rule = QuestRequirement.parse("0xA1 & FFFFFFFFFFFFFFFF | C3 & D4");
        assertFalse(rule.isMet(Set.of(0xA1L, 0xC3L)::contains));
        assertFalse(rule.isMet(Set.of(-1L, 0xD4L)::contains));
        assertTrue(rule.isMet(Set.of(0xA1L, -1L)::contains));
        assertTrue(rule.isMet(Set.of(0xC3L, 0xD4L)::contains));
        assertEquals("Выполните (161 и -1) или (195 и 212)", rule.describe(Long::toString));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1111|", "1111 && 2222", "|1111", "1111,,2222", "0x", "G1", "10000000000000000"})
    void malformedExpressionsDoNotBecomeEmptyAlternatives(String text) {
        assertThrows(IllegalArgumentException.class, () -> QuestRequirement.parse(text));
    }
}
