package Crazer.cubeofinterest.cointcoregto.poll;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PollQueueTest {
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private PollStore.Snapshot snapshot(String id, String tier, long remaining, UUID... voted) {
        return new PollStore.Snapshot(new PollStore.Poll(
                new PollDefinition(id, "Вопрос " + id, "", List.of("Да", "Нет", "Воздержаться")), tier, remaining), Set.of(voted));
    }

    @Test
    void eachPlayerGetsTheirOldestUnansweredQuestion() {
        var polls = List.of(snapshot("first", "all", 5000, alice), snapshot("second", "all", 5000, bob));
        assertEquals("second", PollQueue.next(polls, alice, null, Set.of(), 0, poll -> true).definition().id());
        assertEquals("first", PollQueue.next(polls, bob, null, Set.of(), 0, poll -> true).definition().id());
    }

    @Test
    void threeQuestionsAdvanceImmediatelyWhileAllPollsStayActive() {
        var polls = List.of(snapshot("first", "all", 5000), snapshot("second", "all", 5000), snapshot("third", "all", 5000));
        Set<String> acknowledged = new HashSet<>();
        String visible = null;
        for (String id : List.of("first", "second", "third")) {
            var next = PollQueue.next(polls, alice, visible, acknowledged, 0, poll -> true);
            assertEquals(id, next.definition().id());
            visible = id;
            acknowledged.add(id); // The next storage refresh has not arrived yet.
        }
        assertNull(PollQueue.next(polls, alice, visible, acknowledged, 0, poll -> true));
        assertEquals("first", PollQueue.next(polls, bob, null, Set.of(), 0, poll -> true).definition().id());
        assertEquals(3, polls.size());
    }

    @Test
    void newlyEligibleEarlierPollDoesNotInterruptTheVisibleQuestion() {
        var polls = List.of(snapshot("earlier", "expert", 5000), snapshot("visible", "all", 5000));
        assertEquals("visible", PollQueue.next(polls, alice, null, Set.of(), 0,
                poll -> poll.tier().equals("all")).definition().id());
        assertEquals("visible", PollQueue.next(polls, alice, "visible", Set.of(), 0, poll -> true).definition().id());
        assertEquals("earlier", PollQueue.next(polls, alice, "visible", Set.of("visible"), 0, poll -> true).definition().id());
    }

    @Test
    void expiryOfOnePollDoesNotEndTheOthers() {
        var polls = List.of(snapshot("short", "all", 1000), snapshot("long", "all", 2000));
        assertEquals("short", PollQueue.next(polls, alice, null, Set.of(), 999, poll -> true).definition().id());
        assertEquals("long", PollQueue.next(polls, alice, "short", Set.of(), 1000, poll -> true).definition().id());
        assertNull(PollQueue.next(polls, alice, "long", Set.of(), 2000, poll -> true));
    }

    @Test
    void stoppedOrIneligibleQuestionIsSkippedWithoutBlockingTheQueue() {
        var polls = List.of(snapshot("restricted", "expert", 5000), snapshot("next", "all", 5000));
        assertEquals("next", PollQueue.next(polls, alice, "stopped", Set.of(), 0,
                poll -> poll.tier().equals("all")).definition().id());
        assertEquals("next", PollQueue.next(polls, alice, "restricted", Set.of(), 0,
                poll -> poll.tier().equals("all")).definition().id());
        assertNull(PollQueue.next(polls, alice, null, Set.of("next"), 0, poll -> poll.tier().equals("all")));
    }
}
