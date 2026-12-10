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

    static CompletableFuture<Map<UUID, Long>> collect(Set<UUID> operators, List<String> adminGroups) {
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
        List<CompletableFuture<Map<UUID, Collection<Node>>>> searches = keys.stream()
                .map(key -> luckPerms.getUserManager().searchAll(NodeMatcher.key(key))).toList();
        return CompletableFuture.allOf(searches.toArray(CompletableFuture[]::new)).thenApply(unused -> {
            Map<UUID, Long> allowed = new HashMap<>();
            operators.forEach(uuid -> allowed.put(uuid, Long.MAX_VALUE));
            for (var search : searches) {
                search.join().forEach((uuid, nodes) -> {
                    nodes.stream().filter(node -> node.getValue() && !node.hasExpired()
                            && node.getContexts().isSatisfiedBy(global.context())).forEach(node ->
                            allowed.merge(uuid, node.hasExpiry() ? node.getExpiry().toEpochMilli() : Long.MAX_VALUE, Math::max));
                });
            }
            return Map.copyOf(allowed);
        });
    }
}
