package Crazer.cubeofinterest.cointcoregto.poll;

import Crazer.cubeofinterest.cointcoregto.currency.CurrencyConfig;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class PollEligibility {
    private PollEligibility() {}

    static List<String> tiers() {
        return CurrencyConfig.exchangerTierOrder();
    }

    static boolean available() {
        try {
            LuckPermsProvider.get();
            return true;
        } catch (IllegalStateException | LinkageError unavailable) {
            return false;
        }
    }

    static boolean eligible(ServerPlayer player, String minimum) {
        if ("all".equals(minimum)) return true;
        int required = tiers().indexOf(minimum);
        if (required < 0) return false;
        try {
            LuckPerms api = LuckPermsProvider.get();
            User user = api.getUserManager().getUser(player.getUUID());
            if (user == null) return false;
            var options = api.getContextManager().getQueryOptions(user)
                    .orElse(api.getContextManager().getStaticQueryOptions());
            var permissions = user.getCachedData().getPermissionData(options);
            Set<String> groups = new HashSet<>();
            if (CurrencyConfig.exchangerMatchPrimaryGroup()) {
                groups.add(user.getPrimaryGroup().toLowerCase(Locale.ROOT));
                user.getInheritedGroups(options).forEach(group -> groups.add(group.getName().toLowerCase(Locale.ROOT)));
            }
            var aliases = CurrencyConfig.exchangerTierGroupAliases();
            String prefix = CurrencyConfig.exchangerTierPermissionPrefix();
            List<String> tiers = tiers();
            for (int i = required; i < tiers.size(); i++) {
                String tier = tiers.get(i);
                if (!prefix.isEmpty() && permissions.checkPermission(prefix + tier).asBoolean()
                        || groups.contains(tier)
                        || aliases.getOrDefault(tier, List.of()).stream().anyMatch(groups::contains)) return true;
            }
        } catch (IllegalStateException | LinkageError unavailable) {
            // A missing permissions provider must not turn every OP into an endgame voter.
        }
        return false;
    }
}
