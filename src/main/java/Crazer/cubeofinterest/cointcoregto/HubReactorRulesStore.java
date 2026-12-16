package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

/** All nodes share revisions. The same run lock serializes editing, payment and stage transitions. */
final class HubReactorRulesStore {
    private final HubReactorStore store;
    private final String hub;
    HubReactorRulesStore(HubReactorStore store, String hub) {
        this.store=store;
        this.hub=hub;
    }
    static void initialize(Connection db) throws SQLException {
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS coint_gto_project_rules (
                    hub_id VARCHAR(64) NOT NULL, demo BOOLEAN NOT NULL, revision BIGINT NOT NULL,
                    payload MEDIUMTEXT NOT NULL, author CHAR(36) NOT NULL,
                    edited_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
                    PRIMARY KEY(hub_id,demo,revision)
                ) ENGINE=InnoDB
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS coint_gto_project_cycles (
                    cycle_id CHAR(36) PRIMARY KEY, round_no BIGINT NOT NULL, offset_ms BIGINT NOT NULL,
                    payload MEDIUMTEXT NOT NULL
                ) ENGINE=InnoDB
                """);
            // Migrate only old installations, outside any run/payment transaction.
            for (String table:java.util.List.of("coint_gto_project_rules","coint_gto_project_cycles")) {
                boolean small;
                try (var r=s.executeQuery("SELECT payload FROM "+table+" WHERE 1=0")) {
                    small=r.getMetaData().getPrecision(1)<HubReactorRules.MAX_BYTES;
                }
                if (small) s.executeUpdate("ALTER TABLE "+table+" MODIFY payload MEDIUMTEXT NOT NULL");
            }
        }
    }

    record Version(long revision, HubReactorRules rules) {}
    record Result(Version current, int completed, String error) {}

    Version read(Connection db, boolean demo) throws SQLException {
        try (var q=db.prepareStatement("""
                SELECT revision,payload FROM coint_gto_project_rules WHERE hub_id=? AND demo=?
                ORDER BY revision DESC LIMIT 1
                """)) {
            q.setString(1,hub);
            q.setBoolean(2,demo);
            try (var r=q.executeQuery()) {
                return r.next() ? new Version(r.getLong(1),HubReactorRules.parse(r.getString(2)))
                        : new Version(0,HubReactorRules.defaults(demo));
            }
        }
    }

    // Older editors can still send all nine bills. Keep dormant cargo, effects and timers
    // from the locked revision, even if a client resets its entire draft to defaults.
    static HubReactorRules seasonEdit(HubReactorRules prior, HubReactorRules draft) {
        if (HubReactorExpedition.enabled() || prior.equals(draft)) return draft;
        var bills = new java.util.ArrayList<>(prior.bills());
        for (var stage : HubReactorChain.ALL) {
            if (HubReactorChain.reactorOnly() && stage!=HubReactorChain.REACTOR) continue;
            bills.set(stage.ordinal(), draft.bill(stage));
        }
        var values = new java.util.ArrayList<>(prior.values());
        for (int first : new int[]{HubReactorRules.POWER, HubReactorRules.TIMES}) {
            for (int i = first; i < first + 3; i++) values.set(i, draft.values().get(i));
        }
        return new HubReactorRules(values, bills, draft.phased());
    }

    Result edit(boolean demo, long expected, HubReactorRules draft, UUID actor) throws SQLException {
        return store.transaction(db -> {
            var active=store.read(db,draft!=null);
            if (active!=null && (!active.site.gui() || active.site.demo()!=demo)) active=null;
            int done=active==null ? 0 : active.phased() ? active.phase() : active.project.ordinal()+(active.complete()?1:0);
            var prior=read(db,demo);
            if (active == null && prior.revision() == 0)
                prior = new Version(0, prior.rules().aurora(demo).withResonance(demo,0));
            if (draft==null) return new Result(prior,done,"");
            if (prior.revision()!=expected) return new Result(prior,done,"Версия изменилась. Обновите данные.");
            var proposed=seasonEdit(prior.rules(),draft);
            if (prior.rules().phased()) {
                for (var row : prior.rules().bill(HubReactorChain.REACTOR))
                    if (row.resonance() && HubReactorMaterial.index(proposed.bill(HubReactorChain.REACTOR),row.ledgerKey())<0)
                        return new Result(prior,done,"Общую цель Умбры нельзя убрать из этапа");
            }
            if (!demo && (active == null || prior.rules().includesReactorCapsule()) && !proposed.includesReactorCapsule())
                return new Result(prior,done,"Для запуска реактора нужна термоядерная капсула LuV с каждого сервера.");
            if (prior.rules().equals(proposed)) return new Result(prior,done,"");
            if (active!=null) {
                String error=proposed.validate(active);
                if (HubReactorExpedition.enabled() && error.isEmpty() && active.gateBuilt())
                    error=HubReactorExpeditionStore.validate(db,active,proposed);
                if (!error.isEmpty()) return new Result(prior,done,error);
            }
            append(db, demo, expected, proposed, actor);
            return new Result(new Version(expected+1,proposed),done,"");
        });
    }

    static HubReactorRules launchRules(Version prior, boolean demo) {
        if (prior.revision()==0) return prior.rules().aurora(demo).withResonance(demo,0);
        return demo ? prior.rules() : prior.rules().forNewSeason(false);
    }

    void start(Connection db, boolean demo) throws SQLException {
        var prior = read(db, demo);
        var launch = launchRules(prior, demo).withResonance(demo,0);
        if (!launch.equals(prior.rules())) append(db, demo, prior.revision(), launch, new UUID(0, 0));
    }

    String bindResonance(UUID run, UUID actor) throws SQLException {
        return store.transaction(db -> {
            var active=store.read(db,true);
            if (active==null || !active.run.equals(run) || !active.phased() || active.complete())
                return "Нужен незавершённый девятиэтапный проект «Аврора»";
            boolean demo=active.site.demo();
            var prior=read(db,demo);
            try {
                var next=prior.rules().withResonance(demo,active.phase());
                if (prior.rules().equals(next)) return "Цели Умбры уже подключены";
                String issue=next.validate(active);
                if (!issue.isEmpty()) return issue;
                append(db,demo,prior.revision(),next,actor);
                return "Цели добавлены с этапа "+(active.phase()+1)+". Вклады сохранены.";
            } catch (IllegalArgumentException ex) { return ex.getMessage(); }
        });
    }

    // The unique revision key also handles concurrent edits before the first run exists.
    private void append(Connection db, boolean demo, long expected, HubReactorRules proposed, UUID actor)
            throws SQLException {
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_project_rules(hub_id,demo,revision,payload,author) VALUES(?,?,?,?,?)
                """)) {
            q.setString(1,hub);
            q.setBoolean(2,demo);
            q.setLong(3,expected+1);
            q.setString(4,proposed.serialize());
            q.setString(5,actor.toString());
            q.executeUpdate();
        }
    }

    // One schedule per reactor run and one snapshot per flight. Existing v1 cycles use their original defaults.
    record Cycle(long round, long offset, HubReactorRules rules) {}
    static Cycle cycle(Connection db, UUID id, boolean demo) throws SQLException {
        try (var q=db.prepareStatement("SELECT round_no,offset_ms,payload FROM coint_gto_project_cycles WHERE cycle_id=?")) {
            q.setString(1,id.toString());
            try (var r=q.executeQuery()) {
                return r.next() ? new Cycle(r.getLong(1),r.getLong(2),HubReactorRules.parse(r.getString(3)))
                        : new Cycle(0,0,HubReactorRules.defaults(demo));
            }
        }
    }
    static void pin(Connection db, UUID id, Cycle cycle) throws SQLException {
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_project_cycles(cycle_id,round_no,offset_ms,payload) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE round_no=VALUES(round_no),offset_ms=VALUES(offset_ms),payload=VALUES(payload)
                """)) {
            q.setString(1,id.toString());
            q.setLong(2,cycle.round());
            q.setLong(3,cycle.offset());
            q.setString(4,cycle.rules().serialize());
            q.executeUpdate();
        }
    }
}
