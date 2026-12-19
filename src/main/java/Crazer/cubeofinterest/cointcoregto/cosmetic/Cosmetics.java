package Crazer.cubeofinterest.cointcoregto.cosmetic;

import Crazer.cubeofinterest.cointcoregto.HubService;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.query.QueryOptions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class Cosmetics {
    private static final GtoChatAppearance WEB_APPEARANCE = new GtoChatAppearance();
    private static volatile CosmeticStore store;
    private static volatile GtoPrefixSync questPrefixes;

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
        questPrefixes = GtoPrefixSync.start(event.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        GtoPrefixSync sync = questPrefixes;
        questPrefixes = null;
        if (sync != null) sync.stop();
        WEB_APPEARANCE.clear();
        store = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            WEB_APPEARANCE.tick(event.getServer());
            GtoPrefixSync sync = questPrefixes;
            if (sync != null) sync.tick();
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
        GtoChatAppearance.Choices choices = WEB_APPEARANCE.choices(uuid);
        if (choices.equals(GtoChatAppearance.Choices.EMPTY)) {
            return local;
        }
        try {
            return LuckPermsAccess.websiteChoices(player, choices).applyTo(local);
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
        if (HubService.hasEvents(player)) staffTag += "§1[Ивенты]§r ";
        GtoPrefixSync sync = questPrefixes;
        String displayRank = sync == null ? rankPrefix : sync.format(player, rankPrefix);
        return CosmeticFormat.identity(displayRank, staffTag, player.getGameProfile().getName(), donorPrefix(player.getUUID()),
                displaySelection(player), rights);
    }

    static String donorPrefix(UUID player) {
        try {
            return LuckPermsAccess.donorPrefix(player);
        } catch (IllegalStateException | LinkageError unavailable) {
            return "";
        }
    }

    static String tabPrefix(UUID player) {
        String events = HubService.hasEvents(player) ? "&1[Ивенты]&r " : "";
        try {
            return events + LuckPermsAccess.tabPrefix(player, selection(player), WEB_APPEARANCE.choices(player));
        } catch (IllegalStateException | IllegalArgumentException | LinkageError unavailable) {
            return events;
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
            return user != null && allowed(user.getCachedData().getPermissionData(), field);
        }

        private static boolean allowed(CachedPermissionData permissions, String field) {
            return permissions.checkPermission("cointcoregto.cosmetic." + field).asBoolean();
        }

        static GtoChatAppearance.Choices websiteChoices(ServerPlayer player, GtoChatAppearance.Choices choices) {
            var adapter = LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class);
            User user = adapter.getUser(player);
            return user == null ? GtoChatAppearance.Choices.EMPTY
                    : forGroups(choices, user.getInheritedGroups(adapter.getQueryOptions(player)));
        }

        private static GtoChatAppearance.Choices forGroups(GtoChatAppearance.Choices choices, Collection<Group> groups) {
            return choices.equals(GtoChatAppearance.Choices.EMPTY) ? choices
                    : choices.forGroups(groups.stream().map(Group::getName).toList());
        }

        static String tabPrefix(UUID player, CosmeticSelection local, GtoChatAppearance.Choices choices) {
            // The TAB callback can run off the game thread. Use the same UUID-based LP lookup as donor labels.
            User user = LuckPermsProvider.get().getUserManager().getUser(player);
            if (user == null) return "";
            QueryOptions options = user.getQueryOptions();
            var groups = user.getInheritedGroups(options);
            var permissions = user.getCachedData().getPermissionData(options);
            var rights = new CosmeticFormat.Rights(allowed(permissions, "prefix"), allowed(permissions, "prefix_color"),
                    allowed(permissions, "name_color"), false);
            return CosmeticFormat.tabPrefix(donorPrefix(groups, options), forGroups(choices, groups).applyTo(local), rights);
        }

        static String donorPrefix(UUID player) {
            User user = LuckPermsProvider.get().getUserManager().getUser(player);
            if (user == null) return "";
            QueryOptions options = user.getQueryOptions();
            return donorPrefix(user.getInheritedGroups(options), options);
        }

        private static String donorPrefix(Collection<Group> groups, QueryOptions options) {
            List<String> order = List.of("thorium", "uranium", "plutonium", "quantum", "fusion", "singularity");
            int best = -1;
            String selected = "";
            // Donor labels have their own ordering. No LP group weights/primary group need to change.
            for (var group : groups) {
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
