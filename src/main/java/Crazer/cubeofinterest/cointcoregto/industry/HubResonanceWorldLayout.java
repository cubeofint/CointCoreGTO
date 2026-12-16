package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.ArrayList;
import java.util.List;

/** Share the original gate's geometry without bootstrapping GT or resolving its palette in the lobby. */
public final class HubResonanceWorldLayout {
    private HubResonanceWorldLayout() {}

    public record Cell(int right, int up, int front, char material) {}
    private static final ProjectWorksLayout LAYOUT = ParallaxLayout.build();
    public static final int SIDE = LAYOUT.width() / 2;
    public static final int TOP = LAYOUT.height() - 1;
    public static final int FRONT = ParallaxLayout.FRONT + 1;
    public static final int BACK = LAYOUT.depth() - 1 - FRONT;
    public static final List<Cell> BLOCKS = blocks();

    private static List<Cell> blocks() {
        var result = new ArrayList<Cell>();
        for (int y = 0; y <= TOP; y++) for (int z = -BACK; z <= FRONT; z++) {
            var line = LAYOUT.aisles()[z + BACK][y];
            for (int x = -SIDE; x <= SIDE; x++) {
                char material = line.charAt(x + SIDE);
                if (material != '#' && material != ' ') result.add(new Cell(x, y, z, material));
            }
        }
        return List.copyOf(result);
    }
}
