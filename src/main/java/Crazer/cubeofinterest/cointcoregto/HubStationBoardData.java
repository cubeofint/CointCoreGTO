package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumMap;
import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.HubStationBoard.*;

/** One layout per station world, independent of the current season. Server thread only. */
final class HubStationBoardData extends SavedData {
    private final EnumMap<HubStationBoard,Pose> offsets=new EnumMap<>(HubStationBoard.class);

    static HubStationBoardData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubStationBoardData::load,HubStationBoardData::new,
                "coint_horizon_boards");
    }

    Pose pose(HubStationBoard id) { return offsets.getOrDefault(id,Pose.DEFAULT); }
    Map<HubStationBoard,Pose> snapshot() { return Map.copyOf(offsets); }

    boolean near(HubStationBoard id,net.minecraft.world.phys.Vec3 eye,double radius) {
        return pose(id).move(id.center).distanceToSqr(eye)<=radius*radius;
    }

    // Compare just this screen. Two editors can safely work on different signs at the same time.
    boolean update(HubStationBoard id,Pose expected,Pose value) {
        if (!id.accepts(value) || !pose(id).equals(expected)) return false;
        if (value.equals(expected)) return true;
        if (value.equals(Pose.DEFAULT)) offsets.remove(id);
        else offsets.put(id,value);
        setDirty();
        return true;
    }

    static HubStationBoardData load(CompoundTag tag) {
        var data=new HubStationBoardData();
        for (var id:values()) {
            int[] p=tag.getIntArray(id.name());
            if (p.length!=5) continue;
            try {
                var value=new Pose(p[0],p[1],p[2],p[3],p[4]);
                if (id.accepts(value) && !value.equals(Pose.DEFAULT)) data.offsets.put(id,value);
            } catch (IllegalArgumentException ignored) {
                // A damaged entry must not hide the rest of the station.
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        offsets.forEach((id,p)->tag.putIntArray(id.name(),new int[]{p.x(),p.y(),p.z(),p.scale(),p.yaw()}));
        return tag;
    }
}
