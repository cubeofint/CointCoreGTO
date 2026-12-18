package Crazer.cubeofinterest.cointcoregto.gameplay;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** FTB Ranks is only installed on the game nodes. Resolve its public API once, never cache ranks across reloads. */
final class FtbRankAccess {
    private final Method manager, getRank, isAdded, add, remove;
    private final List<String> eras, homes, donors;

    FtbRankAccess(GameplayConfig config) throws ReflectiveOperationException {
        String api = "dev.ftb.mods.ftbranks.api.";
        manager = Class.forName(api + "FTBRanksAPI").getMethod("manager");
        getRank = Class.forName(api + "RankManager").getMethod("getRank", String.class);
        Class<?> rank = Class.forName(api + "Rank");
        isAdded = rank.getMethod("isAdded", ServerPlayer.class);
        add = rank.getMethod("add", GameProfile.class);
        remove = rank.getMethod("remove", GameProfile.class);
        eras = config.eras().stream().map(GameplayConfig.Era::group).toList();
        homes = IntStream.rangeClosed(0, config.maxHomes()).mapToObj(i -> "homes_" + i).toList();
        donors = config.donors().stream().map(tier -> "donor_" + tier.group()).toList();
    }

    void progression(ServerPlayer player, int era, int limit) throws ReflectiveOperationException {
        if (era >= 0) select(player, eras, eras.get(era), false);
        select(player, homes, "homes_" + limit, false);
    }

    void donor(ServerPlayer player, String group) throws ReflectiveOperationException {
        select(player, donors, group == null ? null : "donor_" + group, group != null);
    }

    private void select(ServerPlayer player, List<String> names, String desired, boolean requireAll)
            throws ReflectiveOperationException {
        Object current = manager.invoke(null);
        List<String> missing = new ArrayList<>();
        List<Object> stale = new ArrayList<>();
        Object target = null;
        for (String name : names) {
            var rank = ((Optional<?>) getRank.invoke(current, name)).orElse(null);
            if (rank == null) {
                if (requireAll || name.equals(desired)) missing.add(name);
            } else if (name.equals(desired)) {
                target = rank;
            } else if ((boolean) isAdded.invoke(rank, player)) {
                stale.add(rank);
            }
        }
        if (!missing.isEmpty()) throw new IllegalStateException("Missing FTB ranks " + missing);
        for (Object rank : stale) {
            remove.invoke(rank, player.getGameProfile());
            if ((boolean) isAdded.invoke(rank, player)) throw new IllegalStateException("Failed to remove FTB rank " + rank);
        }
        if (target != null && !(boolean) isAdded.invoke(target, player)) {
            add.invoke(target, player.getGameProfile());
            if (!(boolean) isAdded.invoke(target, player)) throw new IllegalStateException("Failed to add FTB rank " + desired);
        }
    }
}
