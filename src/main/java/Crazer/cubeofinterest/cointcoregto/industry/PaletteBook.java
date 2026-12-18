package Crazer.cubeofinterest.cointcoregto.industry;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** First ID is preferred. Keep older choices local to their exact machine and symbol. */
record PaletteBook(long revision, Map<String, Map<Character, List<String>>> machines) {
    static final PaletteBook EMPTY = new PaletteBook(0, Map.of());
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    static final int MAX_ROWS = 26, ID_LENGTH = 160, MAX_TEXT = 800_000;
    private static final int HISTORY = 64;

    PaletteBook {
        if (revision < 0 || machines.size() > 32) throw new IllegalArgumentException("Неверная версия палитры");
        var copy = new TreeMap<String,Map<Character,List<String>>>();
        machines.forEach((machine, entries) -> {
            if (machine.length() > 48 || !machine.matches("project_[a-z_]+") || entries.isEmpty() || entries.size() > MAX_ROWS)
                throw new IllegalArgumentException("Неизвестная схема");
            var rows = new TreeMap<Character,List<String>>();
            entries.forEach((code, ids) -> {
                if (code < 'A' || code > 'Z' || ids.isEmpty() || ids.size() > HISTORY ||
                        ids.size() != new HashSet<>(ids).size() ||
                        ids.stream().anyMatch(id -> id.length() > ID_LENGTH || !ID.matcher(id).matches()))
                    throw new IllegalArgumentException("Некорректный материал " + machine + "/" + code);
                rows.put(code, List.copyOf(ids));
            });
            copy.put(machine, java.util.Collections.unmodifiableMap(rows));
        });
        machines = java.util.Collections.unmodifiableMap(copy);
    }

    PaletteBook apply(long expected, String machine, Map<Character,String> defaults, Map<Character,String> draft) {
        if (revision != expected) throw new IllegalArgumentException("Схема уже обновлена другим оператором. Проверьте материалы.");
        if (defaults.isEmpty() || !defaults.keySet().equals(draft.keySet()))
            throw new IllegalArgumentException("Состав схемы изменился");
        var next = new LinkedHashMap<>(machines);
        var rows = new LinkedHashMap<>(next.getOrDefault(machine, Map.of()));
        for (var entry : draft.entrySet()) {
            var code = entry.getKey();
            var id = entry.getValue();
            var previous = rows.getOrDefault(code, List.of());
            if (id.equals(previous.isEmpty() ? defaults.get(code) : previous.get(0))) continue;
            var ids = new ArrayList<>(previous);
            ids.remove(id);
            ids.remove(defaults.get(code)); // The stock candidate is always supplied by the code.
            ids.add(0, id);
            if (ids.size() > HISTORY - (id.equals(defaults.get(code)) ? 0 : 1))
                throw new IllegalArgumentException("Заполнена история блока " + code + ". Выберите прежний материал.");
            rows.put(code, ids);
        }
        if (rows.isEmpty() || rows.equals(machines.get(machine))) return this;
        next.put(machine, rows);
        return new PaletteBook(Math.addExact(revision, 1), next);
    }

    String encode() {
        var text = JSON.toJson(this);
        if (text.length() > MAX_TEXT) throw new IllegalArgumentException("Файл палитры слишком большой");
        return text;
    }

    static PaletteBook decode(String text) {
        if (text.length() > MAX_TEXT) throw new IllegalArgumentException("Файл палитры слишком большой");
        var book = JSON.fromJson(text, PaletteBook.class);
        if (book == null || book.machines == null) throw new IllegalArgumentException("Пустой файл палитры");
        return book;
    }

    static PaletteBook read(Path path) throws IOException {
        if (Files.notExists(path)) return EMPTY;
        if (Files.size(path) > MAX_TEXT) throw new IOException("Palette too large");
        return decode(Files.readString(path));
    }

    void write(Path path) throws IOException {
        String contents = encode();
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "palette-", ".tmp");
        try {
            Files.writeString(temp, contents);
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
