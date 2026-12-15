package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import static Crazer.cubeofinterest.cointcoregto.industry.ZenithProjectionPlan.State.*;
import static org.junit.jupiter.api.Assertions.*;

class ZenithProjectionBaseTest {
    private static final ProjectWorksLayout BASE = ZenithLayout.build();
    private static final BlockPos CONTROLLER = new BlockPos(-17, 71, 15);

    @Test void allFacingsMatchTheBasePatternIncludingReceiverAndReservedAir() {
        for (var front : Direction.Plane.HORIZONTAL) {
            var expected = new HashMap<BlockPos, Character>();
            for (int z = 0; z < BASE.depth(); z++) for (int y = 0; y < BASE.height(); y++) {
                String row = BASE.aisles()[z][y];
                for (int x = 0; x < row.length(); x++) {
                    char code = row.charAt(x);
                    if (code == ' ' || code == 'X') continue;
                    // Independent rotation of the south-facing pattern around its front controller.
                    int side = x - 24, back = 48 - z;
                    var pos = switch (front) {
                        case SOUTH -> CONTROLLER.offset(side, y, -back);
                        case NORTH -> CONTROLLER.offset(-side, y, back);
                        case EAST -> CONTROLLER.offset(-back, y, -side);
                        case WEST -> CONTROLLER.offset(back, y, side);
                        default -> throw new AssertionError(front);
                    };
                    assertNull(expected.put(pos, code));
                }
            }
            var plan = new ZenithProjectionPlan(CONTROLLER, front, 0);
            assertEquals(expected.size(), plan.cells.size());
            assertEquals(Character.valueOf('R'), expected.get(CONTROLLER.relative(front.getCounterClockWise())));
            for (var cell : plan.cells) {
                assertEquals(Character.valueOf(cell.code()), expected.remove(cell.pos()));
                assertEquals(1 + cell.pos().getY() - CONTROLLER.getY(), cell.layer());
                assertFalse(cell.core());
            }
            assertTrue(expected.isEmpty());
        }
        assertThrows(IllegalArgumentException.class, () -> new ZenithProjectionPlan(CONTROLLER, Direction.UP, 0));
        assertThrows(IllegalArgumentException.class, () -> new ZenithProjectionPlan(CONTROLLER, Direction.NORTH, -1));
    }

    @Test void layeredViewShowsEveryMissingMaterialOnOneFloorAcrossTheWholeBase() {
        var plan = new ZenithProjectionPlan(CONTROLLER, Direction.EAST, 0);
        assertFalse(plan.complete());
        for (int floor : new int[]{1, 2, 4, 17, 38, 56, 64}) {
            plan.scan(c -> c.code() == '#' || c.layer() < floor ? CORRECT : MISSING);
            int built = 0, outstanding = 0, onFloor = 0;
            for (int i = 0; i < plan.cells.size(); i++) {
                var cell = plan.cells.get(i);
                boolean material = cell.code() != '#';
                if (material && cell.layer() < floor) built++;
                if (material && cell.layer() >= floor) outstanding++;
                if (material && cell.layer() == floor) onFloor++;
                assertEquals(material && cell.layer() == floor, plan.visible(i, true));
                assertEquals(material && cell.layer() >= floor, plan.visible(i, false));
            }
            assertTrue(onFloor > 1);
            assertEquals(built, plan.correct);
            assertEquals(outstanding, BASE.materials().stream().mapToInt(plan::needed).sum() + plan.needed('R'));
            assertEquals(floor == 1 ? 1 : 0, plan.needed('R'));
            assertEquals(0, plan.needed('#'));
            assertFalse(plan.complete());
        }
    }

