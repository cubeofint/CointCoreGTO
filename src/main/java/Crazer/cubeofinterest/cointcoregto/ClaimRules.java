package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A missing restriction preserves normal Forge and FTB protection rules. */
final class ClaimRules extends SavedData {
    enum Flag {
        PVP("pvp", "PvP"),
        SPAWN("mob-spawn", "Спавн мобов"),
        ENTRY("entry", "Вход посторонних"),
        DAMAGE("mob-damage", "Урон мобов и по мобам от посторонних"),
        FIRE("fire-spread", "Распространение огня");

        final String key;
        final String title;
        final String permission;

        Flag(String key, String title) {
            this.key = key;
            this.title = title;
            this.permission = "cointcoregto.claim.flag." + key;
        }
    }

    private final EnumMap<Flag, Set<UUID>> denied = new EnumMap<>(Flag.class);

    ClaimRules() {
        for (Flag flag : Flag.values()) denied.put(flag, new HashSet<>());
    }

    boolean active(Flag flag) {
        return !denied.get(flag).isEmpty();
    }

    boolean restricted(UUID team, Flag flag) {
        return denied.get(flag).contains(team);
    }

    void set(UUID team, Flag flag, boolean restrict) {
        Set<UUID> teams = denied.get(flag);
        if (restrict ? teams.add(team) : teams.remove(team)) setDirty();
    }

    static ClaimRules load(CompoundTag tag) {
        ClaimRules data = new ClaimRules();
        for (Flag flag : Flag.values()) {
            CompoundTag teams = tag.getCompound(flag.key);
            for (String id : teams.getAllKeys()) {
                try {
                    if (teams.getBoolean(id)) data.denied.get(flag).add(UUID.fromString(id));
                } catch (IllegalArgumentException ignored) {
                    // Ignore a malformed key without dropping restrictions for other teams.
                }
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        denied.forEach((flag, ids) -> {
            CompoundTag teams = new CompoundTag();
            ids.forEach(id -> teams.putBoolean(id.toString(), true));
            tag.put(flag.key, teams);
        });
        return tag;
    }
}
