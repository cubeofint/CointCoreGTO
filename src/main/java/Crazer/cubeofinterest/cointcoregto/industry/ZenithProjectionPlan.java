package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/** An immutable selection of positions and a client-side snapshot of the requested stage. */
final class ZenithProjectionPlan {
    enum State { UNKNOWN, CORRECT, MISSING, WRONG }
    record Cell(BlockPos pos, char code, int corner, int layer) {
        boolean core() { return Character.isDigit(code); }
        boolean clearance() { return code == '#'; }
    }

    final List<Cell> cells;
    final BlockPos anchor;
    final int width, depth;
    final int minChunkX, minChunkZ, chunksX, chunksZ;
    final int materials;
    private final boolean base;
    // The base and drawn modules use floor slices. Stock modules advance their four towers independently.
    private final int[] starts;
    private final int[][] remaining;
    private int pinned;
    private final State[] states;
    private final int[] bottom = new int[4];
    private final int[] needed = new int[128];
    int correct, wrong, unknown;

    ZenithProjectionPlan(BlockPos controller, Direction front, int stage) {
        this(controller, front, stage, null);
    }

    ZenithProjectionPlan(BlockPos controller, Direction front, int stage, StructureForm design) {
        if (stage < 0 || stage > ZenithLayout.STAGES || front.getAxis().isVertical())
            throw new IllegalArgumentException("Invalid Zenith projection");
        base = stage == 0;
        width = design == null ? 2 * ZenithLayout.EDGE + 1 : design.width();
        depth = design == null ? 2 * ZenithLayout.EDGE + 1 : design.depth();
        anchor = design == null ? new BlockPos(ZenithLayout.EDGE, 0, depth - 1) : design.anchor();
        var right = front.getCounterClockWise();
        var first = controller.relative(right, -anchor.getX()).relative(front, -anchor.getZ()).below(anchor.getY());
        var last = first.relative(right, width - 1).relative(front, depth - 1);
        minChunkX = Math.min(first.getX(), last.getX()) >> 4;
        minChunkZ = Math.min(first.getZ(), last.getZ()) >> 4;
        chunksX = (Math.max(first.getX(), last.getX()) >> 4) - minChunkX + 1;
        chunksZ = (Math.max(first.getZ(), last.getZ()) >> 4) - minChunkZ + 1;
        var result = new ArrayList<Cell>();
        if (base || design != null) {
            var aisles = design == null ? StructureForms.baseAisles() : design.aisles();
            int height = aisles[0].length;
            starts = new int[height + 2];
            remaining = new int[height + 1][128];
            int count = 0;
            for (int y = 0; y < height; y++) {
                starts[y + 1] = result.size();
                for (int z = 0; z < depth; z++) {
                    var row = aisles[z][y];
                    for (int x = 0; x < row.length(); x++) {
                        char code = row.charAt(x);
                        if (code == ' ' || code == 'X') continue;
                        var pos = first.relative(right, x).relative(front, z).above(y);
                        result.add(new Cell(pos, code, 0, y + 1));
                        if (code != '#') count++;
                    }
                }
            }
            starts[height + 1] = result.size();
            materials = count;
        } else {
            starts = null;
            remaining = null;
            var origin = controller.relative(front, -ZenithLayout.EDGE);
            for (var part : ZenithLayout.MODULES) {
                if (part.stage() != stage) continue;
                var pos = origin.relative(right, part.x()).relative(front, part.z()).above(part.y());
                int corner = (part.x() > 0 ? 1 : 0) + (part.z() < 0 ? 2 : 0);
                result.add(new Cell(pos, part.code(), corner, part.y() - (stage - 1) * ZenithLayout.STAGE_HEIGHT));
            }
            materials = result.size();
        }
        cells = List.copyOf(result);
        states = new State[cells.size()];
        Arrays.fill(states, State.UNKNOWN);
        unknown = cells.size();
    }

    void scan(Function<Cell, State> sample) {
        correct = wrong = unknown = 0;
        Arrays.fill(bottom, Integer.MAX_VALUE);
        Arrays.fill(needed, 0);
        if (remaining != null) for (int[] row : remaining) Arrays.fill(row, 0);
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            State state = states[i] = sample.apply(cell);
            if (state == State.CORRECT) {
                if (!cell.clearance()) correct++;
                continue;
            }
            if (state == State.UNKNOWN) {
                unknown++;
                // A section can straddle two chunks. Do not advance it past a hidden layer.
                bottom[cell.corner()] = starts != null ? Math.min(bottom[0], cell.layer()) : 0;
                continue;
            }
            if (state == State.WRONG) wrong++;
            if (!cell.clearance()) {
                needed[cell.code()]++;
                if (remaining != null) remaining[cell.layer()][cell.code()]++;
            }
            bottom[cell.corner()] = Math.min(bottom[cell.corner()], cell.layer());
        }
    }

    boolean complete() { return correct == materials && wrong == 0 && unknown == 0; }
    boolean base() { return base; }
    int height() { return starts != null ? starts.length - 2 : ZenithLayout.STAGE_HEIGHT; }
    int automaticLayer() { return Math.max(1, Math.min(bottom[0], height())); }
    int pinned() { return pinned; }
    void pin(int layer) {
        if (!base() || layer < 0 || layer > height()) throw new IllegalArgumentException("Invalid Zenith floor");
        pinned = layer;
    }
    int layer() { return pinned == 0 ? automaticLayer() : pinned; }
    int start(int layer) { return starts[layer]; }
    int from() { return starts == null ? 0 : starts[layer()]; }
    int to() { return starts == null ? cells.size() : starts[layer() + 1]; }
    int from(boolean layered) { return base || layered ? from() : 0; }
    int to(boolean layered) { return base || layered ? to() : cells.size(); }
    int needed(int layer, char code) { return remaining[layer][code]; }
    int nextError(int after) {
        if (wrong == 0) return -1;
        for (int step = 1; step <= cells.size(); step++) {
            int i = (after + step) % cells.size();
            if (states[i] == State.WRONG) return i;
        }
        return -1;
    }
    int needed(char code) { return needed[code]; }
    State state(int index) { return states[index]; }

    boolean visible(int index, boolean layered) {
        var cell = cells.get(index);
        return (states[index] == State.MISSING || states[index] == State.WRONG)
                && (!layered || cell.layer() == (starts != null ? layer() : bottom[cell.corner()]));
    }
}
