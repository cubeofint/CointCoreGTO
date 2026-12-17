package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumMap;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;

/** Immutable first exposures, stored by physical project run in the hub save, independent of SQL. */
final class HubObservatoryData extends SavedData {
    private final EnumMap<Target,Shot> archive=new EnumMap<>(Target.class);

    static HubObservatoryData get(ServerLevel level,UUID run) {
        return level.getDataStorage().computeIfAbsent(HubObservatoryData::load,HubObservatoryData::new,
                "coint_observatory_"+run);
    }

    boolean add(Shot shot) {
        if (archive.putIfAbsent(shot.target(),shot)!=null) return false;
        setDirty();
        return true;
    }

    List<Shot> shots() { return List.copyOf(archive.values()); }

    static HubObservatoryData load(CompoundTag root) {
        var data=new HubObservatoryData();
        for (var target:TARGETS) {
            if (!root.contains(target.name())) continue;
            var t=root.getCompound(target.name());
            try {
                var lens=new Aim(t.getFloat("Yaw"),t.getFloat("Pitch"),t.getInt("Zoom"),target.mode);
                var shot=new Shot(target,t.getString("Observer"),t.getLong("Time"),t.getFloat("Phase"),lens);
                data.archive.put(target,shot);
            } catch (IllegalArgumentException ignored) {
                // A damaged plate must not prevent the rest of the archive from loading.
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        archive.forEach((key,shot)->{
            CompoundTag t=new CompoundTag();
            t.putString("Observer",shot.observer());
            t.putLong("Time",shot.time());
            t.putFloat("Phase",shot.phase());
            t.putFloat("Yaw",shot.lens().yaw());
            t.putFloat("Pitch",shot.lens().pitch());
            t.putInt("Zoom",shot.lens().zoom());
            root.put(key.name(),t);
        });
        return root;
    }
}
