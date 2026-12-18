package Crazer.cubeofinterest.cointcoregto;

import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/** GTO 0.5.6 reuses the saved parts list by machine name even when its pattern changes. */
final class OdysseyPreviewCache {
    private OdysseyPreviewCache() {}

    static void refresh(Path game) {
        var directory = game.resolve("gtocore/cache/multiblock");
        for (String name : List.of("project_press", "project_compactor", "project_zenith")) {
            var file = directory.resolve(name);
            try {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 65536) continue;
                // The binary item stream stores the namespace and path as separate UTF strings.
                String ids = Files.readString(file, StandardCharsets.ISO_8859_1);
                if (!ids.contains("cointcoregto") || !ids.contains(name) || ids.contains("odyssey_casing")) continue;
                long version = System.currentTimeMillis();
                Files.move(file, directory.resolve(name + ".pre-odyssey-" + version));
                var parts = directory.resolve(name + "_parts");
                if (Files.isRegularFile(parts, LinkOption.NOFOLLOW_LINKS)) {
                    Files.move(parts, directory.resolve(name + "_parts.pre-odyssey-" + version));
                }
            } catch (IOException ex) {
                LogManager.getLogger("CointCoreGTO:EMI").warn("Cannot refresh GTO preview for {}", name, ex);
            }
        }
    }
}
