package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

/** Only used on the project worker. All writers lock the project row before reading the ledger. */
final class HubReactorStore {
    @FunctionalInterface interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private final String hub, normal, expert;
    private boolean ready;

    HubReactorStore(Connections connections, String hub, String normal, String expert) {
        this.connections = connections;
        this.hub = hub;
        this.normal = normal;
        this.expert = expert;
    }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (Statement s = db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_reactor (
                        hub_id VARCHAR(64) PRIMARY KEY, project_id CHAR(36) NOT NULL UNIQUE,
                        normal_id VARCHAR(64) NOT NULL, expert_id VARCHAR(64) NOT NULL,
                        anchor_x INT NOT NULL, anchor_y INT NOT NULL, anchor_z INT NOT NULL,
                        demo BOOLEAN NOT NULL, paused BOOLEAN NOT NULL DEFAULT FALSE
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_reactor_delivery (
                        operation_id CHAR(36) PRIMARY KEY, project_id CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL, player_uuid CHAR(36) NOT NULL,
                        item_id VARCHAR(128) NOT NULL, requested INT NOT NULL, accepted INT NOT NULL,
                        recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        INDEX reactor_totals (project_id, node_id, item_id, accepted)
                    ) ENGINE=InnoDB
                    """);
        }
        ready = true;
    }

    private interface Transaction<T> { T run(Connection db) throws SQLException; }

    private <T> T transaction(Transaction<T> tx) throws SQLException {
        try (Connection db = connections.open()) {
            initialize(db);
            db.setAutoCommit(false);
            try {
                T result = tx.run(db);
                db.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try { db.rollback(); } catch (SQLException suppressed) { e.addSuppressed(suppressed); }
                throw e;
            }
        }
    }

    HubReactorPlan create(Site site) throws SQLException {
        return transaction(db -> {
            try (PreparedStatement p = db.prepareStatement("""
                    INSERT INTO coint_gto_reactor (hub_id,project_id,normal_id,expert_id,anchor_x,anchor_y,anchor_z,demo)
                    VALUES (?,?,?,?,?,?,?,?)
                    """)) {
                p.setString(1, hub);
                p.setString(2, site.id().toString());
                p.setString(3, normal);
                p.setString(4, expert);
                p.setInt(5, site.x());
                p.setInt(6, site.y());
                p.setInt(7, site.z());
                p.setBoolean(8, site.demo());
                p.executeUpdate();
            }
            return read(db, false);
        });
    }

    HubReactorPlan pause(UUID id, boolean paused) throws SQLException {
        return transaction(db -> {
            try (PreparedStatement p = db.prepareStatement(
                    "UPDATE coint_gto_reactor SET paused=? WHERE hub_id=? AND project_id=?")) {
                p.setBoolean(1, paused);
                p.setString(2, hub);
                p.setString(3, id.toString());
                p.executeUpdate();
            }
            return read(db, false);
        });
    }

    HubReactorPlan read() throws SQLException { return transaction(db -> read(db, false)); }

    private HubReactorPlan read(Connection db, boolean lock) throws SQLException {
        Site site;
        try (PreparedStatement q = db.prepareStatement(
                "SELECT * FROM coint_gto_reactor WHERE hub_id=?" + (lock ? " FOR UPDATE" : ""))) {
            q.setString(1, hub);
            try (ResultSet rs = q.executeQuery()) {
                if (!rs.next()) return null;
                if (!normal.equals(rs.getString("normal_id")) || !expert.equals(rs.getString("expert_id")))
                    throw new SQLException("Inconsistent reactor game node configuration");
                site = new Site(UUID.fromString(rs.getString("project_id")), rs.getInt("anchor_x"),
                        rs.getInt("anchor_y"), rs.getInt("anchor_z"), rs.getBoolean("demo"), rs.getBoolean("paused"));
            }
        }
        HubReactorPlan plan = new HubReactorPlan(site, normal, expert);
        try (PreparedStatement q = db.prepareStatement("""
                SELECT node_id, item_id, SUM(accepted) FROM coint_gto_reactor_delivery
                WHERE project_id=? GROUP BY node_id, item_id
                """)) {
            q.setString(1, site.id().toString());
            try (ResultSet rs = q.executeQuery()) {
                while (rs.next()) plan.credit(rs.getString(1), Material.find(rs.getString(2)), rs.getInt(3));
            }
        }
        return plan;
    }

    Result deliver(Delivery op) throws SQLException {
        return transaction(db -> {
            HubReactorPlan plan = read(db, true);
            if (plan == null || !plan.site.id().equals(op.project())) throw new SQLException("Reactor was changed or removed");
            try (PreparedStatement p = db.prepareStatement("SELECT * FROM coint_gto_reactor_delivery WHERE operation_id=?")) {
                p.setString(1, op.id().toString());
                try (ResultSet rs = p.executeQuery()) {
                    if (rs.next()) {
                        int accepted = rs.getInt("accepted");
                        if (!op.project().toString().equals(rs.getString("project_id"))
                                || !op.node().equals(rs.getString("node_id"))
                                || !op.player().toString().equals(rs.getString("player_uuid"))
                                || !op.item().equals(rs.getString("item_id")) || op.amount() != rs.getInt("requested")
                                || accepted < 0 || accepted > op.amount()) throw new SQLException("Conflicting reactor receipt");
                        return new Result(accepted, plan);
                    }
                }
            }
            int accepted = plan.accept(op);
            try (PreparedStatement p = db.prepareStatement("""
                    INSERT INTO coint_gto_reactor_delivery
                    (operation_id, project_id, node_id, player_uuid, item_id, requested, accepted) VALUES (?,?,?,?,?,?,?)
                    """)) {
                p.setString(1, op.id().toString());
                p.setString(2, op.project().toString());
                p.setString(3, op.node());
                p.setString(4, op.player().toString());
                p.setString(5, op.item());
                p.setInt(6, op.amount());
                p.setInt(7, accepted);
                p.executeUpdate();
            }
            return new Result(accepted, plan);
        });
    }
}
