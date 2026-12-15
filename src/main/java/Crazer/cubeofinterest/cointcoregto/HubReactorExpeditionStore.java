package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Delivery;

/** Locks the same GUI run as stage changes and deliveries. Only the hub creates new missions. */
final class HubReactorExpeditionStore {
    private final HubReactorStore store;
    HubReactorExpeditionStore(HubReactorStore store) { this.store = store; }

    static void initialize(Connection db) throws SQLException {
        try (var s = db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_expeditions (
                        run_id CHAR(36) NOT NULL, round_no BIGINT NOT NULL,
                        mission_id CHAR(36) NOT NULL UNIQUE, closes_ms BIGINT NOT NULL,
                        route VARCHAR(16), departure_ms BIGINT, PRIMARY KEY(run_id,round_no)
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_expedition_votes (
                        mission_id CHAR(36) NOT NULL, player_uuid CHAR(36) NOT NULL, route VARCHAR(16) NOT NULL,
                        PRIMARY KEY(mission_id,player_uuid)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    private record Mission(UUID id, long round, long closes, Route route, long departure) {}
    record Vote(UUID mission, UUID player, Route route) {}
    record Result(Snapshot state, boolean voted) {}

    private static Mission latest(Connection db, UUID run) throws SQLException {
        try (var q = db.prepareStatement("""
                SELECT mission_id,round_no,closes_ms,route,departure_ms FROM coint_gto_expeditions
                WHERE run_id=? ORDER BY round_no DESC LIMIT 1 FOR UPDATE
                """)) {
            q.setString(1,run.toString());
            try (var r = q.executeQuery()) {
                if (!r.next()) return null;
                String route = r.getString(4);
                return new Mission(UUID.fromString(r.getString(1)), r.getLong(2),r.getLong(3),
                        route==null ? null : Route.valueOf(route),r.getLong(5));
            }
        }
    }

    private static long now(Connection db) throws SQLException {
        try (var q=db.createStatement(); var r=q.executeQuery("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000")) {
            if (!r.next()) throw new SQLException("No database clock");
            return r.getLong(1);
        }
    }

    private static List<Integer> cargo(Connection db, HubReactorPlan p, UUID id, Route route, HubReactorRules config) throws SQLException {
        int size=route==null?3:config.bill(route).size();
        var totals = new ArrayList<>(java.util.Collections.nCopies(size*2,0));
        if (route==null) return totals;
        try (var q=db.prepareStatement("""
                SELECT node_id,item_id,SUM(accepted) FROM coint_gto_reactor_delivery
                WHERE project_id=? AND accepted>0 GROUP BY node_id,item_id
                """)) {
            q.setString(1,id.toString());
            try (var r=q.executeQuery()) {
                while (r.next()) {
                    int i=HubReactorMaterial.index(config.bill(route),r.getString(2));
                    if (i<0) throw new SQLException("Invalid expedition material");
                    int slot=p.side(r.getString(1))*size+i;
                    totals.set(slot,totals.get(slot)+r.getInt(3));
                }
            }
        }
        return totals;
    }

    private static Map<UUID,Route> ballots(Connection db, UUID id) throws SQLException {
        var votes = new HashMap<UUID,Route>();
        try (var q=db.prepareStatement("SELECT player_uuid,route FROM coint_gto_expedition_votes WHERE mission_id=?")) {
            q.setString(1,id.toString());
            try (var r=q.executeQuery()) {
                while (r.next()) votes.put(UUID.fromString(r.getString(1)),Route.valueOf(r.getString(2)));
            }
        }
        return votes;
    }

    Result sync(HubReactorPlan plan, boolean hub, Vote vote) throws SQLException {
        if (!enabled() || plan==null || !plan.gateBuilt()) return new Result(null,false);
        return store.transaction(db -> {
            var site=store.site(db,true,true);
            if (site==null || !site.id().equals(plan.run)) return new Result(null,false);
            var m=latest(db,plan.run);
            var config=m==null ? null : HubReactorRulesStore.cycle(db,m.id,site.demo()).rules();
            if (m!=null && m.departure==0) config=config.withCargo(store.rules.read(db,site.demo()).rules());
            var rules=config==null ? null : config.flight();
            long sampled=System.nanoTime(), clock=now(db);
            boolean valid=vote!=null && m!=null && vote.mission.equals(m.id) && m.route==null && clock<m.closes
                    && config.percent(vote.route)>0;
            if (valid) {
                try (var q=db.prepareStatement("""
                        INSERT INTO coint_gto_expedition_votes(mission_id,player_uuid,route) VALUES(?,?,?)
                        ON DUPLICATE KEY UPDATE route=VALUES(route)
                        """)) {
                    q.setString(1,m.id.toString());
                    q.setString(2,vote.player.toString());
                    q.setString(3,vote.route.name());
                    q.executeUpdate();
                }
            }
            Map<UUID,Route> votes=m==null ? Map.of() : ballots(db,m.id);
            var counts=new ArrayList<>(List.of(0,0,0));
            for (var b : votes.values()) counts.set(b.ordinal(),counts.get(b.ordinal())+1);
            Route route=m==null ? null : m.route;
            if (m!=null && route==null && clock>=m.closes) {
                route=winner(m.round,counts);
                if (route!=null) {
                    try (var q=db.prepareStatement("UPDATE coint_gto_expeditions SET route=? WHERE mission_id=?")) {
                        q.setString(1,route.name());
                        q.setString(2,m.id.toString());
                        q.executeUpdate();
                    }
                }
            }
            Flight stage=null;
            if (m!=null) {
                if (m.departure>0) stage=flight(rules,clock-m.departure);
                else if (route!=null) stage=new Flight(Phase.LOAD,0);
                else if (clock<m.closes) stage=new Flight(Phase.VOTE,(int)(m.closes-clock));
            }
            // Empty poll or completed mission. Do not generate a backlog while the servers were offline.
            if (stage==null) {
                if (!hub || vote!=null) return new Result(null,false);
                if (m==null) {
                    var current=store.read(db,true);
                    if (current==null || !current.gateBuilt()) return new Result(null,false);
                }
                config=store.rules.read(db,site.demo()).rules();
                rules=config.flight();
                m=new Mission(UUID.randomUUID(),m==null ? 0 : m.round+1,clock+rules.poll(),null,0);
                try (var q=db.prepareStatement("""
                        INSERT INTO coint_gto_expeditions(run_id,round_no,mission_id,closes_ms) VALUES(?,?,?,?)
                        """)) {
                    q.setString(1,plan.run.toString());
                    q.setLong(2,m.round);
                    q.setString(3,m.id.toString());
                    q.setLong(4,m.closes);
                    q.executeUpdate();
                }
                HubReactorRulesStore.pin(db,m.id,new HubReactorRulesStore.Cycle(m.round,0,config));
                votes=Map.of();
                counts.replaceAll(i->0);
                route=null;
                stage=new Flight(Phase.VOTE,rules.poll());
            }
            var panel=new Panel(m.id,m.round,stage.phase(),stage.left(),route,null,counts,cargo(db,plan,m.id,route,config),config);
            return new Result(new Snapshot(plan.run,panel,sampled,votes),valid);
        });
    }

    static String validate(Connection db, HubReactorPlan plan, HubReactorRules proposed) throws SQLException {
        var m=latest(db,plan.run);
        if (m==null || m.route==null || m.departure!=0) return "";
        var rows=plan.rules.bill(m.route);
        var amounts=cargo(db,plan,m.id,m.route,plan.rules);
        return HubReactorRules.validateBill(m.route.title,rows,proposed.bill(m.route),
                (side,i)->amounts.get(rows.size()*side+i));
    }

    // Historical missions (including archived demo runs) must still resolve for receipt replay.
    static boolean known(Connection db, String hub, UUID mission) throws SQLException {
        try (var q=db.prepareStatement("""
                SELECT 1 FROM coint_gto_expeditions e JOIN coint_gto_reactor_gui g ON e.run_id=g.project_id
                WHERE g.hub_id=? AND e.mission_id=?
                UNION ALL
                SELECT 1 FROM coint_gto_expeditions e JOIN coint_gto_project_demo_archive a ON e.run_id=a.run_id
                WHERE a.hub_id=? AND e.mission_id=?
                """)) {
            q.setString(1,hub);
            q.setString(2,mission.toString());
            q.setString(3,hub);
            q.setString(4,mission.toString());
            try (var r=q.executeQuery()) { return r.next(); }
        }
    }

    // Called after the replay check, inside the transaction that persists the accepted quantity.
    static int accept(Connection db, HubReactorPlan plan, Delivery op) throws SQLException {
        // A pending hand-in without a committed receipt is recorded as rejected and refunded by escrow.
        if (!enabled() || !plan.gateBuilt() || plan.site.paused()) return 0;
        var m=latest(db,plan.run);
        if (m==null || !m.id.equals(op.project()) || m.route==null || m.departure!=0) return 0;
        var panel=new Panel(m.id,m.round,Phase.LOAD,0,m.route,null,List.of(0,0,0),cargo(db,plan,m.id,m.route,plan.rules),plan.rules);
        int accepted=panel.bulkLimit(plan.site.demo(),plan.side(op.node()),op.index(plan.rules.bill(m.route)),op.amount());
        if (accepted>0 && accepted==panel.missing(plan.site.demo())) {
            var pinned=HubReactorRulesStore.cycle(db,m.id,plan.site.demo());
            HubReactorRulesStore.pin(db,m.id,new HubReactorRulesStore.Cycle(m.round,0,pinned.rules().withCargo(plan.rules)));
            try (var q=db.prepareStatement("""
                    UPDATE coint_gto_expeditions SET departure_ms=UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000
                    WHERE mission_id=? AND departure_ms IS NULL
                    """)) {
                q.setString(1,m.id.toString());
                if (q.executeUpdate()!=1) throw new SQLException("Expedition already departed");
            }
        }
        return accepted;
    }
}
