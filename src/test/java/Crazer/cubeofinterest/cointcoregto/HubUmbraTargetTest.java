package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HubUmbraTargetTest {
    @Test void energyTargetsCurrentCoreOnlyAcrossStationReloads() {
        UUID run=UUID.randomUUID();
        var center=new BlockPos(-112,83,60);
        var saved=new CompoundTag();
        saved.putUUID("Run",run);
        saved.putLong("Center",center.asLong());
        saved.putLongArray("Owned",new long[0]);
        for(var shell:HubReactorShell.values()) {
            saved.putInt("Layout",shell.layout);
            var binding=HubReactorWorldSite.load(saved);
            assertEquals(center.above(shell.coreY),binding.coreTarget(run));
            assertNull(binding.coreTarget(UUID.randomUUID()));
        }
        saved.putBoolean("Removing",true);
        assertNull(HubReactorWorldSite.load(saved).coreTarget(run));
        saved.putBoolean("Removing",false);
        saved.remove("Center");
        assertNull(HubReactorWorldSite.load(saved).coreTarget(run));
        assertNull(HubReactorWorldSite.load(new CompoundTag()).coreTarget(run));
    }
}
