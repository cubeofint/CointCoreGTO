package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Manual and cluster requests announce immediately and share the next tick's warning key. */
final class RestartWarnings {
    private final Set<Integer> sent = ConcurrentHashMap.newKeySet();

    void clear() {
        sent.clear();
    }

    boolean due(int seconds, int countdown, List<? extends Integer> minutes, boolean initial) {
        if (seconds <= 0) return false;
        if (seconds <= countdown) return sent.add(-seconds);
        for (Integer minute : minutes) {
            if (minute == null || minute <= 0) continue;
            int threshold = minute * 60;
            // Still issue a minute warning if the server missed up to two seconds.
            if (seconds <= threshold && seconds > threshold - 3) return sent.add(threshold);
        }
        return initial;
    }
}
