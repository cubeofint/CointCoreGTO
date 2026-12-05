package Crazer.cubeofinterest.cointcoregto.cosmetic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class CosmeticStore {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private volatile Map<UUID, CosmeticSelection> selections;

    public CosmeticStore(Path file) {
        this.file = file;
    }

    public synchronized void load() throws IOException {
        if (selections != null) return;
        try {
            Map<UUID, CosmeticSelection> loaded = Files.notExists(file) ? Map.of()
                    : JSON.fromJson(Files.readString(file), new TypeToken<LinkedHashMap<UUID, CosmeticSelection>>() {}.getType());
            if (loaded == null || loaded.size() > 10_000) throw new IllegalArgumentException("Invalid cosmetic data");
            selections = Map.copyOf(loaded); // Rejects null UUIDs/selections. Records validate values on decode.
        } catch (RuntimeException error) {
            throw new IOException("Cannot read cosmetic preferences; refusing to overwrite " + file, error);
        }
    }

    public CosmeticSelection selection(UUID player) {
        Map<UUID, CosmeticSelection> values = selections;
        return values == null ? CosmeticSelection.EMPTY : values.getOrDefault(player, CosmeticSelection.EMPTY);
    }

    public synchronized void set(UUID player, String field, String value) throws IOException {
        load();
        Map<UUID, CosmeticSelection> next = new LinkedHashMap<>(selections);
        CosmeticSelection selected = next.getOrDefault(player, CosmeticSelection.EMPTY).with(field, value);
        if (selected.equals(CosmeticSelection.EMPTY)) next.remove(player);
        else next.put(player, selected);
        if (next.size() > 10_000) throw new IllegalArgumentException("Слишком много сохранённых настроек оформления.");
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "cosmetics-", ".tmp");
        try {
            try (FileOutputStream output = new FileOutputStream(temp.toFile())) {
                output.write(JSON.toJson(next).getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            selections = Map.copyOf(next);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
