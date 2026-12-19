package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HubInvViewSnapshotTest {
    @Test
    void curioSnapshotRetainsEmptySlotsAndBackpackContentsId() throws IOException {
        UUID contentsId = UUID.randomUUID();
        var metadata = new CompoundTag();
        metadata.putUUID("contentsUuid", contentsId);
        var backpack = new CompoundTag();
        backpack.putString("id", "sophisticatedbackpacks:backpack");
        backpack.put("tag", metadata);
        var equipped = new CompoundTag();
        equipped.put("Item", backpack);
        equipped.putString("Label", "back 1");

        var slots = new ListTag();
        slots.add(new CompoundTag());
        slots.add(equipped);
        var snapshot = new CompoundTag();
        snapshot.put("Curios", slots);
        var received = HubInvViewSnapshot.decode(HubInvViewSnapshot.encode(snapshot));

        assertEquals(snapshot, received);
        assertEquals(contentsId, received.getList("Curios", Tag.TAG_COMPOUND)
                .getCompound(1).getCompound("Item").getCompound("tag").getUUID("contentsUuid"));
    }

    @Test
    void rejectsMalformedAndOversizedSnapshots() {
        assertThrows(IOException.class, () -> HubInvViewSnapshot.decode(new byte[]{1, 2, 3}));
        assertThrows(IOException.class, () -> HubInvViewSnapshot.decode(new byte[HubInvViewNetwork.MAX_DATA + 1]));
    }
}
