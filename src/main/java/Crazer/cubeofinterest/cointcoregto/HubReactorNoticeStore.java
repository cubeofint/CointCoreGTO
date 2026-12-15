package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

/** One expiring row per hub. Only the lobby writes, never inside a delivery transaction. */
final class HubReactorNoticeStore {
    private final String hub;
    private boolean ready;

    HubReactorNoticeStore(String hub) { this.hub = hub; }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (var s = db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_reactor_notice (
                        hub_id VARCHAR(64) PRIMARY KEY, run_id CHAR(36) NOT NULL,
                        center_pos BIGINT NOT NULL, shift_ms BIGINT NOT NULL,
                        phase VARCHAR(16) NOT NULL, expires_ms BIGINT NOT NULL
                    ) ENGINE=InnoDB
                    """);
        }
        ready = true;
    }

    void publish(Connection db, HubReactorNotice notice) throws SQLException {
        initialize(db);
        if (notice == null) {
            try (var p = db.prepareStatement("DELETE FROM coint_gto_reactor_notice WHERE hub_id=?")) {
                p.setString(1, hub);
                p.executeUpdate();
            }
            return;
        }
        try (var p = db.prepareStatement("""
                INSERT INTO coint_gto_reactor_notice (hub_id,run_id,center_pos,shift_ms,phase,expires_ms)
                VALUES (?,?,?,?,?,?) ON DUPLICATE KEY UPDATE run_id=VALUES(run_id),
                center_pos=VALUES(center_pos), shift_ms=VALUES(shift_ms), phase=VALUES(phase),
                expires_ms=VALUES(expires_ms)
                """)) {
            p.setString(1, hub);
            p.setString(2, notice.run().toString());
            p.setLong(3, notice.center());
            p.setLong(4, notice.shift());
            p.setString(5, notice.phase().name());
            p.setLong(6, notice.expires());
            p.executeUpdate();
        }
    }

    HubReactorNotice read(Connection db, UUID run) throws SQLException {
        initialize(db);
        try (var p = db.prepareStatement("""
                SELECT center_pos,shift_ms,phase,expires_ms FROM coint_gto_reactor_notice
                WHERE hub_id=? AND run_id=? AND expires_ms>?
                """)) {
            p.setString(1, hub);
            p.setString(2, run.toString());
            p.setLong(3, System.currentTimeMillis());
            try (var r = p.executeQuery()) {
                if (!r.next()) return null;
                HubReactorNotice.Phase phase;
                try { phase = HubReactorNotice.Phase.valueOf(r.getString(3)); }
                catch (IllegalArgumentException unknown) { return null; }
                return new HubReactorNotice(run,r.getLong(1),r.getLong(2),phase,r.getLong(4));
            }
        }
    }
}
