package Crazer.cubeofinterest.cointcoregto;

import com.mojang.authlib.GameProfile;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.matcher.NodeMatcher;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.StoredUserEntry;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Publishes server-wide LuckPerms grants without loading every player record. */
final class HubExpertAccess {
    static final String PASS = "cointcoregto.expert.pass";
    static final String ADMIN = "cointcoregto.expert.admin";
    private static final String EVENTS = "group.events";
    private static final String MONTH_PASS = "group.gto_expert_pass_month";
    private static final String SEASON_PASS_PREFIX = "group.gto_expert_pass_s";

    private HubExpertAccess() {}

    static Set<UUID> operators(ServerOpList operatorList) throws IllegalAccessException {
        var userField = ObfuscationReflectionHelper.findField(StoredUserEntry.class, "f_11369_");
        Set<UUID> operators = new HashSet<>();
        for (var entry : operatorList.getEntries()) {
            if (entry.getLevel() >= 3 && userField.get(entry) instanceof GameProfile profile && profile.getId() != null) {
                operators.add(profile.getId());
            }
        }
        return operators;
    }

    static CompletableFuture<Map<UUID, HubStore.ExpertGrant>> collect(Set<UUID> operators, List<String> adminGroups,
                                                                     int season) {
        var luckPerms = LuckPermsProvider.get();
        var global = luckPerms.getContextManager().getStaticQueryOptions();
        Set<String> allowedGroups = new HashSet<>(adminGroups);
        allowedGroups.add("sg");
        Set<String> keys = new HashSet<>();
        allowedGroups.forEach(group -> keys.add("group." + group));
        keys.add(PASS);
        keys.add(ADMIN);
        for (Group group : luckPerms.getGroupManager().getLoadedGroups()) {
            var permissions = group.getCachedData().getPermissionData(global);
            if (permissions.checkPermission(PASS).asBoolean() || permissions.checkPermission(ADMIN).asBoolean()
                    || group.getInheritedGroups(global).stream().anyMatch(parent -> allowedGroups.contains(parent.getName()))) {
                keys.add("group." + group.getName());
            }
        }
        keys.removeIf(key -> key.startsWith(SEASON_PASS_PREFIX));
        Set<String> shopPasses = season == 0 ? Set.of(MONTH_PASS) : Set.of(MONTH_PASS, SEASON_PASS_PREFIX + season);
        keys.addAll(shopPasses);
        // Only direct membership on the authority carries building rights.
        keys.add(EVENTS);
        Map<String, CompletableFuture<Map<UUID, Collection<Node>>>> searches = new HashMap<>();
        keys.forEach(key -> searches.put(key, luckPerms.getUserManager().searchAll(NodeMatcher.key(key))));
        return CompletableFuture.allOf(searches.values().toArray(CompletableFuture[]::new)).thenApply(unused -> {
            Map<UUID, HubStore.ExpertGrant> allowed = new HashMap<>();
            operators.forEach(uuid -> allowed.put(uuid, new HubStore.ExpertGrant(Long.MAX_VALUE, 0)));
            searches.forEach((key, search) -> search.join().forEach((uuid, nodes) -> {
                for (Node node : nodes) {
                    if (!node.getValue() || node.hasExpired() || !node.getContexts().isSatisfiedBy(global.context())) continue;
                    long expires = node.hasExpiry() ? node.getExpiry().toEpochMilli() : Long.MAX_VALUE;
                    long reservedUntil = shopPasses.contains(key) ? expires : 0;
                    long eventsUntil = EVENTS.equals(key) ? expires : 0;
                    allowed.merge(uuid, new HubStore.ExpertGrant(expires, reservedUntil, eventsUntil), HubStore.ExpertGrant::merge);
                }
            }));
            return Map.copyOf(allowed);
        });
    }
}
