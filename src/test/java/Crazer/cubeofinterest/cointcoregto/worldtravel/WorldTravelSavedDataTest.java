package Crazer.cubeofinterest.cointcoregto.worldtravel;

import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelSavedData.Destination;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorldTravelSavedDataTest {
    private static final ResourceLocation MOON = ResourceLocation.tryParse("ad_astra:moon");
    private static final ResourceLocation MARS = ResourceLocation.tryParse("ad_astra:mars");

    @Test
    void exactPointAndDimensionQuestRuleRoundTripSeparately() {
        var data = new WorldTravelSavedData();
        var moon = new Destination("moon", "Лунная станция", 1, MOON, 12.25, 82.0, -9.625, 94.0f, 4.0f);
        var mars = new Destination("mars", "Марс", 2, MARS, 20.25, 100.0, 3.625, 180.0f, 0.0f);
        data.put(mars);
        data.put(moon);
        data.setRequirement(MOON, QuestRequirement.parse("1A & 2B | 3C"));

        var loaded = WorldTravelSavedData.load(data.save(new CompoundTag()));
        assertEquals(List.of(moon, mars), loaded.destinations());
        assertTrue(loaded.requirements().get(MOON).isMet(Set.of(0x1AL, 0x2BL)::contains));
        assertFalse(loaded.requirements().get(MOON).isMet(Set.of(0x1AL)::contains));
        assertNull(loaded.requirements().get(MARS));
        assertFalse(loaded.isDirty());

        assertTrue(loaded.remove(moon.id()));
        var afterRemoval = WorldTravelSavedData.load(loaded.save(new CompoundTag()));
        assertEquals(List.of(mars), afterRemoval.destinations());
        assertFalse(afterRemoval.requirements().get(MOON).isMet(id -> false),
                "Removing a menu point must not unlock all other entry routes to the planet");
    }

    @Test
    void malformedSavedQuestConditionLeavesTheDimensionLocked() {
        var tag = new CompoundTag();
        var requirements = new CompoundTag();
        requirements.putString(MOON.toString(), "1A &");
        tag.put("Requirements", requirements);
        var loaded = WorldTravelSavedData.load(tag);
        assertFalse(loaded.requirements().get(MOON).isMet(id -> true));
    }
}
