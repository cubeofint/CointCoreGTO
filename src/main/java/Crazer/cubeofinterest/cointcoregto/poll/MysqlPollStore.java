package Crazer.cubeofinterest.cointcoregto.poll;

import Crazer.cubeofinterest.cointcoregto.ClusterConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

final class MysqlPollStore implements PollStore {
    private static final String NOW = "CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED)";
    private static final String FROM_LATEST = " FROM coint_polls p JOIN coint_poll_state s ON p.id = s.latest_id WHERE s.slot = 1";
    private static final String SELECT = "SELECT p.definition, p.tier, p.ends_ms - " + NOW;
    private static final String ORDER = " LEFT JOIN coint_poll_order o ON p.id = o.poll_id";
    private final ClusterConfig config;
    private boolean initialized;

    MysqlPollStore(ClusterConfig config) {
        this.config = config;
    }

    private Connection open() throws SQLException {
        if (!initialized) {
            try {
                try {
                    Class.forName("crazer.cubeofinterest.cointcoregto.shadow.mysql.cj.jdbc.Driver");
                } catch (ClassNotFoundException ignored) {
                    Class.forName("com.mysql.cj.jdbc.Driver");
                }
            } catch (ClassNotFoundException error) {
                throw new SQLException("MySQL driver not found", error);
            }
        }
        Properties properties = new Properties();
        properties.setProperty("user", config.username());
        properties.setProperty("password", config.password());
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "10000");
        Connection connection = DriverManager.getConnection(config.jdbcUrl(), properties);
        try {
            try (Statement s = connection.createStatement()) {
                s.execute("SET SESSION time_zone = '+00:00'");
                if (!initialized) {
                    s.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_polls (
                                id VARCHAR(48) NOT NULL PRIMARY KEY,
                                tier VARCHAR(64) NOT NULL,
                                definition TEXT NOT NULL,
                                ends_ms BIGINT NOT NULL
                            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                            """);
                    s.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_poll_votes (
                                poll_id VARCHAR(48) NOT NULL,
                                voter CHAR(36) NOT NULL,
                                choice TINYINT NOT NULL,
                                PRIMARY KEY (poll_id, voter),
                                FOREIGN KEY (poll_id) REFERENCES coint_polls(id)
                            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                            """);
                    s.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_poll_state (
                                slot TINYINT NOT NULL PRIMARY KEY,
                                latest_id VARCHAR(48) NOT NULL
                            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                            """);
                    s.executeUpdate("INSERT INTO coint_poll_state (slot, latest_id) VALUES (1, '') "
                            + "ON DUPLICATE KEY UPDATE slot = slot");
                    // Keep the existing tables and votes intact. A legacy active poll has no order row
                    // and sorts before polls created by this version.
                    s.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_poll_order (
                                order_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                                poll_id VARCHAR(48) NOT NULL UNIQUE,
                                FOREIGN KEY (poll_id) REFERENCES coint_polls(id)
                            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                            """);
                    initialized = true;
                }
            }
            return connection;
        } catch (SQLException error) {
            try { connection.close(); } catch (SQLException closing) { error.addSuppressed(closing); }
            throw error;
        }
    }

    @Override
    public Start start(PollDefinition definition, String tier, long durationMillis) throws SQLException {
        if (durationMillis <= 0) throw new IllegalArgumentException("Invalid poll duration");
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try {
                // All nodes serialize poll creation on this one row, including when there are no polls yet.
                lock(c);
                if (find(c, definition.id()) != null) {
                    c.rollback();
                    return Start.ID_USED;
                }
                try (Statement s = c.createStatement();
                     ResultSet r = s.executeQuery("SELECT COUNT(*) FROM coint_polls WHERE ends_ms > " + NOW)) {
                    if (!r.next()) throw new SQLException("Missing active poll count");
                    if (r.getInt(1) >= MAX_ACTIVE) {
                        c.rollback();
                        return Start.ACTIVE_LIMIT;
                    }
                }
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO coint_polls (id, tier, definition, ends_ms) VALUES (?, ?, ?, " + NOW + " + ?)")) {
                    p.setString(1, definition.id());
                    p.setString(2, tier);
                    p.setString(3, definition.toJson());
                    p.setLong(4, durationMillis);
                    p.executeUpdate();
                }
                try (PreparedStatement p = c.prepareStatement("INSERT INTO coint_poll_order (poll_id) VALUES (?)")) {
                    p.setString(1, definition.id());
                    p.executeUpdate();
                }
                try (PreparedStatement p = c.prepareStatement("UPDATE coint_poll_state SET latest_id = ? WHERE slot = 1")) {
                    p.setString(1, definition.id());
                    p.executeUpdate();
                }
                c.commit();
                return Start.STARTED;
            } catch (SQLException | RuntimeException error) {
                try { c.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
        }
    }

    @Override
    public boolean stop(String id) throws SQLException {
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try {
                lock(c);
                String target = id;
                if (target == null) {
                    try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                            "SELECT p.id FROM coint_polls p" + ORDER + " WHERE p.ends_ms > " + NOW
                                    + " ORDER BY COALESCE(o.order_id, 0) DESC, p.id DESC LIMIT 1")) {
                        if (r.next()) target = r.getString(1);
                    }
                }
                boolean stopped = false;
                if (target != null) {
                    try (PreparedStatement p = c.prepareStatement(
                            "UPDATE coint_polls SET ends_ms = " + NOW + " WHERE id = ? AND ends_ms > " + NOW)) {
                        p.setString(1, target);
                        stopped = p.executeUpdate() > 0;
                    }
                }
                c.commit();
                return stopped;
            } catch (SQLException | RuntimeException error) {
                try { c.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
        }
    }

    @Override
    public List<Snapshot> snapshot(Set<UUID> online) throws SQLException {
        try (Connection c = open()) {
            List<Poll> polls = new ArrayList<>();
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                    SELECT + " FROM coint_polls p" + ORDER + " WHERE p.ends_ms > " + NOW
                            + " ORDER BY COALESCE(o.order_id, 0), p.id")) {
                while (r.next()) polls.add(new Poll(PollDefinition.parse(r.getString(1)), r.getString(2), r.getLong(3)));
            }
            if (polls.isEmpty()) return List.of();
            Map<String, Set<UUID>> votes = new HashMap<>();
            for (Poll poll : polls) votes.put(poll.definition().id(), new HashSet<>());
            if (!online.isEmpty()) {
                String pollSlots = String.join(",", Collections.nCopies(polls.size(), "?"));
                String voterSlots = String.join(",", Collections.nCopies(online.size(), "?"));
                try (PreparedStatement p = c.prepareStatement("SELECT poll_id, voter FROM coint_poll_votes "
                        + "WHERE poll_id IN (" + pollSlots + ") AND voter IN (" + voterSlots + ")")) {
                    int i = 1;
                    for (Poll poll : polls) p.setString(i++, poll.definition().id());
                    for (UUID voter : online) p.setString(i++, voter.toString());
                    try (ResultSet r = p.executeQuery()) {
                        while (r.next()) votes.get(r.getString(1)).add(UUID.fromString(r.getString(2)));
                    }
                }
            }
            List<Snapshot> result = new ArrayList<>();
            for (Poll poll : polls) result.add(new Snapshot(poll, Set.copyOf(votes.get(poll.definition().id()))));
            return List.copyOf(result);
        }
    }

    @Override
    public boolean vote(String id, UUID player, int choice) throws SQLException {
        try (Connection c = open()) {
            Poll poll = find(c, id);
            if (poll == null || choice < 0 || choice >= poll.definition().answers().size()) return false;
            // Deadline and active-poll checks share the insert. Retries never overwrite the first answer.
            try (PreparedStatement p = c.prepareStatement(
                    "INSERT INTO coint_poll_votes (poll_id, voter, choice) SELECT p.id, ?, ? FROM coint_polls p"
                            + " WHERE p.id = ? AND p.ends_ms > " + NOW
                            + " ON DUPLICATE KEY UPDATE choice = coint_poll_votes.choice")) {
                p.setString(1, player.toString());
                p.setInt(2, choice);
                p.setString(3, id);
                p.executeUpdate();
            }
            try (PreparedStatement p = c.prepareStatement("SELECT 1 FROM coint_poll_votes WHERE poll_id = ? AND voter = ?")) {
                p.setString(1, id);
                p.setString(2, player.toString());
                try (ResultSet r = p.executeQuery()) { return r.next(); }
            }
        }
    }

    @Override
    public Results results(String id) throws SQLException {
        try (Connection c = open()) {
            Poll poll = find(c, id);
            if (poll == null) return null;
            long[] counts = new long[poll.definition().answers().size()];
            try (PreparedStatement p = c.prepareStatement("SELECT choice, COUNT(*) FROM coint_poll_votes WHERE poll_id = ? GROUP BY choice")) {
                p.setString(1, poll.definition().id());
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        int choice = r.getInt(1);
                        if (choice < 0 || choice >= counts.length) throw new SQLException("Invalid recorded poll vote");
                        counts[choice] = r.getLong(2);
                    }
                }
            }
            return new Results(poll, counts);
        }
    }

    private static Poll find(Connection c, String id) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(SELECT
                + (id == null ? FROM_LATEST : " FROM coint_polls p WHERE p.id = ?"))) {
            if (id != null) p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? new Poll(PollDefinition.parse(r.getString(1)), r.getString(2), r.getLong(3)) : null;
            }
        }
    }

    private static void lock(Connection c) throws SQLException {
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT latest_id FROM coint_poll_state WHERE slot = 1 FOR UPDATE")) {
            if (!r.next()) throw new SQLException("Missing poll metadata");
        }
    }
}
