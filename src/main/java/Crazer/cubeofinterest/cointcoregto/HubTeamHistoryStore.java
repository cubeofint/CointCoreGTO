package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.HistoryEvent;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.HistoryKind;
import Crazer.cubeofinterest.cointcoregto.HubNetwork.HistoryPage;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class HubTeamHistoryStore {
    record Roster(UUID id, String name, Set<UUID> members) {}
    record Change(Roster roster, HistoryKind kind, String detail) {}

    private HubTeamHistoryStore() {}

    static void initialize(Statement statement) throws SQLException {
        statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS coint_gto_team_members (
                    hub_id VARCHAR(64) NOT NULL,
                    node_id VARCHAR(64) NOT NULL,
                    team_id CHAR(36) NOT NULL,
                    player_uuid CHAR(36) NOT NULL,
                    team_name VARCHAR(96) NOT NULL,
                    PRIMARY KEY (hub_id, node_id, player_uuid),
                    INDEX coint_gto_team_roster (hub_id, node_id, team_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS coint_gto_team_events (
                    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
                    hub_id VARCHAR(64) NOT NULL,
                    node_id VARCHAR(64) NOT NULL,
                    team_id CHAR(36) NOT NULL,
                    time_ms BIGINT NOT NULL,
                    kind VARCHAR(16) NOT NULL,
                    detail VARCHAR(96) NOT NULL,
                    PRIMARY KEY (id),
                    INDEX coint_gto_team_timeline (hub_id, node_id, team_id, id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
    }

    static void save(Connection connection, HubConfig.Settings settings, List<Change> changes, boolean initial) throws SQLException {
        connection.setAutoCommit(false);
        try (var remove = connection.prepareStatement("DELETE FROM coint_gto_team_members WHERE hub_id = ? AND node_id = ? AND team_id = ?");
             var insert = connection.prepareStatement("""
                     INSERT INTO coint_gto_team_members (hub_id, node_id, team_id, player_uuid, team_name) VALUES (?, ?, ?, ?, ?)
                     ON DUPLICATE KEY UPDATE team_id = VALUES(team_id), team_name = VALUES(team_name)
                     """);
             var event = connection.prepareStatement("""
                     INSERT INTO coint_gto_team_events (hub_id, node_id, team_id, time_ms, kind, detail) VALUES (?, ?, ?, ?, ?, ?)
                     """)) {
            if (initial) {
                try (var reset = connection.prepareStatement("DELETE FROM coint_gto_team_members WHERE hub_id = ? AND node_id = ?")) {
                    reset.setString(1, settings.hub());
                    reset.setString(2, settings.node());
                    reset.executeUpdate();
                }
            }
            for (Change change : changes) {
                Roster roster = change.roster();
                String team = roster.id().toString();
                if (!initial) {
                    remove.setString(1, settings.hub());
                    remove.setString(2, settings.node());
                    remove.setString(3, team);
                    remove.executeUpdate();
                }
                for (UUID member : roster.members()) {
                    insert.setString(1, settings.hub());
                    insert.setString(2, settings.node());
                    insert.setString(3, team);
                    insert.setString(4, member.toString());
                    insert.setString(5, roster.name());
                    insert.addBatch();
                }
                insert.executeBatch();
                if (change.kind() == null) continue;
                event.setString(1, settings.hub());
                event.setString(2, settings.node());
                event.setString(3, team);
                event.setLong(4, System.currentTimeMillis());
                event.setString(5, change.kind().name());
                event.setString(6, change.detail());
                event.executeUpdate();
            }
            connection.commit();
        } catch (SQLException failure) {
            try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
            throw failure;
        }
    }

    static HistoryPage read(Connection connection, String hub, String node, UUID player, long before) throws SQLException {
        // The UUID comes from the authenticated player. A current membership is required for every page.
        try (var query = connection.prepareStatement("""
                SELECT m.team_name, e.id, e.time_ms, e.kind, e.detail
                FROM coint_gto_team_members m
                LEFT JOIN coint_gto_team_events e ON e.hub_id = m.hub_id AND e.node_id = m.node_id
                    AND e.team_id = m.team_id AND e.id < ?
                WHERE m.hub_id = ? AND m.node_id = ? AND m.player_uuid = ?
                ORDER BY e.id DESC LIMIT ?
                """)) {
            query.setLong(1, before == 0 ? Long.MAX_VALUE : before);
            query.setString(2, hub);
            query.setString(3, node);
            query.setString(4, player.toString());
            query.setInt(5, HubNetwork.HISTORY_PAGE_SIZE + 1);
            String team = "";
            List<HistoryEvent> events = new ArrayList<>();
            boolean more = false;
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    team = result.getString(1);
                    long id = result.getLong(2);
                    if (result.wasNull()) continue;
                    if (events.size() == HubNetwork.HISTORY_PAGE_SIZE) {
                        more = true;
                        break;
                    }
                    events.add(new HistoryEvent(id, result.getLong(3),
                            HistoryKind.valueOf(result.getString(4)), result.getString(5)));
                }
            }
            return new HistoryPage(team, more, List.copyOf(events), false);
        }
    }
}
