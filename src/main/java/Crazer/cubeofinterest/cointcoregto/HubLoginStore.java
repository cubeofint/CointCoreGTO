package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** The primary key serializes admissions, including simultaneous logins on different JVMs. */
final class HubLoginStore {
    static final int LEASE_SECONDS = 120;

    record Key(UUID player, UUID token) {
        Key(UUID player) { this(player, UUID.randomUUID()); }
    }
    record Claim(boolean acquired, HubStore.ExpertGrant grant) {}

    private HubLoginStore() {}

    static void initialize(Statement statement) throws SQLException {
        statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS coint_gto_hub_sessions (
                    hub_id VARCHAR(64) NOT NULL,
                    player_uuid CHAR(36) NOT NULL,
                    token CHAR(36) NOT NULL,
                    node_id VARCHAR(64) NOT NULL,
                    expires_at TIMESTAMP(3) NOT NULL,
                    PRIMARY KEY (hub_id, player_uuid)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
    }

    /** Consume the one-use transfer ticket only in the transaction that wins the account. */
    static Claim acquire(Connection db, HubStore store, HubConfig.Settings settings, Key key)
            throws SQLException, HubStore.Unavailable {
        db.setAutoCommit(false);
        try {
            // The assignment order is intentional: test the old expiry before updating it.
            try (PreparedStatement sql = db.prepareStatement("""
                    INSERT INTO coint_gto_hub_sessions (hub_id, player_uuid, token, node_id, expires_at)
                    VALUES (?, ?, ?, ?, TIMESTAMPADD(SECOND, ?, NOW(3)))
                    ON DUPLICATE KEY UPDATE
                        token = IF(expires_at <= NOW(3), VALUES(token), token),
                        node_id = IF(expires_at <= NOW(3), VALUES(node_id), node_id),
                        expires_at = IF(expires_at <= NOW(3), VALUES(expires_at), expires_at)
                    """)) {
                bind(sql, settings.hub(), key);
                sql.setString(4, settings.node());
                sql.setInt(5, LEASE_SECONDS);
                sql.executeUpdate();
            }
            // JDBC affected-row counts vary with CLIENT_FOUND_ROWS. Check the actual owner instead.
            boolean owned;
            try (PreparedStatement sql = db.prepareStatement("""
                    SELECT 1 FROM coint_gto_hub_sessions
                    WHERE hub_id=? AND player_uuid=? AND token=? AND expires_at > NOW(3) FOR UPDATE
                    """)) {
                bind(sql, settings.hub(), key);
                try (var rows = sql.executeQuery()) { owned = rows.next(); }
            }
            HubStore.ExpertGrant grant = owned && !settings.lobby() ? store.checkAdmission(db, key.player()) : null;
            db.commit();
            db.setAutoCommit(true);
            return new Claim(owned, grant);
        } catch (SQLException | HubStore.Unavailable | RuntimeException failure) {
            db.rollback();
            db.setAutoCommit(true);
            throw failure;
        }
    }

    static boolean renew(Connection db, String hub, Key key) throws SQLException {
        try (PreparedStatement sql = db.prepareStatement("""
                UPDATE coint_gto_hub_sessions SET expires_at = TIMESTAMPADD(SECOND, %d, NOW(3))
                WHERE hub_id=? AND player_uuid=? AND token=? AND expires_at > NOW(3)
                """.formatted(LEASE_SECONDS))) {
            bind(sql, hub, key);
            return sql.executeUpdate() == 1;
        }
    }

    static void release(Connection db, String hub, Key key) throws SQLException {
        try (PreparedStatement sql = db.prepareStatement("""
                DELETE FROM coint_gto_hub_sessions WHERE hub_id=? AND player_uuid=? AND token=?
                """)) {
            bind(sql, hub, key);
            sql.executeUpdate();
        }
    }

    private static void bind(PreparedStatement sql, String hub, Key key) throws SQLException {
        sql.setString(1, hub);
        sql.setString(2, key.player().toString());
        sql.setString(3, key.token().toString());
    }
}
