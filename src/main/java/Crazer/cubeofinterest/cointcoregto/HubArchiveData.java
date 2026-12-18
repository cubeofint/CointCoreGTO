package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Station world data, independent of the reactor season and individual player progress. */
final class HubArchiveData extends SavedData {
    private final Map<HubArchivePage,Map<Field,String>> changes=new EnumMap<>(HubArchivePage.class);

    static HubArchiveData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubArchiveData::load,HubArchiveData::new,"coint_horizon_archive_text");
    }

    Map<HubArchivePage,Map<Field,String>> snapshot() { return Map.copyOf(changes); }

    // One edit replaces only the selected page, and only if nobody changed it while it was open.
    boolean update(HubArchivePage page,Map<Field,String> expected,Map<Field,String> next) {
        if (!changes.getOrDefault(page,Map.of()).equals(expected)) return false;
        var values=page.overrides(next);
        if (!values.equals(expected)) {
            if (values.isEmpty()) changes.remove(page);
            else changes.put(page,values);
            setDirty();
        }
        return true;
    }

    static HubArchiveData load(CompoundTag root) {
        var data=new HubArchiveData();
        for (var page:HubArchivePage.values()) {
            var tag=root.getCompound(page.name());
            var values=new EnumMap<Field,String>(Field.class);
            for (var key:page.fields) {
                String value=tag.getString(key.name());
                if (key.valid(value)) values.put(key,value);
            }
            var changed=page.overrides(values);
            if (!changed.isEmpty()) data.changes.put(page,changed);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        changes.forEach((page,values)->{
            var tag=new CompoundTag();
            values.forEach((key,value)->tag.putString(key.name(),value));
            root.put(page.name(),tag);
        });
        return root;
    }
}
