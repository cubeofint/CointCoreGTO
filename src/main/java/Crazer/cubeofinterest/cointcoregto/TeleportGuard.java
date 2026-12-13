package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.Set;
import java.util.UUID;

/** Use the same server-side visibility decision as the shared player list. */
public final class TeleportGuard {
    private static final String BYPASS = "cointcoregto.teleport.vanished";

    private TeleportGuard() {}

    public static boolean blocked(ServerPlayer viewer, ServerPlayer target) {
        return viewer != null && target != null && !viewer.getUUID().equals(target.getUUID())
                && !HubRoster.visible(target)
                && !CointCoreGTO.hasLuckPermsPermissionOnly(viewer, BYPASS);
    }

    public static boolean hidden(ServerPlayer viewer, UUID uuid, String name) {
        if (viewer == null) return false;
        var players = viewer.server.getPlayerList();
        for (ServerPlayer target : players.getPlayers()) {
            if (target.getUUID().equals(uuid) || target.getGameProfile().getName().equalsIgnoreCase(name)) {
                if (blocked(viewer, target)) return true;
            }
        }
        // A stored FTB position can outlive its target. Vanishmod retains hidden UUIDs independently.
        if (uuid != null && !uuid.equals(viewer.getUUID()) && ModList.get().isLoaded("vmod")) {
            try {
                var ids = (Set<?>) Class.forName("redstonedubstep.mods.vanishmod.VanishUtil")
                        .getField("VANISHED_PLAYERS").get(null);
                return ids.contains(uuid) && !CointCoreGTO.hasLuckPermsPermissionOnly(viewer, BYPASS);
            } catch (ReflectiveOperationException | LinkageError incompatible) {
                return true;
            }
        }
        return false;
    }

    public static Component unavailable() {
        return Component.translatable("argument.entity.notfound.player");
    }
}
