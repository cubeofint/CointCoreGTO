package Crazer.cubeofinterest.cointcoregto.poll;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PollDefinitionTest {
    @Test
    void jsonRoundTripPreservesRussianAndMultilineDetails() {
        PollDefinition poll = new PollDefinition("gto-update", "Обновление?", "Первая строка\nВторая строка", List.of("Да", "Нет"));
        assertEquals(poll, PollDefinition.parse(poll.toJson()));
        assertThrows(UnsupportedOperationException.class, () -> poll.answers().add("Ещё"));
    }

    @Test
    void rejectsInvalidDraftsBeforeTheyReachClients() {
        assertThrows(RuntimeException.class, () -> PollDefinition.parse("null"));
        assertThrows(RuntimeException.class, () -> PollDefinition.parse("{}"));
        assertThrows(RuntimeException.class, () -> PollDefinition.parse("{\"id\":\"valid\",\"question\":\"Q\",\"answers\":[\" A \",\"A\"]}"));
        assertThrows(RuntimeException.class, () -> PollDefinition.parse("{\"id\":\"valid\",\"question\":\"Q\",\"answers\":[null,\"B\"]}"));
        assertThrows(IllegalArgumentException.class, () -> new PollDefinition("../bad", "Q", "", List.of("A", "B")));
        assertThrows(IllegalArgumentException.class, () -> new PollDefinition("id", "Q\nQ", "", List.of("A", "B")));
        assertThrows(IllegalArgumentException.class, () -> new PollDefinition("id", "Q", "", List.of("A")));
        assertThrows(IllegalArgumentException.class, () -> new PollDefinition("id", "Q", "x".repeat(1601), List.of("A", "B")));
    }
}
