package Crazer.cubeofinterest.cointcoregto.poll;

import java.util.List;
import java.util.Set;
import java.util.UUID;

interface PollStore {
    int MAX_ACTIVE = 16;
    enum Start { STARTED, ACTIVE_LIMIT, ID_USED }

    record Poll(PollDefinition definition, String tier, long timeLeftMillis) {}
    record Snapshot(Poll poll, Set<UUID> voted) {}
    record Results(Poll poll, long[] counts) {}

    Start start(PollDefinition definition, String tier, long durationMillis) throws Exception;
    boolean stop(String id) throws Exception;
    default boolean stop() throws Exception { return stop(null); }
    List<Snapshot> snapshot(Set<UUID> online) throws Exception;
    boolean vote(String id, UUID player, int choice) throws Exception;
    Results results(String id) throws Exception;
}
