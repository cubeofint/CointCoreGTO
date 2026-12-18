package Crazer.cubeofinterest.cointcoregto.industry;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.core.Direction;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One portable layout. No operator data, world coordinates, recipes or NBT. */
record StructureBlueprint(String format,int version,String machine,String kind,StructureForm form) {
    private static final String FORMAT="cointcoregto:multiblock";
    static final int MAX_BYTES=1024*1024;
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    StructureBlueprint {
        if (!FORMAT.equals(format) || version!=1)
            throw new IllegalArgumentException("Нужна схема COINT в формате JSON версии 1.");
        if (machine==null || !machine.matches("project_[a-z0-9_]{1,39}"))
            throw new IllegalArgumentException("Отсутствует ID машины.");
        if (form==null ? !"stock".equals(kind) || machine.startsWith("project_custom_")
                : !"shape".equals(kind) || !machine.equals(form.id()))
            throw new IllegalArgumentException("Схема не соответствует контроллеру.");
    }

    static StructureBlueprint of(String id,StructureForm form) {
        return new StructureBlueprint(FORMAT,1,id,form==null ? "stock" : "shape",form);
    }

    byte[] bytes() {
        var data=(JSON.toJson(this)+"\n").getBytes(StandardCharsets.UTF_8);
        checkSize(data.length);
        return data;
    }

    private static void checkSize(int size) {
        if (size<1 || size>MAX_BYTES) throw new IllegalArgumentException("Нужен непустой JSON до 1 МБ.");
    }

    // Only the custom slots are interchangeable. The machine registry is checked separately on both ends.
    StructureForm forMachine(String id) {
        if (machine.equals(id)) return form;
        if (form!=null && machine.startsWith("project_custom_") && id.startsWith("project_custom_"))
            return new StructureForm(id,form.name(),form.width(),form.height(),form.depth(),
                    form.aisles(),form.blocks(),form.facing(),form.cabin());
        throw new IllegalArgumentException("В файле "+machine+". Выбери этот контроллер в библиотеке.");
    }

    static StructureBlueprint parse(byte[] data) {
        checkSize(data.length);
        try {
            var text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data));
            try (var in=new JsonReader(new StringReader(text.toString()))) {
                // Check the fixed schema with a bounded reader before Gson allocates any typed arrays.
                check(in,"root");
                if (in.peek()!=JsonToken.END_DOCUMENT) throw invalid();
            }
            return JSON.fromJson(text.toString(),StructureBlueprint.class);
        } catch (IOException | RuntimeException e) {
            for (Throwable cause=e;cause!=null;cause=cause.getCause())
                if (cause instanceof IllegalArgumentException bad && bad.getClass()==IllegalArgumentException.class)
                    throw bad;
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Повреждён JSON схемы. Проверь формат, поля и кодировку UTF-8.");
    }

    private static void check(JsonReader in,String object) throws IOException {
        var fields=switch (object) {
            case "root" -> Set.of("format","version","machine","kind","form");
            case "form" -> Set.of("id","name","width","height","depth","aisles","blocks","facing","cabin");
            case "cabin" -> Set.of("x","y","z");
            default -> throw invalid();
        };
        in.beginObject();
        var seen=new HashSet<String>();
        while (in.hasNext()) {
            String key=in.nextName();
            if (!fields.contains(key) || !seen.add(key)) throw invalid();
            switch (key) {
                case "version","width","height","depth","x","y","z" -> {
                    if (in.peek()!=JsonToken.NUMBER || !in.nextString().matches("[0-9]{1,3}")) throw invalid();
                }
                case "form","cabin" -> check(in,key);
                case "aisles" -> {
                    in.beginArray();
                    int depth=0;
                    while (in.hasNext()) {
                        if (++depth>StructureForm.MAX_EDGE) throw invalid();
                        in.beginArray();
                        int height=0;
                        while (in.hasNext()) {
                            if (++height>StructureForm.MAX_EDGE) throw invalid();
                            string(in,StructureForm.MAX_EDGE);
                        }
                        in.endArray();
                    }
                    in.endArray();
                }
                case "blocks","facing" -> {
                    in.beginObject();
                    var codes=new HashSet<String>();
                    while (in.hasNext()) {
                        String code=in.nextName();
                        if (code.length()!=1 || !codes.add(code) || codes.size()>96) throw invalid();
                        String value=string(in,PaletteBook.ID_LENGTH);
                        if (key.equals("facing")) {
                            if (!StructureForm.PORTS.contains(code)) throw invalid();
                            try { Direction.valueOf(value); }
                            catch (IllegalArgumentException ex) { throw invalid(); }
                        }
                    }
                    in.endObject();
                }
                default -> string(in,64);
            }
        }
        in.endObject();
        for (String key:fields)
            if (!seen.contains(key) && !key.equals("cabin") && !key.equals("form")) throw invalid();
    }

    private static String string(JsonReader in,int max) throws IOException {
        if (in.peek()!=JsonToken.STRING) throw invalid();
        String value=in.nextString();
        if (value.length()>max || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) throw invalid();
        return value;
    }
}
