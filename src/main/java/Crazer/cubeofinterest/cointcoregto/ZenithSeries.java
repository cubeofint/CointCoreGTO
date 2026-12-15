package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Only the unsent budget survives a reload. Permission to debit a grid is never serialized. */
record ZenithSeries(UUID id, ZenithTier tier, List<Parcel> parcels) {
    record Parcel(HubReactorMaterial requirement, String actual, UUID target, int left, int rate) {
        Parcel {
            Objects.requireNonNull(target);
            if (!HubReactorMaterial.resource(actual) || left < 1 || left > Math.max(requirement.normal(),requirement.expert())
                    || rate < 1 || rate > left || requirement.liquid() != HubReactorMaterial.liquid(actual)
                    || requirement.liquid() && !actual.equals(requirement.id()))
                throw new IllegalArgumentException("Invalid Zenith parcel");
        }

        Parcel remainder(int budget, int sent) {
            if (budget < 0 || budget > left || sent < 0 || sent > Math.min(rate,budget))
                throw new IllegalArgumentException("Invalid Zenith debit");
            return budget == sent ? null : new Parcel(requirement,actual,target,budget-sent,Math.min(rate,budget-sent));
        }
    }

    ZenithSeries {
        Objects.requireNonNull(id);
        parcels = List.copyOf(parcels);
        if (parcels.isEmpty() || parcels.size() > tier.slots()) throw new IllegalArgumentException("Invalid Zenith series");
        var resources = new HashSet<String>();
        for (var p : parcels) {
            if (!resources.add(p.actual) || p.rate > tier.capacity(p.actual))
                throw new IllegalArgumentException("Invalid Zenith cargo limit");
        }
    }

    // The simulated amount may differ from the actual extraction on a busy or depleted grid.
    static List<Parcel> outstanding(List<Parcel> approved, Map<String,Integer> debited) {
        var next = new ArrayList<Parcel>();
        for (var parcel : approved) {
            var rest = parcel.remainder(parcel.left,debited.getOrDefault(parcel.actual,0));
            if (rest != null) next.add(rest);
        }
        return List.copyOf(next);
    }

    CompoundTag save(UUID owner) {
        var tag = new CompoundTag();
        tag.putUUID("Owner",owner);
        tag.putUUID("Series",id);
        tag.putInt("Tier",tier.ordinal());
        var lines = new ListTag();
        for (var p : parcels) {
            var line = new CompoundTag();
            line.putUUID("Target",p.target);
            line.putString("Resource",p.actual);
            line.putString("Requirement",p.requirement.id());
            line.putString("Tag",p.requirement.tag());
            line.putInt("Normal",p.requirement.normal());
            line.putInt("Expert",p.requirement.expert());
            line.putInt("Left",p.left);
            line.putInt("Rate",p.rate);
            lines.add(line);
        }
        tag.put("Lines",lines);
        return tag;
    }

    static ZenithSeries load(CompoundTag tag, UUID owner) {
        if (owner == null || !tag.hasUUID("Owner") || !owner.equals(tag.getUUID("Owner"))) return null;
        var tier = ZenithTier.at(tag.getInt("Tier"));
        var lines = tag.getList("Lines",Tag.TAG_COMPOUND);
        if (tier == null || !tier.automatic() || lines.size() > tier.slots())
            throw new IllegalArgumentException("Invalid saved Zenith tier");
        var parcels = new ArrayList<Parcel>();
        for (int i=0;i<lines.size();i++) {
            var line = lines.getCompound(i);
            var mat = new HubReactorMaterial(line.getString("Requirement"),line.getString("Tag"),
                    line.getInt("Normal"),line.getInt("Expert"));
            parcels.add(new Parcel(mat,line.getString("Resource"),line.getUUID("Target"),
                    line.getInt("Left"),line.getInt("Rate")));
        }
        return new ZenithSeries(tag.getUUID("Series"),tier,parcels);
    }
}
