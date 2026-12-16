package Crazer.cubeofinterest.cointcoregto;

import java.util.Base64;
import java.util.BitSet;
import java.util.UUID;
import java.util.zip.Inflater;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorMenuTest {
    private final HubReactorMenu menu = new HubReactorMenu();
    private final UUID run = UUID.randomUUID();

    private String publish(HubReactorShell shell, BitSet owned, Phase phase) {
        var supply = new Supplies(0,0);
        menu.publish(run, new HubReactorBuildView(shell == null ? 0 : shell.layout, phase,
                true, 0, 10000, 10000, shell == null ? 0 : shell.parts.size(), owned, IDLE, supply, supply));
        return menu.marker(run);
    }

    @Test void physicalCellsOverrideFullFundingAndNeverLeakIntoANewRun() throws Exception {
        var shell = HubReactorShell.AURORA;
        var mask = new BitSet();
        mask.set(0); // foundation centre, not the first cell in Y/Z/X order
        String marker = publish(shell, mask, Phase.BUILDING);
        assertTrue(marker.startsWith("coint:reactor:2:c5e597bb:building:demo:"));
        assertNull(menu.marker(UUID.randomUUID()));
        var zip = new Inflater();
        try {
            zip.setInput(Base64.getUrlDecoder().decode(marker.split(":")[6]));
            byte[] data = new byte[3000];
            zip.inflate(data);
            assertTrue(zip.finished());
            BitSet cells = BitSet.valueOf(data);
            assertEquals(1, cells.cardinality());
            assertEquals(shell.parts.stream().filter(p -> p.y()==0 && (p.z()<0 || p.z()==0 && p.x()<0)).count(),
                    cells.nextSetBit(0));
        } finally {
            zip.end();
        }
        mask.clear(0);
        mask.set(1);
        assertNotEquals(marker, publish(shell, mask, Phase.BUILDING));
        assertNull(publish(null, new BitSet(), Phase.NO_SITE));
    }

    @Test void bothPalettesAndAllSavedHullsHaveStableSignatures() {
        var mask = new BitSet();
        assertTrue(publish(HubReactorShell.CLASSIC, mask, Phase.REMOVING).contains(":a331bbd:removing:"));
        assertTrue(publish(HubReactorShell.CERAMIC, mask, Phase.PAUSED).contains(":cb6a0d45:paused:"));
        assertEquals(publish(HubReactorShell.CERAMIC, mask, Phase.WAITING),
                publish(HubReactorShell.INDUSTRIAL, mask, Phase.WAITING));
        mask.set(0, HubReactorShell.AURORA.parts.size());
        String waiting = publish(HubReactorShell.AURORA, mask, Phase.ASSEMBLED);
        assertTrue(waiting.contains(":waiting:"));
        assertEquals(waiting, publish(HubReactorShell.AURORA_INDUSTRIAL, mask, Phase.IGNITION));
        assertEquals(waiting.replace(":waiting:",":live:"), publish(HubReactorShell.AURORA, mask, Phase.ONLINE));
    }
}
