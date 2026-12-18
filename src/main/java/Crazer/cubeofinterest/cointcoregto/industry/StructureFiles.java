package Crazer.cubeofinterest.cointcoregto.industry;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Local files only. Server packets never specify a path or initiate a file write. */
final class StructureFiles {
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss",Locale.ROOT);

    static Path folder(Path game) throws IOException {
        var root=game.resolve("cointcoregto").resolve("multiblocks");
        if (Files.isSymbolicLink(root.getParent())) throw new IOException("Invalid export parent");
        Files.createDirectories(root);
        if (!Files.isDirectory(root,NOFOLLOW_LINKS) || Files.isSymbolicLink(root.getParent()))
            throw new IOException("Invalid export folder");
        return root;
    }

    static Path export(Path game,StructureBlueprint schema) throws IOException {
        var folder=folder(game);
        String base=STAMP.format(LocalDateTime.now())+"-"+schema.machine();
        var data=schema.bytes();
        for (int i=0;i<100;i++) {
            var path=folder.resolve(base+(i==0?"":"-"+i)+".json");
            try { return Files.write(path,data,StandardOpenOption.CREATE_NEW); }
            catch (FileAlreadyExistsException ignored) {}
        }
        throw new IOException("Could not allocate a new file");
    }

    private static boolean json(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json") &&
                Files.isRegularFile(file,NOFOLLOW_LINKS);
    }

    static List<Path> list(Path game) throws IOException {
        try (var files=Files.list(folder(game))) {
            return files.filter(StructureFiles::json).sorted(Comparator.reverseOrder()).toList();
        }
    }

    static StructureBlueprint read(Path path) throws IOException {
        if (!json(path)) throw new IllegalArgumentException("Выбери обычный файл .json");
        try (var in=Files.newInputStream(path,StandardOpenOption.READ,NOFOLLOW_LINKS)) {
            return StructureBlueprint.parse(in.readNBytes(StructureBlueprint.MAX_BYTES+1));
        }
    }
}
