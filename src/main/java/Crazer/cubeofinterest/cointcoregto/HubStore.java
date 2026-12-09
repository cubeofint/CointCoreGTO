package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.Phase;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** The lobby tracks routes and heartbeats independently of gameplay transfers. */
final class HubStore {
    static final int MAX_NODES = 64;
    private static final int LEASE_MS = 20_000;
    private static final String NOW = "CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED)";
    private static final String SELECT_NODE = "SELECT node_id, display_name, address, players, "
            + "CASE WHEN seen_ms <= " + NOW + " - " + LEASE_MS + " THEN 'OFFLINE' ELSE phase END "
            + "FROM coint_gto_hub_nodes WHERE hub_id = ?";

    record Node(String id, String name, String address, int players, Phase phase) {}
    record Home(String node, boolean waiting) {}
    record View(List<Node> nodes, Map<UUID, Home> homes) {}

    static final class Unavailable extends Exception {
        Unavailable(String text) {
            super(text);
        }
    }

    private final ClusterConfig cluster;
    private final HubConfig.Settings settings;
    private final String instance = UUID.randomUUID().toString();
    private boolean initialized;

    HubStore(ClusterConfig cluster, HubConfig.Settings settings) {
        this.cluster = cluster;
        this.settings = settings;
    }

    private Connection open() throws SQLException {
        ClusterDatabase.ensureDriverLoaded();
        Properties credentials = new Properties();
        credentials.setProperty("user", cluster.username());
        credentials.setProperty("password", cluster.password());
        credentials.setProperty("connectTimeout", "4000");
        credentials.setProperty("socketTimeout", "6000");
        Connection connection = DriverManager.getConnection(cluster.jdbcUrl(), credentials);
        if (initialized) return connection;
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_nodes (
                        hub_id VARCHAR(64) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        display_name VARCHAR(64) NOT NULL,
                        address VARCHAR(255) NOT NULL,
                        instance_id CHAR(36) NOT NULL,
                        phase VARCHAR(12) NOT NULL,
                        players INT NOT NULL,
                        seen_ms BIGINT NOT NULL,
                        PRIMARY KEY (hub_id, node_id)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_homes (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        waiting TINYINT NOT NULL,
                        PRIMARY KEY (hub_id, player_uuid)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            initialized = true;
            return connection;
        } catch (SQLException failure) {
            try { connection.close(); } catch (SQLException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    void heartbeat(Phase phase, int players) throws SQLException {
        try (Connection connection = open()) {
            heartbeat(connection, phase, players);
        }
    }

    private void heartbeat(Connection connection, Phase phase, int players) throws SQLException {
        // A live process keeps its node ID until it stops or its heartbeat expires.
        try (PreparedStatement update = connection.prepareStatement("""
                UPDATE coint_gto_hub_nodes SET display_name = ?, address = ?, instance_id = ?, phase = ?,
                    players = ?, seen_ms = GREATEST(seen_ms + 1, %s)
                WHERE hub_id = ? AND node_id = ?
                    AND (instance_id = ? OR phase = 'OFFLINE' OR seen_ms <= %s - %d)
                """.formatted(NOW, NOW, LEASE_MS))) {
            update.setString(1, settings.name());
            update.setString(2, settings.address());
            update.setString(3, instance);
            update.setString(4, phase.name());
            update.setInt(5, players);
            update.setString(6, settings.hub());
            update.setString(7, settings.node());
            update.setString(8, instance);
            if (update.executeUpdate() > 0) return;
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT IGNORE INTO coint_gto_hub_nodes
                    (hub_id, node_id, display_name, address, instance_id, phase, players, seen_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, %s)
                """.formatted(NOW))) {
            insert.setString(1, settings.hub());
            insert.setString(2, settings.node());
            insert.setString(3, settings.name());
            insert.setString(4, settings.address());
            insert.setString(5, instance);
            insert.setString(6, phase.name());
            insert.setInt(7, players);
            if (insert.executeUpdate() == 0) throw new SQLException("Another running server is using node ID " + settings.node());
        }
    }

    private void requireLease(Connection connection) throws SQLException, Unavailable {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT 1 FROM coint_gto_hub_nodes
                WHERE hub_id = ? AND node_id = ? AND instance_id = ?
                    AND phase <> 'OFFLINE' AND seen_ms > %s - %d
                """.formatted(NOW, LEASE_MS))) {
            query.setString(1, settings.hub());
            query.setString(2, settings.node());
            query.setString(3, instance);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) throw new Unavailable("Переход временно недоступен. Попробуйте ещё раз.");
            }
        }
    }

    void offline() throws SQLException {
        if (!initialized) return;
        try (Connection connection = open(); PreparedStatement update = connection.prepareStatement("""
                UPDATE coint_gto_hub_nodes SET phase = 'OFFLINE', players = 0
                WHERE hub_id = ? AND node_id = ? AND instance_id = ?
                """)) {
            update.setString(1, settings.hub());
            update.setString(2, settings.node());
            update.setString(3, instance);
            update.executeUpdate();
        }
    }

    View view(Set<UUID> players) throws SQLException {
        try (Connection connection = open()) {
            Map<UUID, Home> homes = homes(connection, players);
            List<Node> nodes = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(SELECT_NODE + " ORDER BY node_id LIMIT " + MAX_NODES)) {
                statement.setString(1, settings.hub());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) nodes.add(readNode(result));
                }
            }
            return new View(List.copyOf(nodes), homes);
        }
    }

    Node toHub(Set<UUID> players, boolean restart, int population) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            // Going to the lobby is allowed during a restart even if the gameplay cluster is disabled.
            if (restart) heartbeat(connection, Phase.RESTARTING, population);
            else requireLease(connection);
            Node target = find(connection, settings.hub());
            if (target == null || target.phase() != Phase.ONLINE) throw new Unavailable("Хаб сейчас недоступен.");
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO coint_gto_hub_homes (hub_id, player_uuid, node_id, waiting) VALUES (?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE node_id = VALUES(node_id), waiting = VALUES(waiting)
                        """)) {
                    for (UUID player : players) {
                        insert.setString(1, settings.hub());
                        insert.setString(2, player.toString());
                        insert.setString(3, settings.node());
                        insert.setBoolean(4, restart);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                connection.commit();
            } catch (SQLException failure) {
                try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
            return target;
        }
    }

    Node fromHub(UUID player, String requested) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            requireLease(connection);
            String id = requestedGameDestination(settings, homes(connection, Set.of(player)).get(player), requested);
            Node target = find(connection, id);
            if (target == null || target.phase() != Phase.ONLINE)
                throw new Unavailable("Сервер " + id + " сейчас недоступен. Можно подождать на хабе.");
            return target;
        }
    }

    static String gameDestination(HubConfig.Settings settings, Home home) {
        String id = home == null ? settings.defaultGame() : home.node();
        return settings.hub().equals(id) ? "" : id;
    }

    static String requestedGameDestination(HubConfig.Settings settings, Home home, String requested) throws Unavailable {
        String id = gameDestination(settings, home);
        if (id.isEmpty()) throw new Unavailable("Игровой сервер для первого входа ещё не настроен.");
        if (!"home".equals(requested) && !id.equals(requested))
            throw new Unavailable("Ваш игровой сервер — " + id + ". Используйте /cointserver home.");
        return id;
    }

    void arrived(UUID player) throws SQLException {
        try (Connection connection = open(); PreparedStatement update = connection.prepareStatement("""
                UPDATE coint_gto_hub_homes SET waiting = 0 WHERE hub_id = ? AND player_uuid = ? AND node_id = ? AND waiting = 1
                """)) {
            update.setString(1, settings.hub());
            update.setString(2, player.toString());
            update.setString(3, settings.node());
            update.executeUpdate();
        }
    }

    private Node find(Connection connection, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_NODE + " AND node_id = ?")) {
            statement.setString(1, settings.hub());
            statement.setString(2, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? readNode(result) : null;
            }
        }
    }

    private static Node readNode(ResultSet result) throws SQLException {
        return new Node(result.getString(1), result.getString(2), result.getString(3), result.getInt(4),
                Phase.valueOf(result.getString(5)));
    }

    private Map<UUID, Home> homes(Connection connection, Set<UUID> players) throws SQLException {
        if (players.isEmpty()) return Map.of();
        String slots = String.join(",", Collections.nCopies(players.size(), "?"));
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT player_uuid, node_id, waiting FROM coint_gto_hub_homes WHERE hub_id = ? AND player_uuid IN (" + slots + ")")) {
            statement.setString(1, settings.hub());
            int position = 2;
            for (UUID player : players) statement.setString(position++, player.toString());
            try (ResultSet result = statement.executeQuery()) {
                Map<UUID, Home> homes = new HashMap<>();
                while (result.next()) homes.put(UUID.fromString(result.getString(1)), new Home(result.getString(2), result.getBoolean(3)));
                return Map.copyOf(homes);
            }
        }
    }
}
