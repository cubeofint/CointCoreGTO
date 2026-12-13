package Crazer.cubeofinterest.cointcoregto;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static Crazer.cubeofinterest.cointcoregto.StaffActivity.*;

/** One worker per node. A retry or a lost commit response must never add the same seconds twice. */
final class StaffActivityStore implements AutoCloseable {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:StaffActivity");
    interface Database { Connection open() throws SQLException; }
    private final Database database;
    private final String hub;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Coint-Staff-SQL");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final Map<Key, Row> pending = new HashMap<>();
    private boolean ready;
    private LocalDate cleaned;
    private long lastWarning;

    StaffActivityStore(Database database, String hub) {
        this.database = database;
        this.hub = hub;
    }

    synchronized void offer(Row row) {
        pending.put(row.key(), row);
    }

    void flush() {
        synchronized (this) {
            if (pending.isEmpty() || !scheduled.compareAndSet(false, true)) return;
        }
        worker.execute(() -> {
            try {
                sync(false);
            } catch (SQLException | RuntimeException e) {
                warn(e);
            } finally {
                scheduled.set(false);
            }
        });
    }

    CompletableFuture<List<Row>> report() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return sync(true);
            } catch (SQLException | RuntimeException e) {
                warn(e);
                throw new IllegalStateException("Staff report unavailable", e);
            }
        }, worker);
    }

    private void warn(Exception e) {
        long now = System.currentTimeMillis();
        if (now - lastWarning >= 60_000) {
            lastWarning = now;
            LOG.warn("Cannot sync staff activity for {} ({}). Keeping unsaved counters in memory.", hub,
                    e.getClass().getSimpleName());
        }
    }

    private List<Row> sync(boolean read) throws SQLException {
        List<Row> batch;
        synchronized (this) { batch = List.copyOf(pending.values()); }
        if (batch.isEmpty() && !read) return List.of();
        LocalDate today = day(System.currentTimeMillis());
        LocalDate since = today.minusDays(29);
        try (Connection db = database.open()) {
            if (!ready) {
                try (var s = db.createStatement()) {
                    s.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS coint_gto_staff_activity (
                          hub_id VARCHAR(64) NOT NULL, node_id VARCHAR(64) NOT NULL,
                          session_id CHAR(36) NOT NULL, day_id DATE NOT NULL,
                          player_id CHAR(36) NOT NULL, player_name VARCHAR(64) NOT NULL,
                          login_ms BIGINT NOT NULL, seen_ms BIGINT NOT NULL,
                          active_ms BIGINT NOT NULL, afk_ms BIGINT NOT NULL,
                          msg_local INT NOT NULL, msg_global INT NOT NULL, msg_trade INT NOT NULL, tp INT NOT NULL,
                          PRIMARY KEY(hub_id, node_id, session_id, day_id),
                          INDEX staff_days(hub_id,day_id)
                        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                        """);
                }
                ready = true;
            }
            if (!today.equals(cleaned)) {
                try (var q = db.prepareStatement("DELETE FROM coint_gto_staff_activity WHERE hub_id=? AND day_id<?")) {
                    q.setString(1, hub);
                    q.setString(2, since.toString());
                    q.executeUpdate();
                    cleaned = today;
                }
            }
            if (!batch.isEmpty()) {
                try (var q = db.prepareStatement("""
                        INSERT INTO coint_gto_staff_activity
                          (hub_id,node_id,session_id,day_id,player_id,player_name,login_ms,seen_ms,
                           active_ms,afk_ms,msg_local,msg_global,msg_trade,tp)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        ON DUPLICATE KEY UPDATE seen_ms=VALUES(seen_ms),active_ms=VALUES(active_ms),
                          afk_ms=VALUES(afk_ms),msg_local=VALUES(msg_local),msg_global=VALUES(msg_global),
                          msg_trade=VALUES(msg_trade),tp=VALUES(tp)
                        """)) {
                    for (Row row : batch) {
                        q.setString(1, hub);
                        q.setString(2, row.node());
                        q.setString(3, row.key().session().toString());
                        q.setString(4, row.key().day().toString());
                        q.setString(5, row.player().toString());
                        q.setString(6, row.name());
                        q.setLong(7, row.login());
                        q.setLong(8, row.seen());
                        q.setLong(9, row.active());
                        q.setLong(10, row.afk());
                        q.setInt(11, row.local());
                        q.setInt(12, row.global());
                        q.setInt(13, row.trade());
                        q.setInt(14, row.tp());
                        q.addBatch();
                    }
                    q.executeBatch();
                }
                synchronized (this) {
                    for (Row row : batch) pending.remove(row.key(), row);
                }
            }
            if (!read) return List.of();
            List<Row> rows = new ArrayList<>();
            try (var q = db.prepareStatement("""
                    SELECT session_id,day_id,player_id,player_name,node_id,login_ms,seen_ms,active_ms,afk_ms,
                           msg_local,msg_global,msg_trade,tp
                    FROM coint_gto_staff_activity WHERE hub_id=? AND day_id>=?
                    """)) {
                q.setString(1, hub);
                q.setString(2, since.toString());
                try (var rs = q.executeQuery()) {
                    while (rs.next()) {
                        var key = new Key(UUID.fromString(rs.getString(1)), LocalDate.parse(rs.getString(2)));
                        rows.add(new Row(key, UUID.fromString(rs.getString(3)), rs.getString(4), rs.getString(5),
                                rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getLong(9),
                                rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getInt(13)));
                    }
                }
            }
            return rows;
        }
    }

    @Override public void close() {
        worker.execute(() -> {
            try { sync(false); }
            catch (SQLException | RuntimeException e) { LOG.error("Final staff activity save failed ({})", e.getClass().getSimpleName()); }
        });
        worker.shutdown();
        try {
            if (!worker.awaitTermination(12, TimeUnit.SECONDS)) LOG.warn("Staff activity save still pending during shutdown");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
