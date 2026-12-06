package Crazer.cubeofinterest.cointcoregto.poll;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Player-specific selection; a newly eligible earlier poll does not interrupt the current screen. */
final class PollQueue {
    private PollQueue() {}

    static PollStore.Poll next(List<PollStore.Snapshot> snapshots, UUID player, String visible,
                               Set<String> acknowledged, long elapsedMillis, Predicate<PollStore.Poll> eligible) {
        if (visible != null) {
            for (PollStore.Snapshot snapshot : snapshots)
                if (visible.equals(snapshot.poll().definition().id()) && available(snapshot, player, acknowledged, elapsedMillis, eligible))
                    return snapshot.poll();
        }
        for (PollStore.Snapshot snapshot : snapshots)
            if (available(snapshot, player, acknowledged, elapsedMillis, eligible)) return snapshot.poll();
        return null;
    }

    private static boolean available(PollStore.Snapshot snapshot, UUID player, Set<String> acknowledged,
                                     long elapsedMillis, Predicate<PollStore.Poll> eligible) {
        PollStore.Poll poll = snapshot.poll();
        return poll.timeLeftMillis() > Math.max(0, elapsedMillis)
                && !snapshot.voted().contains(player) && !acknowledged.contains(poll.definition().id()) && eligible.test(poll);
    }
}
