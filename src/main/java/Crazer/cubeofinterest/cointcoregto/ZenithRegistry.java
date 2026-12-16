package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** One per server. Placement order breaks ties after party merges and survives restarts. */
final class ZenithRegistry extends SavedData {
    record Site(String dimension, long position) {}
    private final Map<Site, UUID> sites = new LinkedHashMap<>();
    private final Map<UUID, Long> flights = new HashMap<>();

    UUID owner(Site site) { return sites.get(site); }

    void remember(Site site, UUID owner) {
        if (owner != null && sites.putIfAbsent(site, owner) == null) setDirty();
    }

    void remove(Site site) {
        if (sites.remove(site) != null) setDirty();
    }

    // Only prune a site when the caller can prove that its controller no longer exists.
    Site conflict(Site requested, Set<UUID> members, Predicate<Site> missing) {
        var it = sites.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (!members.contains(entry.getValue())) continue;
            var site = entry.getKey();
            if (site.equals(requested)) return null;
            if (!missing.test(site)) return site;
            it.remove();
            setDirty();
        }
        return null;
    }

    // Keep the flight lock even when a controller or its AE port is replaced mid-flight.
    void launch(Set<UUID> members, long now, int duration) {
        flights.values().removeIf(until -> until <= now);
        for (var member : members) flights.merge(member, now + duration, Math::max);
        setDirty();
    }

    long remaining(Set<UUID> members, long now) {
        long end = now;
        for (var member : members) end = Math.max(end, flights.getOrDefault(member, now));
        return end - now;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        var controllers = new ListTag();
        sites.forEach((site, owner) -> {
            var row = new CompoundTag();
            row.putString("Dimension", site.dimension());
            row.putLong("Pos", site.position());
            row.putUUID("Owner", owner);
            controllers.add(row);
        });
        tag.put("Controllers", controllers);
        var cooldowns = new ListTag();
        flights.forEach((member, until) -> {
            var row = new CompoundTag();
            row.putUUID("Member", member);
            row.putLong("Until", until);
            cooldowns.add(row);
        });
        tag.put("Flights", cooldowns);
        return tag;
    }

    static ZenithRegistry load(CompoundTag tag) {
        var data = new ZenithRegistry();
        for (var t : tag.getList("Controllers", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)t;
            if (row.hasUUID("Owner") && row.contains("Pos") && !row.getString("Dimension").isEmpty())
                data.sites.putIfAbsent(new Site(row.getString("Dimension"), row.getLong("Pos")), row.getUUID("Owner"));
        }
        for (var t : tag.getList("Flights", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)t;
            if (row.hasUUID("Member")) data.flights.put(row.getUUID("Member"), row.getLong("Until"));
        }
        return data;
    }
}
