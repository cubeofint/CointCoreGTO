package Crazer.cubeofinterest.cointcoregto.cosmetic;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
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
    private static final GtoChatAppearance WEB_COLORS = new GtoChatAppearance();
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
        TabDonorPrefix.register();
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        WEB_COLORS.clear();
        store = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            WEB_COLORS.tick(event.getServer());
        }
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

    private static CosmeticSelection displaySelection(ServerPlayer player) {
        UUID uuid = player.getUUID();
        CosmeticSelection local = selection(uuid);
        GtoChatAppearance.Colors colors = WEB_COLORS.colors(uuid);
        if (colors.equals(GtoChatAppearance.Colors.EMPTY)) {
            return local;
        }
        try {
            return LuckPermsAccess.websiteColors(player, colors).applyTo(local);
        } catch (IllegalStateException | IllegalArgumentException | LinkageError unavailable) {
            return local;
        }
    }

    public static boolean allowed(ServerPlayer player, String field) {
        CosmeticSelection.validateField(field);
        try {
            return LuckPermsAccess.allowed(player, field);
        } catch (IllegalStateException | LinkageError unavailable) {
            return false;
        }
    }

    public static String identity(ServerPlayer player, String rankPrefix, String staffTag) {
        CosmeticFormat.Rights rights = new CosmeticFormat.Rights(allowed(player, "prefix"), allowed(player, "prefix_color"),
                allowed(player, "name_color"), allowed(player, "chat_color"));
        return CosmeticFormat.identity(rankPrefix, staffTag, player.getGameProfile().getName(), donorPrefix(player.getUUID()),
                displaySelection(player), rights);
    }

    static String donorPrefix(UUID player) {
        try {
            return LuckPermsAccess.donorPrefix(player);
        } catch (IllegalStateException | LinkageError unavailable) {
            return "";
        }
    }

    // Forge loads event subscribers on the client too. Keep every optional LP
    // type in this lazy class, including User return types and ContextSet calls.
    private static final class LuckPermsAccess {
        private static User user(ServerPlayer player) {
            return LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class).getUser(player);
        }

        static boolean allowed(ServerPlayer player, String field) {
            User user = user(player);
            return user != null && user.getCachedData().getPermissionData()
                    .checkPermission("cointcoregto.cosmetic." + field).asBoolean();
        }

        static GtoChatAppearance.Colors websiteColors(ServerPlayer player, GtoChatAppearance.Colors colors) {
            var adapter = LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class);
            User user = adapter.getUser(player);
            if (user == null) {
                return GtoChatAppearance.Colors.EMPTY;
            }
            List<String> groups = user.getInheritedGroups(adapter.getQueryOptions(player)).stream().map(Group::getName).toList();
            return colors.forGroups(groups);
        }

        static String donorPrefix(UUID player) {
            User user = LuckPermsProvider.get().getUserManager().getUser(player);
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
    }

    public static String chatColor(ServerPlayer player) {
        String color = displaySelection(player).chatColor();
        return !color.isEmpty() && allowed(player, "chat_color") ? "§" + color : "§f";
    }
}
