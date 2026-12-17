package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

/** Only used on the project worker. All writers lock the project row before reading the ledger. */
final class HubReactorStore {
    @FunctionalInterface interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private final String hub, normal, expert;
    private final HubReactorFreightStore freight = new HubReactorFreightStore();
    final HubReactorDispatchStore dispatch;
    final HubReactorBuildStore construction;
    final HubReactorReplayStore replays;
    final HubReactorZenithStore zenith;
    private final HubReactorNoticeStore notices;
    final HubReactorRulesStore rules;
    final HubResonanceStore resonance;
    private boolean ready;

    HubReactorStore(Connections connections, String hub, String normal, String expert) {
        this.connections = connections;
        this.hub = hub;
        this.dispatch = new HubReactorDispatchStore(hub,connections,freight);
        this.construction = new HubReactorBuildStore(hub,connections);
        this.replays = new HubReactorReplayStore(hub,connections);
        this.zenith = new HubReactorZenithStore(connections);
        this.notices = new HubReactorNoticeStore(hub);
        this.rules = new HubReactorRulesStore(this,hub);
        this.resonance = new HubResonanceStore(this,hub);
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
                    CREATE TABLE IF NOT EXISTS coint_gto_reactor_gui (
                        hub_id VARCHAR(64) NOT NULL, project_id CHAR(36) NOT NULL UNIQUE,
                        normal_id VARCHAR(64) NOT NULL, expert_id VARCHAR(64) NOT NULL,
                        demo BOOLEAN NOT NULL, paused BOOLEAN NOT NULL DEFAULT FALSE,
                        PRIMARY KEY (hub_id, demo)
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_demo_archive (
                        run_id CHAR(36) PRIMARY KEY, hub_id VARCHAR(64) NOT NULL,
                        next_run_id CHAR(36) NOT NULL UNIQUE, actor CHAR(36) NOT NULL,
                        rules_revision BIGINT NOT NULL,
                        archived_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_stages (
                        run_id CHAR(36) NOT NULL, stage_no SMALLINT NOT NULL,
                        stage_key VARCHAR(32) NOT NULL, project_id CHAR(36) NOT NULL UNIQUE,
                        PRIMARY KEY(run_id,stage_no), UNIQUE KEY(run_id,stage_key)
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
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_reactor_authors (
                        operation_id CHAR(36) PRIMARY KEY,
                        player_name VARCHAR(32) CHARACTER SET utf8mb4 NOT NULL,
                        team_id CHAR(36) NULL, team_name VARCHAR(64) CHARACTER SET utf8mb4 NOT NULL
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_launch (
                        run_id CHAR(36) PRIMARY KEY, operation_id CHAR(36) NOT NULL UNIQUE,
                        starts_ms BIGINT NOT NULL
                    ) ENGINE=InnoDB
                    """);
        }
        HubReactorExpeditionStore.initialize(db);
        freight.initialize(db);
        HubReactorZenithStore.initialize(db);
        HubReactorRulesStore.initialize(db);
        HubReactorQuotaStore.initialize(db);
        HubResonanceStore.initialize(db);
        HubGateStore.initialize(db);
        ready = true;
    }

    interface Transaction<T> { T run(Connection db) throws SQLException; }

    <T> T transaction(Transaction<T> tx) throws SQLException {
        try (Connection db = connections.open()) {
            return transaction(db, tx);
        }
    }

    private <T> T transaction(Connection db, Transaction<T> tx) throws SQLException {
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

    HubReactorPlan create(Site site) throws SQLException {
        return transaction(db -> {
            if (site.gui() || read(db, true) != null) throw new SQLException("Project already active");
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

    // Keep old projects and their receipts intact. A full run always supersedes the paused GUI demo.
    HubReactorPlan startGui(boolean demo) throws SQLException {
        return transaction(db -> {
            var old = read(db, true);
            if (old != null && (!old.site.paused() || !old.site.demo() || old.showScheduled() || (demo && old.site.gui())))
                throw new SQLException("Cannot replace active project");
            rules.start(db,demo);
            try (PreparedStatement p = db.prepareStatement("""
                    INSERT INTO coint_gto_reactor_gui (hub_id,project_id,normal_id,expert_id,demo)
                    VALUES (?,?,?,?,?)
                    """)) {
                p.setString(1, hub);
                p.setString(2, UUID.randomUUID().toString());
                p.setString(3, normal);
                p.setString(4, expert);
                p.setBoolean(5, demo);
                p.executeUpdate();
            }
            return read(db, false);
        });
    }

    // Keep every ledger and round keyed to its original run. The new demo stays paused.
    HubReactorPlan resetDemo(UUID expectedStage, UUID actor) throws SQLException {
        return transaction(db -> {
            var old = read(db, true);
            if (old == null || !old.site.id().equals(expectedStage) || !old.canResetDemo())
                throw new SQLException("Paused GUI demo changed before reset");
            UUID next = UUID.randomUUID();
            try (var p = db.prepareStatement("""
                    INSERT INTO coint_gto_project_demo_archive (run_id,hub_id,next_run_id,actor,rules_revision)
                    VALUES (?,?,?,?,?)
                    """)) {
                p.setString(1, old.run.toString());
                p.setString(2, hub);
                p.setString(3, next.toString());
                p.setString(4, actor.toString());
                p.setLong(5, rules.read(db, true).revision());
                p.executeUpdate();
            }
            try (var p = db.prepareStatement("""
                    UPDATE coint_gto_reactor_gui SET project_id=?
                    WHERE hub_id=? AND project_id=? AND demo=1 AND paused=1
                    """)) {
                p.setString(1, next.toString());
                p.setString(2, hub);
                p.setString(3, old.run.toString());
                if (p.executeUpdate() != 1) throw new SQLException("Demo changed during reset");
            }
            rules.start(db,true);
            var fresh = read(db, true);
            if (fresh == null || !fresh.site.id().equals(next) || !fresh.site.demo() || !fresh.site.paused())
                throw new SQLException("Could not verify paused demo");
            return fresh;
        });
    }

    HubReactorPlan pause(UUID id, boolean paused) throws SQLException {
        return transaction(db -> {
            var current = read(db, true);
            if (current == null || !current.site.id().equals(id)) throw new SQLException("Project changed");
            String table = current.site.gui() ? "coint_gto_reactor_gui" : "coint_gto_reactor";
            try (PreparedStatement p = db.prepareStatement(
                    "UPDATE " + table + " SET paused=? WHERE hub_id=? AND project_id=?")) {
                p.setBoolean(1, paused);
                p.setString(2, hub);
                p.setString(3, current.run.toString());
                if (p.executeUpdate() != 1 && current.site.paused() != paused) throw new SQLException("Run changed");
            }
            return read(db, false);
        });
    }

    HubReactorPlan read() throws SQLException { return transaction(db -> read(db, false)); }

    record Poll(HubReactorPlan plan, HubReactorNotice notice, SQLException noticeFailure, HubReactorQuota quota) {}

    Poll poll(boolean lobby) throws SQLException {
        return poll(lobby,null);
    }

    Poll poll(boolean lobby, String node) throws SQLException {
        try (Connection db = connections.open()) {
            var snapshot = transaction(db, c -> {
                var p=read(c,false);
                return new Poll(p,null,null,lobby?null:HubReactorQuotaStore.read(c,p,node,null));
            });
            var plan = snapshot.plan();
            if (lobby || plan == null || !plan.site.gui()) return snapshot;
            // Reuse the normal poll connection. An optional notice must not stall project progress.
            try {
                db.setAutoCommit(true);
                return new Poll(plan, notices.read(db, plan.run), null, snapshot.quota());
            } catch (SQLException error) {
                return new Poll(plan, null, error, snapshot.quota());
            }
        }
    }

    void publish(HubReactorNotice notice) throws SQLException {
        try (Connection db = connections.open()) {
            db.setAutoCommit(true);
            notices.publish(db, notice);
        }
    }

    List<HubReactorFreightStore.Arrival> arrivals(UUID run, long after) throws SQLException {
        return transaction(db -> freight.arrivals(db, run, after));
    }

    // The original GUI row owns the run and its pause switch. Lock it just like a hand-in,
    // recheck both servers' quotas and require the exact successor requested by the operator.
    HubReactorPlan advance(UUID expected, HubReactorChain target) throws SQLException {
        if (HubReactorChain.reactorOnly()) throw new SQLException("Reactor-only season");
        return transaction(db -> {
            var active = read(db, true);
            if (active == null || !active.site.id().equals(expected) || !active.canAdvance(target))
                throw new SQLException("Project cannot advance");
            try (var p = db.prepareStatement("""
                    INSERT INTO coint_gto_project_stages (run_id,stage_no,stage_key,project_id)
                    VALUES (?,?,?,?)
                    """)) {
                p.setString(1, active.run.toString());
                p.setInt(2, target.ordinal());
                p.setString(3, target.key);
                p.setString(4, UUID.randomUUID().toString());
                p.executeUpdate();
            }
            return read(db, false);
        });
    }

    HubReactorScores scores(HubReactorPlan plan) throws SQLException {
        return scores(plan,false);
    }

    HubReactorScores scores(HubReactorPlan plan, boolean memorial) throws SQLException {
        return transaction(db -> {
            var scores = new HubReactorScores(plan.rules, plan.project);
            try (var p = db.prepareStatement("""
                    SELECT d.node_id,d.player_uuid,d.item_id,d.accepted,d.recorded_at,
                           a.player_name,a.team_id,a.team_name
                    FROM coint_gto_reactor_delivery d
                    LEFT JOIN coint_gto_reactor_authors a ON a.operation_id=d.operation_id
                    WHERE d.project_id=? AND d.accepted>0 AND d.node_id<>?
                    ORDER BY d.recorded_at DESC,d.operation_id
                    """)) {
                p.setString(1, plan.site.id().toString());
                p.setString(2, hub); // Event participants have a separate, shared ranking.
                try (var r = p.executeQuery()) {
                    while (r.next()) {
                        String team = r.getString(7);
                        var author = new Author(r.getString(6), team == null ? null : UUID.fromString(team), r.getString(8));
                        scores.add(UUID.fromString(r.getString(2)), author, plan.side(r.getString(1)),
                                plan.index(r.getString(3)), r.getInt(4), r.getTimestamp(5).getTime());
                    }
                }
            }
            if (plan.rows.stream().anyMatch(HubReactorMaterial::resonance)) {
                try (var p=db.prepareStatement("""
                        SELECT player_uuid,item_id,SUM(accepted) FROM coint_gto_reactor_delivery
                        WHERE project_id=? AND node_id=? AND accepted>0 GROUP BY player_uuid,item_id
                        """)) {
                    p.setString(1,plan.site.id().toString());
                    p.setString(2,hub);
                    try (var r=p.executeQuery()) {
                        while (r.next()) scores.crystals(UUID.fromString(r.getString(1)),plan.index(r.getString(2)),r.getInt(3));
                    }
                }
            }
            boolean archive=memorial && plan.phased() && !plan.site.demo();
            if (archive) {
                // The dock feed expires. The permanent cargo index only contains accepted Zenith flights.
                try (var p=db.prepareStatement("""
                        SELECT a.player_name FROM coint_gto_zenith_cargo z
                        LEFT JOIN coint_gto_reactor_authors a ON a.operation_id=z.operation_id
                        WHERE z.run_id=? AND z.stage_key=? ORDER BY z.arrival_id LIMIT 1
                        """)) {
                    p.setString(1,plan.run.toString());
                    p.setString(2,plan.project.key);
                    try (var r=p.executeQuery()) {
                        if (r.next()) scores.firstShipment = new Author(r.getString(1),null,"").name();
                    }
                }
            }
            scores.finish();
            if (archive) scores.memorial=scores.roll();
            return scores;
        });
    }

    Site site(Connection db, boolean gui, boolean lock) throws SQLException {
        String query = gui ? "SELECT * FROM coint_gto_reactor_gui WHERE hub_id=? ORDER BY demo LIMIT 1"
                : "SELECT * FROM coint_gto_reactor WHERE hub_id=?";
        try (PreparedStatement q = db.prepareStatement(query + (lock ? " FOR UPDATE" : ""))) {
            q.setString(1, hub);
            try (ResultSet rs = q.executeQuery()) {
                if (!rs.next()) return null;
                if (!normal.equals(rs.getString("normal_id")) || !expert.equals(rs.getString("expert_id")))
                    throw new SQLException("Inconsistent reactor game node configuration");
                UUID id = UUID.fromString(rs.getString("project_id"));
                if (gui) return Site.gui(id, rs.getBoolean("demo"), rs.getBoolean("paused"));
                return new Site(id, rs.getInt("anchor_x"),
                        rs.getInt("anchor_y"), rs.getInt("anchor_z"), rs.getBoolean("demo"), rs.getBoolean("paused"));
            }
        }
    }

    HubReactorPlan read(Connection db, boolean lock) throws SQLException {
        Site site = site(db, true, lock);
        if (site == null) site = site(db, false, lock);
        if (site == null) return null;
        HubReactorPlan plan = new HubReactorPlan(site, normal, expert, site.gui()
                ? rules.read(db,site.demo()).rules() : HubReactorRules.defaults(site.demo()), null);
        if (site.gui()) {
            try (var q = db.prepareStatement("SELECT stage_no,stage_key,project_id FROM coint_gto_project_stages " +
                    "WHERE run_id=? ORDER BY stage_no")) {
                q.setString(1, site.id().toString());
                try (var rs = q.executeQuery()) {
                    while (rs.next()) {
                        if (rs.getInt(1) != plan.project.ordinal()+1) throw new SQLException("Project stage missing");
                        plan = plan.successor(UUID.fromString(rs.getString(3)), rs.getString(2));
                    }
                }
            }
        }
        String ids = "?" + ",?".repeat(plan.project.ordinal());
        try (var q = db.prepareStatement("SELECT project_id, node_id, item_id, SUM(accepted) " +
                "FROM coint_gto_reactor_delivery WHERE accepted>0 AND project_id IN (" + ids + ") GROUP BY project_id,node_id,item_id")) {
            int i = 1;
            for (var stage = plan; stage != null; stage = stage.previous) q.setString(i++, stage.site.id().toString());
            try (ResultSet rs = q.executeQuery()) {
                while (rs.next()) {
                    var stage = plan.find(UUID.fromString(rs.getString(1)));
                    if (stage == null) throw new SQLException("Unknown project receipt");
                    int row = stage.index(rs.getString(3));
                    if (hub.equals(rs.getString(2))) stage.creditResonance(row,rs.getInt(4));
                    else stage.credit(rs.getString(2), row, rs.getInt(4));
                }
            }
        }
        for (var stage = plan.previous; stage != null; stage = stage.previous)
            if (!stage.complete()) throw new SQLException("Incomplete archived project");
        if (plan.reactorBuilt()) plan.launch = readLaunch(db, plan);
        return plan;
    }

    private HubReactorLaunch readLaunch(Connection db, HubReactorPlan plan) throws SQLException {
        try (var q = db.prepareStatement("""
                SELECT l.starts_ms, UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000, a.player_name, d.node_id
                FROM coint_gto_project_launch l
                JOIN coint_gto_reactor_delivery d ON d.operation_id=l.operation_id AND d.project_id=l.run_id
                LEFT JOIN coint_gto_reactor_authors a ON a.operation_id=l.operation_id
                WHERE l.run_id=?
                """)) {
            q.setString(1, plan.run.toString());
            try (var r = q.executeQuery()) {
                if (!r.next()) return null;
                return HubReactorLaunch.fromReceipt(r.getLong(1), r.getLong(2), System.nanoTime(), r.getString(3),
                        hub.equals(r.getString(4)) ? 2 : plan.side(r.getString(4)));
            }
        }
    }

    // The hub alone knows which installation belongs to this run. Recheck under the same lock
    // as deliveries and admin actions. A retry or stale callback cannot restart the countdown.
    HubReactorPlan releaseLaunch(UUID run, boolean installed) throws SQLException {
        return transaction(db -> {
            var plan = read(db, true);
            if (plan == null || !plan.run.equals(run) || !plan.waitingForSite() || plan.site.paused()) return plan;
            try (var p = db.prepareStatement("""
                    UPDATE coint_gto_project_launch l
                    JOIN coint_gto_reactor_delivery d ON d.operation_id=l.operation_id AND d.project_id=l.run_id
                    SET l.starts_ms=UNIX_TIMESTAMP(IF(?,CURRENT_TIMESTAMP(3),d.recorded_at))*1000 + ?
                    WHERE l.run_id=? AND l.starts_ms=0
                    """)) {
                p.setBoolean(1, installed);
                p.setInt(2, installed ? HubReactorLaunch.SYNC_LEAD : HubReactorLaunch.COUNTDOWN);
                p.setString(3, run.toString());
                if (p.executeUpdate() != 1) throw new SQLException("Launch receipt changed");
            }
            plan.launch = readLaunch(db, plan);
            if (plan.launch == null || plan.launch.waiting()) throw new SQLException("Launch was not scheduled");
            return plan;
        });
    }

    private boolean archivedDemo(Connection db, UUID id) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("""
                SELECT project_id FROM coint_gto_reactor WHERE hub_id=? AND project_id=? AND demo AND paused
                UNION ALL
                SELECT project_id FROM coint_gto_reactor_gui WHERE hub_id=? AND project_id=? AND demo AND paused
                UNION ALL
                SELECT s.project_id FROM coint_gto_project_stages s JOIN coint_gto_reactor_gui g
                    ON g.project_id=s.run_id WHERE g.hub_id=? AND s.project_id=? AND g.demo AND g.paused
                UNION ALL
                SELECT run_id FROM coint_gto_project_demo_archive WHERE hub_id=? AND run_id=?
                UNION ALL
                SELECT s.project_id FROM coint_gto_project_stages s JOIN coint_gto_project_demo_archive a
                    ON a.run_id=s.run_id WHERE a.hub_id=? AND s.project_id=?
                """)) {
            for (int i : new int[]{1, 3, 5, 7, 9}) {
                p.setString(i, hub);
                p.setString(i + 1, id.toString());
            }
            try (ResultSet rs = p.executeQuery()) { return rs.next(); }
        }
    }

    Result deliver(Delivery op) throws SQLException {
        if (hub.equals(op.node())) throw new SQLException("Hub receipts must be issued by the resonance event");
        return transaction(db -> {
            HubReactorPlan plan = read(db, true);
            if (plan == null) throw new SQLException("No project");
            if (HubGateStore.repair(op)) return HubGateStore.submit(db,plan,op);
            boolean current = plan.site.id().equals(op.project());
            boolean expedition = !current && plan.find(op.project()) == null && !archivedDemo(db, op.project());
            if (expedition && !HubReactorExpeditionStore.known(db,hub,op.project()))
                throw new SQLException("Unknown project");
            try (PreparedStatement p = db.prepareStatement("SELECT * FROM coint_gto_reactor_delivery WHERE operation_id=?")) {
                p.setString(1, op.id().toString());
                try (ResultSet rs = p.executeQuery()) {
                    if (rs.next()) {
                        int accepted = rs.getInt("accepted");
                        if (!op.project().toString().equals(rs.getString("project_id"))
                                || !op.node().equals(rs.getString("node_id"))
                                || !op.player().toString().equals(rs.getString("player_uuid"))
                                || !op.matchesReceipt(rs.getString("item_id")) || op.amount() != rs.getInt("requested")
                                || accepted < 0 || accepted > op.amount()) throw new SQLException("Conflicting reactor receipt");
                        return new Result(accepted, plan, expedition);
                    }
                }
            }
            // Refund a late, uncommitted hand-in from an earlier stage on the original node.
            var quota = current ? HubReactorQuotaStore.read(db,plan,op.node(),op) : null;
            int accepted = current ? HubReactorQuotaStore.accept(db,plan,op,quota)
                    : expedition ? HubReactorExpeditionStore.accept(db,plan,op) : 0;
            recordDelivery(db,plan,op,accepted,current);
            return new Result(accepted, plan, expedition, quota);
        });
    }

    void recordDelivery(Connection db, HubReactorPlan plan, Delivery op, int accepted, boolean current) throws SQLException {
        try (PreparedStatement p = db.prepareStatement("""
                INSERT INTO coint_gto_reactor_delivery
                (operation_id, project_id, node_id, player_uuid, item_id, requested, accepted) VALUES (?,?,?,?,?,?,?)
                """)) {
            p.setString(1, op.id().toString());
            p.setString(2, op.project().toString());
            p.setString(3, op.node());
            p.setString(4, op.player().toString());
            // Ledger uses the stable requirement ID. The escrow retains the actual stack for refunds.
            p.setString(5, op.requirement());
            p.setInt(6, op.amount());
            p.setInt(7, accepted);
            p.executeUpdate();
        }
        if (!hub.equals(op.node())) freight.appendIfEligible(db, plan, op, accepted);
        if (accepted > 0) {
            try (var p = db.prepareStatement("""
                    INSERT INTO coint_gto_reactor_authors (operation_id, player_name, team_id, team_name)
                    VALUES (?,?,?,?)
                    """)) {
                p.setString(1, op.id().toString());
                p.setString(2, op.author().name());
                p.setString(3, op.author().team() == null ? null : op.author().team().toString());
                p.setString(4, op.author().teamName());
                p.executeUpdate();
            }
            // Still holding the run lock. A retry of this receipt returns above without rescheduling.
            if (current && plan.site.gui() && plan.project == HubReactorChain.REACTOR && plan.complete()) {
                try (var p = db.prepareStatement("""
                        INSERT INTO coint_gto_project_launch (run_id, operation_id, starts_ms)
                        VALUES (?,?,0)
                        """)) {
                    p.setString(1, plan.run.toString());
                    p.setString(2, op.id().toString());
                    p.executeUpdate();
                }
                plan.launch = readLaunch(db, plan);
                if (plan.launch == null) throw new SQLException("Missing launch receipt");
            }
        }
    }
}
