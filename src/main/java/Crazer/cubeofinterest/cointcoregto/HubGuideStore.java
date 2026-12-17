package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Project worker only. Store visits and inspections, reuse the receipts for actual contributions. */
final class HubGuideStore {
    private boolean ready;

    Map<UUID,Integer> sync(HubReactorStore store, UUID run, Map<UUID,Integer> changes) throws SQLException {
        return store.transaction(db -> {
            if (!ready) {
                try (var s = db.createStatement()) {
                    s.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_gto_horizon_guide (
                                run_id CHAR(36) NOT NULL, player_uuid CHAR(36) NOT NULL,
                                visits INT NOT NULL DEFAULT 0, PRIMARY KEY (run_id,player_uuid)
                            ) ENGINE=InnoDB
                            """);
                }
                ready = true;
            }
            try (var q = db.prepareStatement("""
                    INSERT INTO coint_gto_horizon_guide(run_id,player_uuid,visits) VALUES(?,?,?)
                    ON DUPLICATE KEY UPDATE visits=visits | VALUES(visits)
                    """)) {
                boolean write = false;
                for (var entry : changes.entrySet()) {
                    if (entry.getValue() == 0) continue;
                    q.setString(1,run.toString());
                    q.setString(2,entry.getKey().toString());
                    q.setInt(3,entry.getValue());
                    q.addBatch();
                    write = true;
                }
                if (write) q.executeBatch();
            }
            var result = new HashMap<>(changes);
            String where = " WHERE run_id=? AND player_uuid IN (" + String.join(",",
                    Collections.nCopies(changes.size(), "?")) + ")";
            read(db, run, result, "SELECT player_uuid, visits FROM coint_gto_horizon_guide" + where);
            read(db, run, result, "SELECT player_uuid, IF(xp>0," + HubGuide.UMBRA.bit() + ",0) | IF(forged,"
                    + HubGuide.SMITH.bit() + ",0) FROM coint_gto_umbra_tools" + where);
            read(db, run, result, "SELECT DISTINCT player_uuid, " + HubGuide.CARGO.bit()
                    + " FROM coint_gto_zenith_cargo" + where);
            return result;
        });
    }

    private static void read(Connection db, UUID run, Map<UUID,Integer> data, String sql) throws SQLException {
        try (var q = db.prepareStatement(sql)) {
            q.setString(1, run.toString());
            int i = 2;
            for (var id : data.keySet()) q.setString(i++, id.toString());
            try (var rs = q.executeQuery()) {
                while (rs.next()) data.merge(UUID.fromString(rs.getString(1)), rs.getInt(2), (a,b) -> a | b);
            }
        }
    }
}
