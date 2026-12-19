package Crazer.cubeofinterest.cointcoregto.cosmetic;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.MetaNode;
import net.luckperms.api.node.types.PrefixNode;
import net.luckperms.api.query.QueryOptions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

final class GtoQuestRanks {
    private static final String TRACK = "tiers";
    private static final String META_PREFIX = "cointcoregto.quest-prefix.";

    private GtoQuestRanks() {
    }

    static List<Rank> catalog(LuckPerms lp) {
        var track = lp.getTrackManager().getTrack(TRACK);
        if (track == null) return List.of();

        List<Rank> result = new ArrayList<>();
        List<String> groups = track.getGroups();
        for (int index = 0; index < groups.size(); index++) {
            Group group = lp.getGroupManager().getGroup(groups.get(index));
            if (group == null) continue;
            Rank rank = fromGroup(group, null, index);
            if (rank != null) result.add(rank);
        }
        return result;
    }

    static List<Rank> available(LuckPerms lp, User user, QueryOptions query) {
        var track = lp.getTrackManager().getTrack(TRACK);
        if (track == null) return List.of();
        List<String> groups = track.getGroups();

        List<Rank> result = new ArrayList<>();
        for (Group group : user.getInheritedGroups(query)) {
            int index = groups.indexOf(group.getName());
            if (index < 0) continue;
            Rank rank = fromGroup(group, query, index);
            if (rank != null) result.add(rank);
        }
        result.sort(Comparator.comparingInt(Rank::trackIndex));
        return result;
    }

    private static Rank fromGroup(Group group, QueryOptions query, int index) {
        return group.getNodes(NodeType.PREFIX).stream()
                .filter(node -> node.getValue() && !node.hasExpired() && !node.getMetaValue().isBlank())
                .filter(node -> query == null || query.satisfies(node.getContexts()))
                .max(Comparator.comparingInt(PrefixNode::getPriority))
                .map(node -> new Rank(group.getName(), node.getMetaValue(), node.getPriority(), index))
                .orElse(null);
    }

    static String metaKey(String mode) {
        return META_PREFIX + mode;
    }

    static String selected(User user, String mode, Collection<Rank> ranks) {
        String key = metaKey(mode);
        return user.getNodes(NodeType.META).stream()
                .filter(node -> node.getMetaKey().equals(key) && node.getValue() && !node.hasExpired())
                .map(MetaNode::getMetaValue)
                .filter(value -> ranks.stream().anyMatch(rank -> rank.group().equals(value)))
                .findFirst().orElse(null);
    }

    static void select(User user, String mode, String group) {
        String key = metaKey(mode);
        user.data().clear(node -> node instanceof MetaNode meta && meta.getMetaKey().equals(key));
        if (group != null) user.data().add(MetaNode.builder(key, group).build());
    }

    static String display(String fallback, String group, List<Rank> available) {
        if (group == null) return fallback;
        Rank chosen = available.stream().filter(rank -> rank.group().equals(group)).findFirst().orElse(null);
        if (chosen == null) return fallback;

        String label = color(chosen.prefix()).stripTrailing();
        // LP can compose multiple prefixes. Only replace the epoch label and preserve the rest.
        String previous = null;
        for (Rank rank : available) {
            String prefix = color(rank.prefix()).stripTrailing();
            if (fallback.contains(prefix) && (previous == null || prefix.length() > previous.length())) {
                previous = prefix;
            }
        }
        if (previous == null) return label + "§r " + fallback;
        int offset = fallback.indexOf(previous);
        return fallback.substring(0, offset) + label + fallback.substring(offset + previous.length());
    }

    private static String color(String prefix) {
        return prefix.replaceAll("(?i)&([0-9a-fk-orx])", "§$1");
    }

    record Rank(String group, String prefix, int priority, int trackIndex) {
    }
}