    @Test void fixedFloorIsIndependentOfProgressAndCountsOnlyKnownOutstandingMaterials() {
        var plan = new ZenithProjectionPlan(CONTROLLER, Direction.SOUTH, 0);
        assertEquals(9754, plan.materials); // The controller is already placed.
        assertEquals(64, plan.height());
        var receiver = CONTROLLER.east();
        plan.scan(c -> c.pos().equals(receiver) ? UNKNOWN : c.clearance() ? CORRECT : MISSING);
        assertEquals(1, plan.automaticLayer());
        assertEquals(0, plan.needed(1, 'R'));
        assertEquals(0, plan.needed('R'));
        for (int layer = 1; layer <= 64; layer++) {
            plan.pin(layer);
            assertEquals(layer, plan.layer());
            assertEquals(plan.start(layer), plan.from());
            assertEquals(plan.start(layer + 1), plan.to());
            int total = 0;
            for (int i = plan.from(); i < plan.to(); i++) {
                var cell = plan.cells.get(i);
                assertEquals(layer, cell.layer());
                if (!plan.visible(i, true)) continue;
                assertTrue(plan.needed(layer, cell.code()) > 0);
                total++;
            }
            assertEquals(total, BASE.materials().stream().mapToInt(code -> plan.needed(plan.layer(), code)).sum());
        }
        plan.scan(c -> c.layer() < 5 || c.clearance() ? CORRECT : MISSING);
        assertEquals(64, plan.layer());
        plan.pin(0);
        assertEquals(5, plan.layer());
        assertThrows(IllegalArgumentException.class, () -> plan.pin(65));
        assertThrows(IllegalArgumentException.class, () -> plan.pin(-1));
    }

    @Test void clearingObstructionsAdvancesTheLayerWithoutChargingForAir() {
        var plan = new ZenithProjectionPlan(CONTROLLER, Direction.SOUTH, 0);
        var receiver = CONTROLLER.east();
        var low = CONTROLLER.offset(0, 3, -24);
        var high = CONTROLLER.offset(0, 55, -24);
        long materials = plan.cells.stream().filter(c -> c.code() != '#').count();
        var obstacles = new HashSet<>(Set.of(low, high));
        plan.scan(c -> c.pos().equals(receiver) || obstacles.contains(c.pos()) ? WRONG : CORRECT);
        assertEquals(3, plan.wrong);
        assertEquals(materials - 1, plan.correct);
        assertEquals(1, plan.needed('R'));
        assertEquals(0, plan.needed('#'));
        assertEquals(Set.of(receiver), visible(plan, true));
        assertEquals(Set.of(receiver, low, high), visible(plan, false));
        int first = plan.nextError(-1);
        int second = plan.nextError(first);
        int third = plan.nextError(second);
        assertEquals(receiver, plan.cells.get(first).pos());
        assertEquals(low, plan.cells.get(second).pos());
        assertEquals(high, plan.cells.get(third).pos());
        assertEquals(first, plan.nextError(third));

        for (var pos : new BlockPos[]{low, high}) {
            plan.scan(c -> obstacles.contains(c.pos()) ? WRONG : CORRECT);
            assertEquals(materials, plan.correct);
            assertEquals(obstacles.size(), plan.wrong);
            assertEquals(0, plan.needed('R'));
            assertEquals(0, plan.needed('#'));
            assertEquals(Set.of(pos), visible(plan, true));
            assertFalse(plan.complete());
            obstacles.remove(pos);
        }

        // Even with all materials installed, the reserved air in unloaded chunks is unverified.
        plan.scan(c -> c.pos().equals(high) ? UNKNOWN : CORRECT);
        assertEquals(materials, plan.correct);
        assertEquals(1, plan.unknown);
        assertEquals(0, plan.wrong);
        assertTrue(visible(plan, true).isEmpty());
        assertTrue(visible(plan, false).isEmpty());
        assertFalse(plan.complete());

        plan.scan(c -> CORRECT);
        assertEquals(-1, plan.nextError(third));
        assertEquals(0, plan.unknown);
        assertEquals(0, plan.wrong);
        assertEquals(materials, plan.correct);
        assertTrue(plan.complete());
        assertTrue(visible(plan, false).isEmpty());
    }

    private static Set<BlockPos> visible(ZenithProjectionPlan plan, boolean layered) {
        var result = new HashSet<BlockPos>();
        for (int i = 0; i < plan.cells.size(); i++) {
            if (plan.visible(i, layered)) result.add(plan.cells.get(i).pos());
        }
        return result;
    }
}
