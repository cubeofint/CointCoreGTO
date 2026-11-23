package Crazer.cubeofinterest.cointcoregto.kit;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Receipt and balance are replaced together. A failed write never changes the in-memory state. */
public final class KitPurchaseLedger {
    private static final Gson JSON = new Gson();
    private final Path file;
    private State state;
    private static final class State {
        Map<String, Integer> balances = new TreeMap<>();
        Map<String, String> receipts = new TreeMap<>();
    }

    public KitPurchaseLedger(Path file) { this.file = file; }

    private State state() {
        if (state != null) return state;
        try {
            State loaded = Files.exists(file) ? JSON.fromJson(Files.readString(file), State.class) : new State();
            if (loaded == null || loaded.balances == null || loaded.receipts == null)
                throw new IOException("Invalid kit purchase ledger");
            for (Map.Entry<String, Integer> row : loaded.balances.entrySet()) {
                String[] key = row.getKey().split("/", -1);
                if (key.length != 2 || !key[1].matches("[a-z0-9][a-z0-9._-]{0,63}") || row.getValue() == null || row.getValue() < 0)
                    throw new IOException("Invalid purchased kit balance");
                UUID.fromString(key[0]);
            }
            state = loaded;
            return state;
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot read purchased kits; refusing to reset balances", error);
        }
    }

    public synchronized int balance(UUID player, String kit) { return state().balances.getOrDefault(key(player, kit), 0); }

    public synchronized Map<String, Integer> balances(UUID player) {
        Map<String, Integer> result = new TreeMap<>();
        String prefix = player + "/";
        state().balances.forEach((key, value) -> { if (key.startsWith(prefix) && value > 0) result.put(key.substring(prefix.length()), value); });
        return result;
    }

    public synchronized int credit(UUID player, String kit, int quantity, String receipt) {
        String key = key(player, kit);
        UUID.fromString(receipt);
        if (quantity < 1 || quantity > 1000) throw new IllegalArgumentException("Kit quantity must be 1..1000");
        State old = state();
        String contents = key + "/" + quantity;
        if (old.receipts.containsKey(receipt)) {
            if (!contents.equals(old.receipts.get(receipt))) throw new IllegalArgumentException("Kit receipt reused with different contents");
            return old.balances.getOrDefault(key, 0);
        }
        State updated = copy(old);
        int total = Math.addExact(old.balances.getOrDefault(key, 0), quantity);
        updated.balances.put(key, total);
        updated.receipts.put(receipt, contents);
        save(updated);
        return total;
    }

    public synchronized boolean consume(UUID player, String kit) {
        String key = key(player, kit);
        int current = state().balances.getOrDefault(key, 0);
        if (current < 1) return false;
        State updated = copy(state());
        updated.balances.put(key, current - 1);
        save(updated);
        return true;
    }

    private static String key(UUID player, String kit) {
        Objects.requireNonNull(player, "player");
        if (kit == null || !kit.matches("[a-z0-9][a-z0-9._-]{0,63}")) throw new IllegalArgumentException("Invalid kit key");
        return player + "/" + kit;
    }
    private static State copy(State old) {
        State result = new State(); result.balances.putAll(old.balances); result.receipts.putAll(old.receipts); return result;
    }
    private void save(State updated) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(temp.toFile())) {
                out.write(JSON.toJson(updated).getBytes(StandardCharsets.UTF_8)); out.getFD().sync();
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            state = updated;
        } catch (IOException error) { throw new IllegalStateException("Cannot save purchased kit balance", error); }
    }
}
