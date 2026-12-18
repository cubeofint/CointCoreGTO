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
record StructureLibrary(long revision, Map<String,List<StructureForm>> history, Set<String> stock,
                        Map<String,List<StructureVersion>> versions) {
    static final StructureLibrary EMPTY = new StructureLibrary(0, Map.of(), Set.of(), Map.of());
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    static final int MAX_BYTES = 16*1024*1024, MAX_PACKET = 900*1024;
    private static final int MAX_FILE = 64*1024*1024;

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
        // The pre-journal layout has just revision/history/stock. Do not rewrite it at startup.
        var archive = new TreeMap<String,List<StructureVersion>>();
        if (versions!=null) {
            if (versions.size()>31) throw new IllegalArgumentException("Повреждён журнал схем.");
            for (var entry:versions.entrySet()) {
                var id=entry.getKey();
                var list=List.copyOf(entry.getValue());
                if (list.isEmpty() || list.size()>StructureVersion.LIMIT ||
                        list.stream().anyMatch(v->v.revision()>revision || v.form()!=null && !v.form().id().equals(id)))
                    throw new IllegalArgumentException("Повреждён журнал схемы "+id);
                archive.put(id,list);
            }
        }
        versions=Collections.unmodifiableMap(archive);
    }

    // Login and routine sync must never include audit data or disabled custom designs.
    StructureLibrary forPlayers() { return new StructureLibrary(revision,history,stock,Map.of()); }

    List<StructureVersion> timeline(String id) {
        var saved=versions.get(id);
        if (saved!=null && Objects.equals(saved.get(0).form(),active(id))) return saved;
        // Original history is most recent first and has no timestamps or operator names.
        var entries=new ArrayList<StructureVersion>();
        if (active(id)==null) entries.add(StructureVersion.original(null));
        for (var previous:history.getOrDefault(id,List.of())) entries.add(StructureVersion.original(previous));
        if (active(id)!=null) entries.add(StructureVersion.original(null));
        if (saved!=null) entries.addAll(saved);
        return List.copyOf(entries.subList(0,Math.min(entries.size(),StructureVersion.LIMIT)));
    }

    StructureVersion version(String id,int index,long expected) {
        checkRevision(expected);
        var list=timeline(id);
        if (index<0 || index>=list.size()) throw new IllegalArgumentException("Версия не найдена.");
        return list.get(index);
    }

    void checkRevision(long expected) {
        if (expected!=revision)
            throw new IllegalArgumentException("Схемы изменились. Открой библиотеку заново.");
    }

    StructureForm active(String id) {
        var list=history.get(id);
        return list==null || stock.contains(id) ? null : list.get(0);
    }

    StructureLibrary change(long expected, String id, StructureForm form) {
        return change(expected,id,form,"",form==null ? "Сброс" : "Редактор");
    }

    StructureLibrary change(long expected, String id, StructureForm form, String author, String operation) {
        checkRevision(expected);
        if (form!=null && !id.equals(form.id())) throw new IllegalArgumentException("Контроллеры не совпадают.");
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
        long next=Math.addExact(revision,1);
        var archive=new TreeMap<>(versions);
        var rows=new ArrayList<>(timeline(id));
        rows.add(0,new StructureVersion(next,System.currentTimeMillis(),author,operation,form));
        archive.put(id,List.copyOf(rows.subList(0,Math.min(rows.size(),StructureVersion.LIMIT))));
        return new StructureLibrary(next,copy,defaults,archive);
    }

    static StructureLibrary read(Path file) throws IOException {
        if (Files.notExists(file)) return EMPTY;
        if (Files.size(file)>MAX_FILE) throw new IOException("Structure file too large");
        try (var reader=Files.newBufferedReader(file)) {
            return Objects.requireNonNull(JSON.fromJson(reader,StructureLibrary.class));
        }
    }

    void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        var temp=Files.createTempFile(file.getParent(),"forms-", ".tmp");
        try {
            try (var writer=Files.newBufferedWriter(temp)) { JSON.toJson(this,writer); }
            if (Files.size(temp)>MAX_FILE) throw new IllegalArgumentException("Журнал схем превышает 64 МБ. Изменения не сохранены.");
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
