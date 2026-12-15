package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public record ProjectItemDefinition(String id,String name,String description,Path texture) {
    public String path() { return "project/"+id; }

    static List<ProjectItemDefinition> read(Path folder) throws IOException {
        if (Files.notExists(folder)) return List.of();
        var result=new ArrayList<ProjectItemDefinition>();
        var ids=new HashSet<String>();
        try (var files=Files.list(folder)) {
            for (var file:files.filter(f->f.getFileName().toString().endsWith(".json")).sorted().toList()) {
                try {
                    if (Files.isSymbolicLink(file) || !Files.isRegularFile(file) || Files.size(file)>16384 || result.size()>=256)
                        throw new IllegalArgumentException("Expected up to 256 regular JSON files of at most 16 KiB");
                    var json=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                    String id=json.get("id").getAsString();
                    String title=json.get("name").getAsString().strip();
                    String info=json.has("description")?json.get("description").getAsString().strip():"";
                    if (!id.matches("[a-z0-9][a-z0-9_-]{0,62}") || !ids.add(id) ||
                            title.isEmpty() || title.length()>80 || info.length()>200 ||
                            (title+info).codePoints().anyMatch(Character::isISOControl))
                        throw new IllegalArgumentException("Invalid or duplicate ID, name or description");
                    result.add(new ProjectItemDefinition(id,title,info,folder.resolve(id+".png")));
                } catch (RuntimeException bad) {
                    throw new IOException("Invalid project item "+file,bad);
                }
            }
        }
        return List.copyOf(result);
    }
}
