package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.privilege.DonorPrivileges;
import dev.architectury.event.EventResult;
import dev.ftb.mods.ftbquests.events.ObjectCompletedEvent;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.PermissionHolder;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.query.QueryOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static Crazer.cubeofinterest.cointcoregto.gameplay.GameplayEvents.LOG;

final class RankSync {
    private static boolean registered;
    private final MinecraftServer server;
    private final GameplayConfig config;
    private final Map<Long, Integer> quests = new HashMap<>();
    private final Map<UUID, Integer> ownDue = new HashMap<>(), partyDue = new HashMap<>();
    private final Map<UUID, Bonuses> applied = new HashMap<>();
    private final Map<UUID, String> warnings = new HashMap<>();
    private FtbRankAccess ftb;
    private record Bonuses(int era, int homes, GameplayConfig.Donor donor) {}

    RankSync(MinecraftServer server, GameplayConfig config) {
        this.server = server;
        this.config = config;
        for (int i = 0; i < config.eras().size(); i++)
            quests.put(Long.parseUnsignedLong(config.eras().get(i).quest(), 16), i);
        try {
            ftb = new FtbRankAccess(config);
        } catch (ReflectiveOperationException | LinkageError error) {
            LOG.error("FTB rank and bonus sync disabled, check FTB Ranks installation", error);
        }
    }

    static void register() {
        if (registered) return;
        ObjectCompletedEvent.QUEST.register(event -> {
            var sync = GameplayEvents.ranks;
            if (sync == null) return EventResult.pass();
            Integer index = sync.quests.get(event.getObject().getId());
            if (index == null) return EventResult.pass();
            Set<UUID> seen = new HashSet<>();
            for (var player : event.getNotifiedPlayers()) {
                if (seen.add(player.getUUID()) && player.server == sync.server) sync.advance(player, index, true);
            }
            return EventResult.pass();
        });
        TeamEvent.PLAYER_CHANGED.register(event -> {
            var sync = GameplayEvents.ranks;
            if (sync == null || !event.getTeam().isPartyTeam()) return;
            sync.partyDue.put(event.getPlayerId(), sync.server.getTickCount() + sync.config.partySyncTicks());
        });
        registered = true;
    }

    void login(ServerPlayer player) {
        int own = server.getTickCount() + config.loginSyncTicks();
        ownDue.put(player.getUUID(), own);
        partyDue.put(player.getUUID(), own + 40);
        reconcile(player);
    }

    void logout(ServerPlayer player) {
        UUID id = player.getUUID();
        ownDue.remove(id);
        partyDue.remove(id);
        applied.remove(id);
        warnings.remove(id);
        revoke(player);
    }

    void tick() {
        int now = server.getTickCount();
        if (now % config.donorCheckTicks() == 0) {
            for (var player : server.getPlayerList().getPlayers()) reconcile(player);
        }
        runDue(ownDue, now, false);
        runDue(partyDue, now, true);
    }

