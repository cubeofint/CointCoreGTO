package Crazer.cubeofinterest.cointcoregto.poll;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Used only on one server. State changes become visible only after a durable atomic replacement. */
final class LocalPollStore implements PollStore {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private final LongSupplier clock;
    private State state;

    private static final class State {
        int version;
        String latest;
        Map<String, Entry> polls;
    }

    private record Entry(PollDefinition definition, String tier, long endsAt, Map<UUID, Integer> votes) {}

    LocalPollStore(Path file) {
        this(file, System::currentTimeMillis);
    }

    LocalPollStore(Path file, LongSupplier clock) {
        this.file = file;
        this.clock = clock;
    }

    private State state() throws IOException {
        if (state != null) return state;
        try {
            State loaded = Files.notExists(file) ? empty() : JSON.fromJson(Files.readString(file), State.class);
            if (loaded == null || (loaded.version != 1 && loaded.version != 2) || loaded.latest == null || loaded.polls == null
                    || !loaded.latest.isEmpty() && !loaded.polls.containsKey(loaded.latest)) {
                throw new IllegalArgumentException("Invalid poll state");
            }
            for (var row : loaded.polls.entrySet()) {
                Entry entry = row.getValue();
                if (entry == null || entry.definition == null || !row.getKey().equals(entry.definition.id())
                        || entry.tier == null || entry.endsAt < 0 || entry.votes == null) {
                    throw new IllegalArgumentException("Invalid poll entry");
                }
                for (var vote : entry.votes.entrySet()) {
                    if (vote.getKey() == null || vote.getValue() == null
                            || vote.getValue() < 0 || vote.getValue() >= entry.definition.answers().size()) {
                        throw new IllegalArgumentException("Invalid recorded poll vote");
                    }
                }
            }
            state = loaded;
            return state;
        } catch (RuntimeException error) {
            throw new IOException("Cannot read polls; refusing to reset saved votes: " + file, error);
        }
    }

    @Override
    public Start start(PollDefinition definition, String tier, long durationMillis) throws IOException {
        if (durationMillis <= 0) throw new IllegalArgumentException("Invalid poll duration");
        State old = state();
        long now = clock.getAsLong();
        if (old.polls.containsKey(definition.id())) return Start.ID_USED;
        if (old.polls.values().stream().filter(entry -> entry.endsAt > now).count() >= MAX_ACTIVE) return Start.ACTIVE_LIMIT;
        State next = copy(old);
        next.polls.put(definition.id(), new Entry(definition, tier, Math.addExact(now, durationMillis), Map.of()));
        next.latest = definition.id();
        save(next);
        return Start.STARTED;
    }

    @Override
    public boolean stop(String id) throws IOException {
        State old = state();
        long now = clock.getAsLong();
        Entry entry = id == null ? old.polls.values().stream().filter(row -> row.endsAt > now)
                .reduce((first, last) -> last).orElse(null) : old.polls.get(id);
        if (entry == null || entry.endsAt <= now) return false;
        State next = copy(old);
        next.polls.put(entry.definition.id(), new Entry(entry.definition, entry.tier, now, entry.votes));
        save(next);
        return true;
    }

    @Override
    public List<Snapshot> snapshot(Set<UUID> online) throws IOException {
        State current = state();
        long now = clock.getAsLong();
        List<Snapshot> result = new ArrayList<>();
        for (Entry entry : current.polls.values()) {
            if (entry.endsAt <= now) continue;
            Set<UUID> voted = new HashSet<>(entry.votes.keySet());
            voted.retainAll(online);
            result.add(new Snapshot(poll(entry, now), Set.copyOf(voted)));
        }
        return List.copyOf(result);
    }

    @Override
    public boolean vote(String id, UUID player, int choice) throws IOException {
        State old = state();
        Entry entry = old.polls.get(id);
        if (entry == null || choice < 0 || choice >= entry.definition.answers().size()) return false;
        // A lost acknowledgement may retry after expiry or with another choice: keep the first vote.
        if (entry.votes.containsKey(player)) return true;
        if (entry.endsAt <= clock.getAsLong()) return false;
        Map<UUID, Integer> votes = new LinkedHashMap<>(entry.votes);
        votes.put(player, choice);
        State next = copy(old);
        next.polls.put(id, new Entry(entry.definition, entry.tier, entry.endsAt, votes));
        save(next);
        return true;
    }

    @Override
    public Results results(String id) throws IOException {
        State current = state();
        Entry entry = current.polls.get(id == null ? current.latest : id);
        if (entry == null) return null;
        long[] counts = new long[entry.definition.answers().size()];
        for (int choice : entry.votes.values()) counts[choice]++;
        return new Results(poll(entry, clock.getAsLong()), counts);
    }

    private static Poll poll(Entry entry, long now) {
        return new Poll(entry.definition, entry.tier, Math.max(0, entry.endsAt - now));
    }

    private static State copy(State old) {
        State result = empty();
        result.latest = old.latest;
        result.polls.putAll(old.polls);
        return result;
    }

    private static State empty() {
        State result = new State();
        result.version = 2;
        result.latest = "";
        result.polls = new LinkedHashMap<>();
        return result;
    }

    private void save(State updated) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp.toFile())) {
            out.write(JSON.toJson(updated).getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        state = updated;
    }
}
