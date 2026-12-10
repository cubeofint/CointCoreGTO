package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.HistoryKind;
import Crazer.cubeofinterest.cointcoregto.HubTeamHistoryStore.Change;
import Crazer.cubeofinterest.cointcoregto.HubTeamHistoryStore.Roster;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Hooks are registered only in the full mod on servers running FTB Teams. */
final class HubTeamHistory {
    private static boolean registered;

    private HubTeamHistory() {}

    static void start(MinecraftServer server) {
        if (!registered) {
            TeamEvent.CREATED.register(event -> {
                if (event.getTeam().isPartyTeam())
                    change(List.of(new Change(roster(event.getTeam()), HistoryKind.CREATED, name(event.getCreator()))));
            });
            TeamEvent.DELETED.register(event -> {
                if (event.getTeam().isPartyTeam())
                    change(List.of(new Change(new Roster(event.getTeam().getId(), "", Set.of()), null, "")));
            });
            TeamEvent.PLAYER_CHANGED.register(event -> {
                var previous = event.getPreviousTeam().orElse(null);
                Team current = event.getTeam();
                if (previous != null && previous.getId().equals(current.getId())) return;
                String player = name(event.getPlayer());
                List<Change> changes = new ArrayList<>(2);
                if (previous != null && previous.isPartyTeam())
                    changes.add(new Change(rosterWithout(previous, event.getPlayerId()), HistoryKind.LEFT, player));
                if (current.isPartyTeam())
                    changes.add(new Change(roster(current), HistoryKind.JOINED, player));
                change(changes);
            });
            TeamEvent.OWNERSHIP_TRANSFERRED.register(event -> {
                var profile = event.getToProfile();
                if (event.getTeam().isPartyTeam())
                    change(List.of(new Change(roster(event.getTeam()), HistoryKind.OWNER,
                            profile == null ? "" : shorten(profile.getName()))));
            });
            TeamEvent.PROPERTIES_CHANGED.register(event -> {
                if (event.getTeam().isPartyTeam())
                    change(List.of(new Change(roster(event.getTeam()), HistoryKind.SETTINGS, "")));
            });
            TeamEvent.PLAYER_LOGGED_IN.register(event -> {
                if (event.getTeam().isPartyTeam())
                    change(List.of(new Change(roster(event.getTeam()), null, "")));
            });
            registered = true;
        }
        var api = FTBTeamsAPI.api();
        if (!api.isManagerLoaded() || api.getManager().getServer() != server) return;
        HubService.saveHistory(server, api.getManager().getTeams().stream()
                .filter(Team::isPartyTeam).filter(Team::isValid)
                .map(team -> new Change(roster(team), null, "")).toList(), true);
    }

    private static void change(List<Change> changes) {
        if (!changes.isEmpty() && FTBTeamsAPI.api().isManagerLoaded()) {
            HubService.saveHistory(FTBTeamsAPI.api().getManager().getServer(), changes, false);
        }
    }

    private static Roster roster(Team team) {
        return new Roster(team.getId(), shorten(team.getName().getString()), Set.copyOf(team.getMembers()));
    }

    private static Roster rosterWithout(Team team, UUID removed) {
        Roster roster = roster(team);
        var members = new HashSet<>(roster.members());
        members.remove(removed);
        return new Roster(roster.id(), roster.name(), Set.copyOf(members));
    }

    private static String name(ServerPlayer player) {
        return player == null ? "" : shorten(player.getGameProfile().getName());
    }

    private static String shorten(String text) {
        String firstLine = text.lines().findFirst().orElse("").strip();
        return firstLine.length() < 96 ? firstLine : firstLine.substring(0, 94) + "…";
    }
}