    private void runDue(Map<UUID, Integer> pending, int now, boolean party) {
        if (pending.isEmpty()) return;
        pending.entrySet().removeIf(entry -> {
            if (now - entry.getValue() < 0) return false;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                try {
                    if (party) syncParty(player);
                    else advance(player, -1, false);
                } catch (RuntimeException error) {
                    LOG.error("Cannot sync progression for {}", entry.getKey(), error);
                }
            }
            return true;
        });
    }

    private static Team party(ServerPlayer player) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayer(player).filter(Team::isPartyTeam).orElse(null);
    }

    private void syncParty(ServerPlayer player) {
        Team team = party(player);
        if (team == null) return;
        var teamId = team.getId();
        var users = LuckPermsProvider.get().getUserManager();
        Map<UUID, CompletableFuture<Integer>> levels = new HashMap<>();
        for (UUID id : team.getMembers()) {
            if (id.equals(player.getUUID())) continue;
            User cached = users.getUser(id);
            var user = cached != null ? CompletableFuture.completedFuture(cached) : users.loadUser(id);
            levels.put(id, user.thenApply(u -> config.highestEra(directGroups(u))).exceptionally(error -> {
                LOG.warn("Cannot load team member {} for rank sync", id, error);
                return -1;
            }));
        }
        if (levels.isEmpty()) return;
        CompletableFuture.allOf(levels.values().toArray(CompletableFuture[]::new)).thenRunAsync(() -> {
            if (GameplayEvents.ranks != this || server.getPlayerList().getPlayer(player.getUUID()) != player) return;
            Team current = party(player);
            if (current == null || !teamId.equals(current.getId())) return;
            var members = current.getMembers();
            int highest = levels.entrySet().stream().filter(e -> members.contains(e.getKey()))
                    .mapToInt(e -> e.getValue().getNow(-1)).max().orElse(-1);
            if (highest >= 0) advance(player, highest, false);
        }, server).exceptionally(error -> {
            LOG.error("Cannot apply team progression for {}", player.getUUID(), error);
            return null;
        });
    }

    private static Set<String> directGroups(User user) {
        Set<String> groups = new HashSet<>();
        for (var node : user.getNodes(NodeType.INHERITANCE))
            if (node.getValue() && !node.hasExpired()) groups.add(node.getGroupName());
        return groups;
    }

    private void advance(ServerPlayer player, int requested, boolean fromQuest) {
        try {
            var lp = LuckPermsProvider.get();
            User user = lp.getPlayerAdapter(ServerPlayer.class).getUser(player);
            var groups = directGroups(user);
            int before = config.highestEra(groups);
            int target = Math.max(before, requested);
            boolean changed = false;
            for (int i = 0; i <= target; i++) {
                String group = config.eras().get(i).group();
                if (groups.contains(group)) continue;
                if (lp.getGroupManager().getGroup(group) == null) {
                    LOG.error("Missing LP progression group {}", group);
                    continue;
                }
                if (user.data().add(InheritanceNode.builder(group).build()).wasSuccessful()) changed = true;
            }
            if (changed) lp.getUserManager().saveUser(user).exceptionally(error -> {
                LOG.error("Cannot save LP progression for {}", player.getUUID(), error);
                return null;
            });
            reconcile(player);
            if (fromQuest && requested > before && config.highestEra(directGroups(user)) == requested)
                announce(player, config.eras().get(requested).title());
        } catch (RuntimeException | LinkageError error) {
            LOG.error("Could not advance {} to era {}", player.getUUID(), requested, error);
        }
    }

    private void announce(ServerPlayer player, String title) {
        String name = player.getGameProfile().getName();
        server.getPlayerList().broadcastSystemMessage(Component.literal(
                "§6Поздравляем §e" + name + "§6 с переходом в эпоху §b" + title + "§6!"), false);
        if (!CointCoreGTO.announceDiscord(server, "Поздравляем " + name + " с переходом в эпоху " + title + "!"))
            LOG.warn("Could not enqueue Discord era announcement for {}", player.getUUID());
    }

    // LP can still expose a just-expired ancestor until its next scheduled cleanup.
    private GameplayConfig.Donor donor(User user, QueryOptions query) {
        Map<String, Group> allowed = new HashMap<>();
        for (Group group : user.getInheritedGroups(query)) allowed.put(group.getName(), group);
        var queue = new ArrayDeque<PermissionHolder>();
        Set<String> active = new HashSet<>();
        queue.add(user);
        while (!queue.isEmpty()) {
            for (var node : queue.remove().getNodes(NodeType.INHERITANCE)) {
                if (!node.getValue() || node.hasExpired() || !query.satisfies(node.getContexts())) continue;
                var group = allowed.get(node.getGroupName());
                if (group != null && active.add(group.getName())) queue.add(group);
            }
        }
        return config.highestDonor(active);
    }

    private void reconcile(ServerPlayer player) {
        if (ftb == null) return;
        UUID id = player.getUUID();
        try {
            var adapter = LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class);
            var user = adapter.getUser(player);
            var tier = donor(user, adapter.getQueryOptions(player));
            var groups = directGroups(user);
            int era = config.highestEra(groups);
            var next = new Bonuses(era, config.homes(era, tier, groups.contains("admin")), tier);
            String name = tier == null ? null : tier.group();
            if (!next.equals(applied.get(id))) {
                applied.remove(id);
                ftb.donor(player, null);
                ftb.progression(player, next.era(), next.homes());
                setExtra(player, "extra_claim_chunks", tier == null ? 0 : tier.claimed());
                setExtra(player, "extra_force_load_chunks", tier == null ? 0 : tier.forceLoaded());
                // Retry a missing donor definition without issuing both chunk commands every five seconds.
                applied.put(id, next);
            }
            ftb.donor(player, name);
            DonorPrivileges.observe(player, name);
            warnings.remove(id);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            revoke(player);
            String message = error.toString();
            if (!message.equals(warnings.put(id, message))) LOG.warn("Cannot sync bonuses for {}", id, error);
        }
    }

    private void revoke(ServerPlayer player) {
        if (ftb == null) return;
        try {
            ftb.donor(player, null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (!warnings.containsKey(player.getUUID())) LOG.warn("Cannot revoke donor ranks for {}", player.getUUID(), error);
        }
    }

    // The FTB admin command updates personal data, recalculates party limits and sends the client packet.
    private void setExtra(ServerPlayer player, String key, int value) {
        var source = server.createCommandSourceStack().withEntity(player).withSuppressedOutput();
        int result = server.getCommands().performPrefixedCommand(source, "ftbchunks admin " + key + " @s set " + value);
        if (result <= 0) throw new IllegalStateException("FTB Chunks rejected " + key + " for " + player.getUUID());
    }
}
