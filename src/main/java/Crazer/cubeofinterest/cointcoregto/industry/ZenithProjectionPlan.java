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
    }

    final List<Cell> cells;
    private final State[] states;
    private final int[] bottom = new int[4];
    private final int[] needed = new int[128];
    int correct, wrong, unknown;

    ZenithProjectionPlan(BlockPos controller, Direction front, int stage) {
        if (stage < 1 || stage > ZenithLayout.STAGES || front.getAxis().isVertical())
            throw new IllegalArgumentException("Invalid Zenith projection");
        var origin = controller.relative(front, -ZenithLayout.EDGE);
        var right = front.getCounterClockWise();
        var result = new ArrayList<Cell>();
        for (var part : ZenithLayout.MODULES) {
            if (part.stage() != stage) continue;
            var pos = origin.relative(right, part.x()).relative(front, part.z()).above(part.y());
            int corner = (part.x() > 0 ? 1 : 0) + (part.z() < 0 ? 2 : 0);
            result.add(new Cell(pos, part.code(), corner, part.y() - (stage - 1) * ZenithLayout.STAGE_HEIGHT));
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
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            State state = states[i] = sample.apply(cell);
            if (state == State.CORRECT) {
                correct++;
                continue;
            }
            if (state == State.UNKNOWN) {
                unknown++;
                // A section can straddle two chunks. Do not advance it past a hidden layer.
                bottom[cell.corner()] = 0;
                continue;
            }
            if (state == State.WRONG) wrong++;
            needed[cell.code()]++;
            bottom[cell.corner()] = Math.min(bottom[cell.corner()], cell.layer());
        }
    }

    boolean complete() { return correct == cells.size(); }
    int needed(char code) { return needed[code]; }
    State state(int index) { return states[index]; }

    boolean visible(int index, boolean layered) {
        var cell = cells.get(index);
        return (states[index] == State.MISSING || states[index] == State.WRONG)
                && (!layered || cell.layer() == bottom[cell.corner()]);
    }
}
