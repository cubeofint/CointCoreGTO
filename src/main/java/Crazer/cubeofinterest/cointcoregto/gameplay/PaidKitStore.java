package Crazer.cubeofinterest.cointcoregto.gameplay;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Name-based balances from paid_kits.js. UUID-based AzLink purchases have a separate ledger. */
final class PaidKitStore {
    private static final Gson JSON = new Gson();
    private final Path file;
    private record State(Map<String, Map<String, Integer>> balances, Set<String> kits) {}
    private State state;

    PaidKitStore(Path root, Collection<String> defaults) throws IOException {
        file = root.resolve("cointcore/paid-kits.json");
        boolean migrate = Files.notExists(file);
        JsonObject suggestions = migrate ? readLegacy(root, "paid_kits_known.json") : read(file);
        JsonObject source = migrate ? readLegacy(root, "paid_kits.json") : suggestions.getAsJsonObject("balances");
        if (source == null) throw new IOException("Missing kit balances");
        var balances = new TreeMap<String, Map<String, Integer>>();
        for (var entry : source.entrySet()) {
            String name = player(entry.getKey());
            var values = new TreeMap<String, Integer>();
            for (var value : entry.getValue().getAsJsonObject().entrySet()) {
                int count = value.getValue().getAsBigDecimal().intValueExact();
                if (count < 0 || values.put(kit(value.getKey()), count) != null)
                    throw new IllegalArgumentException("Invalid kit balance for " + name);
            }
            if (balances.put(name, values) != null) throw new IllegalArgumentException("Duplicate player " + name);
        }
        var known = new TreeSet<String>();
        if (!migrate && !suggestions.has("kits")) throw new IOException("Missing kit list");
        if (suggestions.has("kits")) {
            var kits = suggestions.get("kits");
            if (kits.isJsonArray()) kits.getAsJsonArray().forEach(k -> known.add(kit(k.getAsString())));
            else kits.getAsJsonObject().entrySet().forEach(e -> {
                if (e.getValue().getAsBoolean()) known.add(kit(e.getKey()));
            });
        }
        if (migrate) {
            defaults.forEach(name -> known.add(kit(name)));
            balances.values().forEach(row -> known.addAll(row.keySet()));
            save(new State(balances, known));
        } else state = new State(balances, known);
    }

    private static JsonObject readLegacy(Path root, String file) throws IOException {
        Path path = root.resolve("kubejs/data").resolve(file);
        return Files.notExists(path) ? new JsonObject() : read(path);
    }

    private static JsonObject read(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    static String kit(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (!key.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Недопустимое имя кита.");
        return key;
    }

    static String player(String name) {
        if (!name.matches("[a-zA-Z0-9_.-]{1,64}")) throw new IllegalArgumentException("Недопустимое имя игрока.");
        return name.toLowerCase(Locale.ROOT);
    }

    Set<String> players() { return Set.copyOf(state.balances.keySet()); }
    Set<String> kits() { return Set.copyOf(state.kits); }
    Map<String, Integer> balances(String name) { return Map.copyOf(state.balances.getOrDefault(player(name), Map.of())); }
    int balance(String name, String id) { return balances(name).getOrDefault(kit(id), 0); }

    void remember(String id, boolean add) throws IOException {
        var known = new TreeSet<>(state.kits);
        boolean changed = add ? known.add(kit(id)) : known.remove(kit(id));
        if (changed) save(new State(state.balances, known));
    }

    int update(String name, String id, int count, boolean add) throws IOException {
        if (count < 0 || (add && count == 0)) throw new IllegalArgumentException("Недопустимое количество.");
        String key = kit(id);
        var all = new TreeMap<>(state.balances);
        var row = new TreeMap<>(balances(name));
        int result = add ? Math.addExact(row.getOrDefault(key, 0), count) : count;
        row.put(key, result);
        all.put(player(name), row);
        var known = new TreeSet<>(state.kits);
        known.add(key);
        save(new State(all, known));
        return result;
    }

    boolean consume(String player, String id) throws IOException {
        int count = balance(player, id);
        if (count < 1) return false;
        update(player, id, count - 1, false);
        return true;
    }

    private void save(State next) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "paid-kits-", ".tmp");
        try {
            try (var stream = new FileOutputStream(temp.toFile())) {
                stream.write(JSON.toJson(next).getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            state = next;
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
