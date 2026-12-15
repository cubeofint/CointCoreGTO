package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.stream.IntStream;

import static Crazer.cubeofinterest.cointcoregto.industry.ZenithProjectionPlan.State.*;
import static org.junit.jupiter.api.Assertions.*;

class ZenithProjectionPlanTest {
    @Test void allRotationsUseTheFrontControllerAndOnlyTheRequestedStage() {
        var controller = new BlockPos(-17, 71, 15);
        var max = ZenithLayout.upgraded(ZenithLayout.build(), i -> "stage_" + i);
        for (var front : Direction.Plane.HORIZONTAL) {
            var axis = front.getCounterClockWise();
            var unique = new HashSet<BlockPos>();
            for (int stage = 1; stage <= 8; stage++) {
                var plan = new ZenithProjectionPlan(controller, front, stage);
                assertEquals(stage == 1 || stage == 8 ? 236 : 220, plan.cells.size());
                assertEquals(4, plan.cells.stream().filter(ZenithProjectionPlan.Cell::core).count());
                for (var cell : plan.cells) {
                    var offset = cell.pos().subtract(controller);
                    int x = offset.getX()*axis.getStepX() + offset.getZ()*axis.getStepZ();
                    int z = offset.getX()*front.getStepX() + offset.getZ()*front.getStepZ();
                    assertTrue(unique.add(cell.pos()));
                    assertEquals(cell.code(),max.aisles()[48+z][offset.getY()].charAt(24+x));
                    assertEquals(offset.getY(),(stage-1)*7+cell.layer());
                    if (cell.core()) {
                        assertEquals('0'+stage,(int)cell.code());
                        assertEquals(20,Math.abs(x));
                        assertTrue(z == -4 || z == -44);
                    }
                }
            }
            assertEquals(1792, unique.size());
        }
        assertThrows(IllegalArgumentException.class, () -> new ZenithProjectionPlan(controller, Direction.NORTH, 9));
    }

    @Test void automaticLayersProgressIndependentlyAndUnknownNeverCountsAsFinished() {
        var plan = new ZenithProjectionPlan(new BlockPos(15, 72, -16), Direction.WEST, 1);
        assertFalse(plan.complete());
        plan.scan(c -> c.layer() <= c.corner() ? CORRECT : c.core() ? WRONG : MISSING);
        assertEquals(4,plan.wrong);
        assertEquals(4,plan.needed('1'));
        var layers = new HashSet<Integer>();
        for (int i=0;i<plan.cells.size();i++) {
            var c=plan.cells.get(i);
            assertEquals(c.layer()>c.corner(),plan.visible(i,false));
            if (plan.visible(i,true)) {
                assertEquals(c.corner()+1,c.layer());
                layers.add(c.layer());
            }
        }
        assertEquals(4,layers.size());
        plan.scan(c -> c == plan.cells.get(0) ? UNKNOWN : c.corner()==0 && c.core() ? MISSING : CORRECT);
        assertEquals(1,plan.unknown);
        assertEquals(1,plan.needed('1'));
        assertTrue(IntStream.range(0,plan.cells.size()).noneMatch(i -> plan.visible(i,true)));
        assertEquals(1,IntStream.range(0,plan.cells.size()).filter(i -> plan.visible(i,false)).count());
        plan.scan(c -> c == plan.cells.get(0) ? UNKNOWN : CORRECT);
        assertFalse(plan.complete());
        plan.scan(c -> CORRECT);
        assertTrue(plan.complete());
        assertEquals(0,plan.needed('1'));
        assertTrue(IntStream.range(0,plan.cells.size()).noneMatch(i -> plan.visible(i,false)));
    }
}
