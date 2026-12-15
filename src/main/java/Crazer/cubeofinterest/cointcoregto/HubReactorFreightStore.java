package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Short-lived hub feed. The permanent delivery ledger remains the authority for credit and retries. */
final class HubReactorFreightStore {
    record Arrival(long sequence, HubReactorChain project, int side, String player, String resource, int amount) {}

    private static final String CUTOFF = "CURRENT_TIMESTAMP(3) - INTERVAL 1 HOUR";
    private static final int PRUNE_BATCH = 2048;
    private long nextPrune = System.nanoTime();

    private boolean teams;

    void initialize(Connection db) throws SQLException {
        try (var s = db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_freight (
                        arrival_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                        run_id CHAR(36) CHARACTER SET ascii NOT NULL,
                        stage_key VARCHAR(32) CHARACTER SET ascii NOT NULL,
                        side TINYINT NOT NULL,
                        player_name VARCHAR(32) CHARACTER SET utf8mb4 NOT NULL,
                        team_name VARCHAR(64) CHARACTER SET utf8mb4 NOT NULL DEFAULT '',
                        resource_id VARCHAR(128) CHARACTER SET ascii NOT NULL,
                        accepted INT NOT NULL,
                        recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        INDEX freight_cursor (run_id, arrival_id),
                        INDEX freight_expiry (recorded_at)
                    ) ENGINE=InnoDB
                    """);
            // Optional display-only extension of the short-lived feed. Existing v7 writers
            // omit this field. Do not require ALTER to keep accepting deliveries.
            if (!hasTeams(db)) {
                try {
                    s.executeUpdate("ALTER TABLE coint_gto_project_freight ADD COLUMN team_name VARCHAR(64) CHARACTER SET utf8mb4 NOT NULL DEFAULT ''");
                } catch (SQLException e) {
                    if (e.getErrorCode()!=1060 && e.getErrorCode()!=1142 && e.getErrorCode()!=1143) throw e;
                }
            }
            teams=hasTeams(db);
        }
    }

    private static boolean hasTeams(Connection db) throws SQLException {
        try (var s=db.createStatement(); var r=s.executeQuery("SHOW COLUMNS FROM coint_gto_project_freight LIKE 'team_name'")) {
            return r.next();
        }
    }

    boolean teams() { return teams; }

    // Expedition IDs and any late deliveries belong to a different project.
    static boolean eligible(HubReactorPlan plan, HubReactorPlan.Delivery op, int accepted) {
        return accepted > 0 && op.network() && plan.site.id().equals(op.project());
    }

    // Called after the unique ledger insert, under the run lock until commit. Within one run
    // a later sequence therefore cannot become visible ahead of an earlier uncommitted one.
    void appendIfEligible(Connection db, HubReactorPlan plan, HubReactorPlan.Delivery op, int accepted) throws SQLException {
        if (!eligible(plan, op, accepted)) return;
        String extra=teams?",team_name":"";
        try (var p = db.prepareStatement("INSERT INTO coint_gto_project_freight (run_id,stage_key,side,player_name,resource_id,accepted"
                +extra+") VALUES (?,?,?,?,?,?"+(teams?",?":"")+")",java.sql.Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, plan.run.toString());
            p.setString(2, plan.project.key);
            p.setInt(3, plan.side(op.node()));
            p.setString(4, op.author().name());
            // The ledger stores the rule's representative item, which can differ for tags.
            p.setString(5, op.item());
            p.setInt(6, accepted);
            if (teams) p.setString(7,op.author().teamName());
            p.executeUpdate();
            try (var keys=p.getGeneratedKeys()) {
                if (!keys.next() || keys.getLong(1)<=0) throw new SQLException("Missing freight sequence");
                HubReactorZenithStore.record(db,plan,op,keys.getLong(1));
            }
        }
    }

    List<Arrival> arrivals(Connection db, UUID run, long after) throws SQLException {
        if (after < -1) throw new IllegalArgumentException("Invalid freight cursor");
        var result = new ArrayList<Arrival>();
        String order = after == -1 ? " DESC LIMIT 1" : " ASC LIMIT 96";
        try (var p = db.prepareStatement("""
                SELECT arrival_id, stage_key, side, player_name, resource_id, accepted
                FROM coint_gto_project_freight
                WHERE run_id=? AND arrival_id>? AND recorded_at >=
                """ + CUTOFF + " ORDER BY arrival_id" + order)) {
            p.setString(1, run.toString());
            p.setLong(2, after);
            try (var rows = p.executeQuery()) {
                while (rows.next()) {
                    result.add(new Arrival(rows.getLong(1), project(rows.getString(2)), rows.getInt(3),
                            rows.getString(4), rows.getString(5), rows.getInt(6)));
                }
            }
        }
        prune(db);
        return List.copyOf(result);
    }

    static HubReactorChain project(String key) throws SQLException {
        for (var stage : HubReactorChain.ALL) if (stage.key.equals(key)) return stage;
        throw new SQLException("Unknown freight stage: " + key);
    }

    // Only the hub polls this feed. Bound each delete, including the first one after downtime.
    private void prune(Connection db) throws SQLException {
        long now = System.nanoTime();
        if (now - nextPrune < 0) return;
        nextPrune = now + TimeUnit.MINUTES.toNanos(3);
        try (var s = db.createStatement()) {
            int deleted = s.executeUpdate("DELETE FROM coint_gto_project_freight WHERE recorded_at < "
                    + CUTOFF + " ORDER BY recorded_at LIMIT " + PRUNE_BATCH);
            if (deleted == PRUNE_BATCH) nextPrune = now + TimeUnit.SECONDS.toNanos(10);
        }
    }
}
