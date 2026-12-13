package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ClaimRules.Flag;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClaimRulesTest {
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test void noDefaultRestrictionsOrSharedPermissions() {
        var rules = new ClaimRules();
        assertEquals(5, Arrays.stream(Flag.values()).map(flag -> flag.permission).distinct().count());
        for (Flag flag : Flag.values()) {
            assertFalse(rules.active(flag));
            assertFalse(rules.restricted(first, flag));
            assertEquals("cointcoregto.claim.flag." + flag.key, flag.permission);
        }
    }

    @Test void togglingOneTeamNeverChangesAnotherTeamOrFlag() {
        var rules = new ClaimRules();
        rules.set(first, Flag.ENTRY, true);
        rules.set(first, Flag.DAMAGE, true);
        rules.set(second, Flag.ENTRY, true);
        rules.set(first, Flag.ENTRY, false);
        assertTrue(rules.active(Flag.ENTRY));
        assertTrue(rules.restricted(second, Flag.ENTRY));
        assertFalse(rules.restricted(first, Flag.ENTRY));
        assertFalse(rules.restricted(second, Flag.DAMAGE));
        assertTrue(rules.restricted(first, Flag.DAMAGE));
        rules.set(second, Flag.ENTRY, false);
        assertFalse(rules.active(Flag.ENTRY));
    }

    @Test void changesPersistUnderStableKeysAndIgnoreMalformedIds() {
        var data = new ClaimRules();
        for (Flag flag : Flag.values()) data.set(first, flag, true);
        assertTrue(data.isDirty());
        data.setDirty(false);
        data.set(first, Flag.FIRE, true);
        assertFalse(data.isDirty());
        var tag = data.save(new CompoundTag());
        tag.getCompound("entry").putBoolean("broken", true);
        tag.getCompound("entry").putBoolean(second.toString(), false);
        var copy = ClaimRules.load(tag);
        assertFalse(copy.isDirty());
        for (Flag flag : Flag.values()) {
            assertTrue(copy.restricted(first, flag));
            assertFalse(copy.restricted(second, flag));
        }
    }
}
