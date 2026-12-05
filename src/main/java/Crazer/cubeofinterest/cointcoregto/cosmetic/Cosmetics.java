package Crazer.cubeofinterest.cointcoregto.cosmetic;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class Cosmetics {
    private static volatile CosmeticStore store;

    private Cosmetics() {}

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        CosmeticStore next = new CosmeticStore(event.getServer().getServerDirectory().toPath().resolve("cointcore/cosmetics.json"));
        store = next;
        try {
            next.load();
        } catch (IOException error) {
            LogManager.getLogger("CointCoreGTO:Cosmetics").error("Cannot load cosmetics; keeping rank formatting", error);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        store = null;
    }

    public static void set(UUID player, String field, String value) throws IOException {
        CosmeticStore current = store;
        if (current == null) throw new IllegalStateException("Сервер ещё не готов.");
        current.set(player, field, value);
    }

    public static CosmeticSelection selection(UUID player) {
        CosmeticStore current = store;
        return current == null ? CosmeticSelection.EMPTY : current.selection(player);
    }

    private static User user(ServerPlayer player) {
        try {
            return LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class).getUser(player);
        } catch (IllegalStateException | LinkageError unavailable) {
            return null;
        }
    }

    public static boolean allowed(ServerPlayer player, String field) {
        CosmeticSelection.validateField(field);
        User user = user(player);
        return user != null && user.getCachedData().getPermissionData()
                .checkPermission("cointcoregto.cosmetic." + field).asBoolean();
    }

    public static String identity(ServerPlayer player, String rankPrefix, String staffTag) {
        User user = user(player);
        String donor = donorPrefix(user);
        CosmeticFormat.Rights rights = new CosmeticFormat.Rights(allowed(player, "prefix"), allowed(player, "prefix_color"),
                allowed(player, "name_color"), allowed(player, "chat_color"));
        return CosmeticFormat.identity(rankPrefix, staffTag, player.getGameProfile().getName(), donor,
                selection(player.getUUID()), rights);
    }

    private static String donorPrefix(User user) {
        if (user == null) return "";
        List<String> order = List.of("thorium", "uranium", "plutonium", "quantum", "fusion", "singularity");
        var options = user.getQueryOptions();
        int best = -1;
        String selected = "";
        // Donor labels have their own ordering. No LP group weights/primary group need to change.
        for (var group : user.getInheritedGroups(options)) {
            int tier = order.indexOf(group.getName());
            if (tier < best || tier < 0) continue;
            String label = "";
            int specificity = -1;
            for (var meta : group.getNodes(NodeType.META)) {
                if (!meta.getMetaKey().equals("cointcoregto.donor_prefix") || meta.hasExpired()
                        || !options.satisfies(meta.getContexts())) continue;
                if (meta.getContexts().size() > specificity) {
                    specificity = meta.getContexts().size();
                    label = meta.getMetaValue();
                }
            }
            if (!label.isEmpty()) {
                best = tier;
                selected = label;
            }
        }
        return selected.replace('&', '§');
    }

    public static String chatColor(ServerPlayer player) {
        String color = selection(player.getUUID()).chatColor();
        return !color.isEmpty() && allowed(player, "chat_color") ? "§" + color : "§f";
    }
}
