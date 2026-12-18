package Crazer.cubeofinterest.cointcoregto.industry;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** A reset of a built-in machine returns its primary construction pattern to stock.
 * Prior designs remain recognition-only so existing controllers survive a restart. */
record StructureLibrary(long revision, Map<String,List<StructureForm>> history, Set<String> stock) {
    static final StructureLibrary EMPTY = new StructureLibrary(0, Map.of(), Set.of());
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    static final int MAX_BYTES = 16*1024*1024, MAX_PACKET = 900*1024;

    StructureLibrary {
        if (revision < 0 || history.size()>31 || !history.keySet().containsAll(stock))
            throw new IllegalArgumentException("Некорректная библиотека форм.");
        var copy = new TreeMap<String,List<StructureForm>>();
        history.forEach((id,forms) -> {
            if (forms.isEmpty() || forms.size()>12 || forms.stream().anyMatch(f->!f.id().equals(id)))
                throw new IllegalArgumentException("У одной машины может быть до 12 сохранённых форм.");
            copy.put(id,List.copyOf(forms));
        });
        history=Collections.unmodifiableMap(copy);
        stock=Set.copyOf(stock);
    }

    StructureForm active(String id) {
        var list=history.get(id);
        return list==null || stock.contains(id) ? null : list.get(0);
    }

    StructureLibrary change(long expected, String id, StructureForm form) {
        if (expected!=revision)
            throw new IllegalArgumentException("Другой оператор уже изменил схемы. Повтори выделение.");
        if (Objects.equals(form,active(id))) return this;
        var copy = new TreeMap<>(history);
        var defaults = new TreeSet<>(stock);
        if (form==null) {
            if (id.startsWith("project_custom_")) copy.remove(id);
            else defaults.add(id);
        } else {
            var list=new ArrayList<>(copy.getOrDefault(id,List.of()));
            list.removeIf(previous -> Arrays.deepEquals(previous.aisles(),form.aisles()) && previous.blocks().equals(form.blocks()));
            list.add(0,form);
            copy.put(id,list);
            defaults.remove(id);
        }
        return new StructureLibrary(Math.addExact(revision,1),copy,defaults);
    }

    static StructureLibrary read(Path file) throws IOException {
        if (Files.notExists(file)) return EMPTY;
        if (Files.size(file)>MAX_BYTES) throw new IOException("Structure file too large");
        return Objects.requireNonNull(JSON.fromJson(Files.readString(file),StructureLibrary.class));
    }

    void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        var temp=Files.createTempFile(file.getParent(),"forms-", ".tmp");
        try {
            Files.writeString(temp,JSON.toJson(this));
            try {
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    static byte[] encode(Object data) {
        var text=JSON.toJson(data).getBytes(StandardCharsets.UTF_8);
        var bytes=new ByteArrayOutputStream();
        try (var gzip=new GZIPOutputStream(bytes)) { gzip.write(text); }
        catch (IOException bad) { throw new UncheckedIOException(bad); }
        if (text.length>MAX_BYTES || bytes.size()>MAX_PACKET)
            throw new IllegalArgumentException("Слишком большой объём схем. Изменения не сохранены.");
        return bytes.toByteArray();
    }

    static <T> T decode(byte[] payload, Class<T> type) {
        try (var gzip=new GZIPInputStream(new ByteArrayInputStream(payload))) {
            var decoded=gzip.readNBytes(MAX_BYTES+1);
            if (decoded.length>MAX_BYTES) throw new IllegalArgumentException("Превышен размер библиотеки");
            return Objects.requireNonNull(JSON.fromJson(new String(decoded,StandardCharsets.UTF_8), type));
        } catch (IOException bad) { throw new UncheckedIOException(bad); }
    }
}
