package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.*;

/** All SQL runs on the reactor worker. The hub starts the first vote once, after ignition. */
final class HubReactorGridStore {
    private final HubReactorStore store;
    private boolean ready;

    HubReactorGridStore(HubReactorStore store) { this.store = store; }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (var s = db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_grid (
                        run_id CHAR(36) PRIMARY KEY, opens_ms BIGINT NOT NULL
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_grid_votes (
                        run_id CHAR(36) NOT NULL, round_no BIGINT NOT NULL, player_uuid CHAR(36) NOT NULL,
                        choice VARCHAR(16) NOT NULL, PRIMARY KEY(run_id,round_no,player_uuid)
                    ) ENGINE=InnoDB
                    """);
        }
        ready = true;
    }

    private Long origin(Connection db, UUID run) throws SQLException {
        try (var q = db.prepareStatement("SELECT opens_ms FROM coint_gto_grid WHERE run_id=? FOR UPDATE")) {
            q.setString(1, run.toString());
            try (var r = q.executeQuery()) { return r.next() ? r.getLong(1) : null; }
        }
    }

    private long start(Connection db, UUID run) throws SQLException {
        var plan = store.read(db, true);
        if (plan == null || !run.equals(plan.run) || !plan.reactorBuilt() || plan.launching())
            throw new SQLException("Grid cannot start before ignition");
        try (var q = db.prepareStatement("""
                INSERT INTO coint_gto_grid (run_id,opens_ms) VALUES(?,UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000)
                ON DUPLICATE KEY UPDATE run_id=run_id
                """)) {
            q.setString(1,run.toString());
            q.executeUpdate();
        }
        return origin(db, run);
    }

    record Ballot(long round, UUID player, Bonus choice) {}
    record Result(Snapshot state, boolean accepted) {}

    Result sync(HubReactorPlan plan, boolean hub, Ballot vote) throws SQLException {
        if (plan == null || !plan.reactorBuilt() || plan.launching()) return new Result(null,false);
        UUID run = plan.run;
        return store.transaction(db -> {
            initialize(db);
            // Lock in the same order as stage changes. No database or clock values come from the client.
            var site = store.site(db,true,true);
            if (site == null || !site.id().equals(run)) return new Result(null,false);
            Long start = origin(db,run);
            if (start == null) {
                if (!hub || vote != null) return new Result(null,false);
                start = start(db,run);
                HubReactorRulesStore.pin(db,run,new HubReactorRulesStore.Cycle(0,0,store.rules.read(db,site.demo()).rules()));
            }
            // Sample after acquiring the lock: even a vote queued before the deadline can arrive too late.
            long sampled = System.nanoTime();
            long elapsed;
            try (var s = db.createStatement(); var r = s.executeQuery("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000")) {
                if (!r.next()) throw new SQLException("No database clock");
                elapsed = r.getLong(1) - start;
            }
            if (elapsed < 0) throw new SQLException("Grid clock moved backwards");
            var pinned = HubReactorRulesStore.cycle(db,run,site.demo());
            long period = pinned.rules().grid().period();
            if (elapsed < pinned.offset()) throw new SQLException("Grid clock moved backwards");
            if (elapsed - pinned.offset() >= period) {
                // Preserve both the last deadline and the vote IDs, including after downtime.
                var next = store.rules.read(db,site.demo()).rules();
                long first = pinned.offset()+period;
                long skipped = (elapsed-first)/next.grid().period();
                pinned = new HubReactorRulesStore.Cycle(pinned.round()+1+skipped,first+skipped*next.grid().period(),next);
                HubReactorRulesStore.pin(db,run,pinned);
            }
            elapsed -= pinned.offset();
            var rules = pinned.rules().grid();
            var cycle = rules.at(elapsed);
            boolean valid = vote != null && vote.round == pinned.round() && cycle.phase() == Phase.VOTE
                    && pinned.rules().percent(vote.choice)>0;
            if (valid) {
                try (var q = db.prepareStatement("""
                        INSERT INTO coint_gto_grid_votes(run_id,round_no,player_uuid,choice) VALUES(?,?,?,?)
                        ON DUPLICATE KEY UPDATE choice=VALUES(choice)
                        """)) {
                    q.setString(1, run.toString());
                    q.setLong(2, vote.round);
                    q.setString(3, vote.player.toString());
                    q.setString(4, vote.choice.name());
                    q.executeUpdate();
                }
            }
            var choices = new HashMap<UUID,Bonus>();
            try (var q = db.prepareStatement("SELECT player_uuid,choice FROM coint_gto_grid_votes WHERE run_id=? AND round_no=?")) {
                q.setString(1,run.toString());
                q.setLong(2,pinned.round());
                try (var r = q.executeQuery()) {
                    while (r.next()) choices.put(UUID.fromString(r.getString(1)), Bonus.valueOf(r.getString(2)));
                }
            }
            return new Result(Snapshot.create(run,rules,elapsed,sampled,choices,pinned.round(),pinned.rules()),valid);
        });
    }
}
