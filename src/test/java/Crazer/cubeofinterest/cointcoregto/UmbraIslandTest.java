package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.UmbraIsland.*;
import static org.junit.jupiter.api.Assertions.*;

class UmbraIslandTest {
    @Test void generationIsBoundedAndDeterministic() {
        var layout = layout();
        assertEquals(layout, layout());
        assertTrue(layout.size() < 10_000);
        assertTrue(layout.keySet().stream().allMatch(c ->
                c.x() >= -16 && c.x() <= 31 && c.z() >= -16 && c.z() <= 31 && c.y() >= 0 && c.y() < 256));
        assertEquals(RETURN, layout.keySet().stream().reduce((a, b) -> b).orElseThrow());
        assertEquals(Material.EXIT, layout.get(RETURN));
        assertEquals(Material.ORE, layout.get(SEAM));
        assertEquals(7, layout.values().stream().filter(m -> m == Material.ORE).count());
        assertEquals(1, layout.values().stream().filter(m -> m == Material.EXIT).count());
    }

    @Test void everyVeinHasAReachableNeighbourAndSeveralDistantAlternatives() {
        var m=layout();
        var walk=new java.util.HashSet<Cell>();
        var queue=new java.util.ArrayDeque<Cell>();
        queue.add(LANDING);
        while (!queue.isEmpty()) {
            var c=queue.remove();
            if (!walk.add(c)) continue;
            for (var n:java.util.List.of(new Cell(c.x()-1,81,c.z()),new Cell(c.x()+1,81,c.z()),
                    new Cell(c.x(),81,c.z()-1),new Cell(c.x(),81,c.z()+1))) {
                if (!m.containsKey(n) && !m.containsKey(new Cell(n.x(),82,n.z())) && m.containsKey(new Cell(n.x(),80,n.z()))) queue.add(n);
            }
        }
        for (var v:VEINS) {
            assertEquals(Material.ORE,m.get(v));
            assertTrue(walk.stream().anyMatch(c->Math.abs(c.x()-v.x())+Math.abs(c.z()-v.z())==1),v.toString());
            assertTrue(VEINS.stream().filter(c->Math.hypot(c.x()-v.x(),c.z()-v.z())>=11).count()>=2,v.toString());
        }
    }

    @Test void arrivalAndBothInteractionsHaveAContinuousWalkablePath() {
        var layout = layout();
        assertEquals(SEAM.x(), LANDING.x());
        assertEquals(RETURN.x(), LANDING.x());
        assertTrue(LANDING.z() < RETURN.z() && LANDING.z() > SEAM.z());
        for (int z = SEAM.z() + 1; z < RETURN.z(); z++) {
            for (int x = LANDING.x() - 1; x <= LANDING.x() + 1; x++) {
                assertNotNull(layout.get(new Cell(x, LANDING.y() - 1, z)));
                for (int dy = 0; dy < 3; dy++)
                    assertFalse(layout.containsKey(new Cell(x, LANDING.y() + dy, z)));
            }
        }
    }
}
