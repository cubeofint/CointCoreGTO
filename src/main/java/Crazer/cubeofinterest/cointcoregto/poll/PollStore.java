package Crazer.cubeofinterest.cointcoregto.poll;

import java.util.Set;
import java.util.UUID;

interface PollStore {
    enum Start { STARTED, ALREADY_OPEN, ID_USED }

    record Poll(PollDefinition definition, String tier, long timeLeftMillis) {}
    record Snapshot(Poll poll, Set<UUID> voted) {}
    record Results(Poll poll, long[] counts) {}

    Start start(PollDefinition definition, String tier, long durationMillis) throws Exception;
    boolean stop() throws Exception;
    Snapshot snapshot(Set<UUID> online) throws Exception;
    boolean vote(String id, UUID player, int choice) throws Exception;
    Results results(String id) throws Exception;
}
