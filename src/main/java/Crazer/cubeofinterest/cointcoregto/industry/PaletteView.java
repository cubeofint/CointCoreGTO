package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.List;

/** A read-only view of the authoritative recipes for construction, in tier order. */
public record PaletteView(long revision, String machine, String message, List<Machine> machines) {
    public record Machine(String id, String title, String tier, int width, int height, int depth, List<Row> rows) {}
    public record Row(char code, int count, String original, String odyssey, String active) {}
}
