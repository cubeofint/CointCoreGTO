package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRules.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

/** Only used on the project worker. Every writer takes the same run lock as a Zenith delivery. */
final class HubResonanceStore {
    private final HubReactorStore store;
    private final String hub;
    HubResonanceStore(HubReactorStore store,String hub) { this.store=store; this.hub=hub; }

    static void initialize(Connection db) throws SQLException {
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_umbra_tools (
                        run_id CHAR(36) NOT NULL, player_uuid CHAR(36) NOT NULL,
                        xp INT NOT NULL, shards INT NOT NULL, forged BOOLEAN NOT NULL,
                        PRIMARY KEY(run_id,player_uuid)
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_resonance (
                        hub_id VARCHAR(64) PRIMARY KEY, revision BIGINT NOT NULL DEFAULT 0,
                        times_msk VARCHAR(48) NOT NULL, minutes_open INT NOT NULL, factors VARCHAR(48) NOT NULL,
                        control_run CHAR(36) NOT NULL DEFAULT '', forced_start BIGINT NOT NULL DEFAULT 0,
                        forced_end BIGINT NOT NULL DEFAULT 0, skip_until BIGINT NOT NULL DEFAULT 0,
                        ready_until BIGINT NOT NULL DEFAULT 0
                    ) ENGINE=InnoDB
                    """);
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_resonance_miners (
                        run_id CHAR(36) NOT NULL, event_ms BIGINT NOT NULL, player_uuid CHAR(36) NOT NULL,
                        player_name VARCHAR(32) CHARACTER SET utf8mb4 NOT NULL,
                        last_ms BIGINT NOT NULL, crystals INT NOT NULL, fraction INT NOT NULL, phase_no INT NOT NULL,
                        PRIMARY KEY(run_id,event_ms,player_uuid), INDEX by_player(run_id,player_uuid,last_ms)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    record Options(long revision,HubResonanceRules rules,long now,long forced,long until,long stopped,long ready) {
        Window window(boolean demo,long clock) { return rules.window(clock,demo,forced,until,stopped); }
    }
    record Miner(String name,int total,long last,int fraction,int phase) {}
    record Board(long start,Map<UUID,Miner> players) {
        int total() { return players.values().stream().mapToInt(Miner::total).sum(); }
    }
    record Snapshot(UUID run,Options options,Board board,HubGateStore.Board gate) {}
    private UUID gateRun;
    private HubGateStore.Board cached;
    record Hit(HubReactorPlan plan,Miner miner,int amount,String message,Profile profile) {
        Hit(String error) { this(null,null,0,error,null); }
    }

    private static long now(Connection db) throws SQLException {
        try (var s=db.createStatement();var r=s.executeQuery("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000")) {
            if (!r.next()) throw new SQLException("Missing clock");
            return r.getLong(1);
        }
    }

    private Options options(Connection db,UUID run,boolean lock) throws SQLException {
        try (var q=db.prepareStatement("SELECT * FROM coint_gto_resonance WHERE hub_id=?"+(lock?" FOR UPDATE":""))) {
            q.setString(1,hub);
            try (var r=q.executeQuery()) {
                if (r.next()) {
                    boolean same=run!=null && run.toString().equals(r.getString("control_run"));
                    var rules=parse(r.getString("times_msk"),r.getString("minutes_open"),r.getString("factors"));
                    if(r.getLong("revision")==0 && rules.starts().equals(java.util.List.of(840,1200)) && rules.minutes()==30)
                        rules=new HubResonanceRules(DEFAULT.starts(),DEFAULT.minutes(),rules.tenths());
                    return new Options(r.getLong("revision"),rules,
                            now(db),same?r.getLong("forced_start"):0,same?r.getLong("forced_end"):0,
                            same?r.getLong("skip_until"):0,r.getLong("ready_until"));
                }
            }
        }
        return new Options(0,DEFAULT,now(db),0,0,0,0);
    }

    private void heartbeat(Connection db,boolean ready) throws SQLException {
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_resonance(hub_id,times_msk,minutes_open,factors,ready_until)
                VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE ready_until=VALUES(ready_until)
                """)) {
            q.setString(1,hub); q.setString(2,DEFAULT.times()); q.setInt(3,DEFAULT.minutes());
            q.setString(4,DEFAULT.factors()); q.setLong(5,ready?now(db)+30_000:0); q.executeUpdate();
        }
    }

    Snapshot poll(UUID run,Boolean ready,boolean stats) throws SQLException {
        return store.transaction(db -> {
            if (ready!=null) heartbeat(db,ready);
            var options=options(db,run,false);
            cached=HubGateStore.read(db,run,java.util.Objects.equals(gateRun,run)?cached:null);
            gateRun=run;
            return new Snapshot(run,options,run==null || !stats?null:board(db,run),cached);
        });
    }

    private static Board board(Connection db,UUID run) throws SQLException {
        var miners=new LinkedHashMap<UUID,Miner>();
        long start=0;
        try (var q=db.prepareStatement("""
                SELECT * FROM coint_gto_resonance_miners
                WHERE run_id=? AND event_ms=(SELECT MAX(event_ms) FROM coint_gto_resonance_miners WHERE run_id=?)
                ORDER BY crystals DESC,last_ms,player_uuid
                """)) {
            q.setString(1,run.toString()); q.setString(2,run.toString());
            try (var r=q.executeQuery()) {
                while (r.next()) {
                    start=r.getLong("event_ms");
                    miners.put(UUID.fromString(r.getString("player_uuid")),miner(r));
                }
            }
        }
        return new Board(start,miners);
    }

    private static Miner miner(java.sql.ResultSet r) throws SQLException {
        return new Miner(r.getString("player_name"),r.getInt("crystals"),r.getLong("last_ms"),
                r.getInt("fraction"),r.getInt("phase_no"));
    }

    String save(long revision,HubResonanceRules rules) throws SQLException {
        return store.transaction(db -> {
            var plan=store.read(db,true);
            var o=options(db,plan==null?null:plan.run,true);
            if (o.revision()!=revision) return "Настройки изменились, откройте редактор заново";
            if (plan!=null && !plan.site.demo() &&
                    (o.window(false,o.now()).open(o.now()) || rules.window(o.now(),false,0,0,0).open(o.now())))
                return "Изменяйте расписание между открытиями. Текущее время попадает в один из интервалов";
            try (var q=db.prepareStatement("""
                    UPDATE coint_gto_resonance SET revision=revision+1,times_msk=?,minutes_open=?,factors=?
                    WHERE hub_id=? AND revision=?
                    """)) {
                q.setString(1,rules.times());q.setInt(2,rules.minutes());q.setString(3,rules.factors());
                q.setString(4,hub);q.setLong(5,revision);
                return q.executeUpdate()==1?"Настройки сохранены · "+rules.times()+" МСК":"Дождитесь подключения хаба";
            }
        });
    }

    String control(UUID run,int minutes) throws SQLException {
        return store.transaction(db -> {
            var plan=store.read(db,true);
            if (plan==null || !plan.run.equals(run)) return "Проект изменился";
            var o=options(db,run,true);
            var w=o.window(plan.site.demo(),o.now());
            if (minutes>0 && (!plan.site.demo() || minutes>120)) return "Ручной запуск только в демо, 1–120 минут";
            if (minutes>0 && (plan.site.paused() || plan.resonanceIndex()<0 || plan.remaining(0,plan.resonanceIndex())==0))
                return "Проверьте этап, цель Умбры и паузу";
            if (minutes>0 && w.open(o.now())) return "Врата уже открыты";
            if (minutes==0 && !w.open(o.now()) && !w.charging(o.now())) return "Врата уже закрыты";
            try (var q=db.prepareStatement("""
                    UPDATE coint_gto_resonance SET control_run=?,forced_start=?,forced_end=?,skip_until=? WHERE hub_id=?
                    """)) {
                q.setString(1,run.toString());q.setLong(2,minutes>0?o.now():0);
                q.setLong(3,minutes>0?o.now()+minutes*MINUTE:0);
                q.setLong(4,minutes>0?0:w.end());q.setString(5,hub);
                if (q.executeUpdate()!=1) return "Дождитесь подключения хаба";
                return minutes==0?"Врата закрыты до следующего открытия":"Открытие на "+minutes+" мин.";
            }
        });
    }

    private static Profile profile(Connection db,UUID run,UUID id,boolean lock) throws SQLException {
        try (var q=db.prepareStatement("SELECT xp,shards,forged FROM coint_gto_umbra_tools WHERE run_id=? AND player_uuid=?"
                +(lock?" FOR UPDATE":""))) {
            q.setString(1,run.toString());q.setString(2,id.toString());
            try (var r=q.executeQuery()) {
                return r.next()?new Profile(r.getInt(1),r.getInt(2),r.getBoolean(3)):Profile.START;
            }
        }
    }

    private static void writeProfile(Connection db,UUID run,UUID id,Profile profile) throws SQLException {
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_umbra_tools(run_id,player_uuid,xp,shards,forged) VALUES(?,?,?,?,?)
                ON DUPLICATE KEY UPDATE xp=VALUES(xp),shards=VALUES(shards),forged=VALUES(forged)
                """)) {
            q.setString(1,run.toString());q.setString(2,id.toString());
            q.setInt(3,profile.xp());q.setInt(4,profile.shards());q.setBoolean(5,profile.forged());
            q.executeUpdate();
        }
    }

    Profile tool(UUID run,UUID id,boolean forge) throws SQLException {
        return store.transaction(db->{
            if (forge) {
                var plan=store.read(db,true);
                if (plan==null || !plan.run.equals(run)) return null;
            }
            Profile p=profile(db,run,id,forge);
            if (!forge || !p.canForge()) return p;
            var crafted=p.forge();
            writeProfile(db,run,id,crafted);
            return crafted;
        });
    }

    Profile sphere(UUID run,int phase,long event,UUID id) throws SQLException {
        return store.transaction(db->{
            var plan=store.read(db,true);
            if(plan==null || !plan.run.equals(run) || plan.site.paused() || plan.phase()!=phase) return null;
            var options=options(db,run,true);
            var window=options.window(plan.site.demo(),options.now());
            if(window.start()!=event || !window.open(options.now()) || options.ready()<=options.now())return null;
            var tool=profile(db,run,id,true);
            if(!tool.forged() || tool.nextXp()<0)return null;
            var result=new Profile(tool.xp()+1,tool.shards(),true);
            writeProfile(db,run,id,result);
            return result;
        });
    }

    Hit mine(UUID run,int expectedPhase,long event,UUID id,String name,int active,Score score,
             HubResonanceSession.Boost boost) throws SQLException {
        if (!score.success()) return new Hit("Слишком мало попаданий");
        return store.transaction(db -> {
            var plan=store.read(db,true);
            if (plan==null || !plan.run.equals(run) || plan.site.paused() || plan.phase()!=expectedPhase)
                return new Hit("Этап изменился или приостановлен");
            int index=plan.resonanceIndex();
            if (index<0 || plan.remaining(0,index)<=0) return new Hit("Цель этапа уже собрана");
            if (!plan.site.demo() && HubGateStore.total(db,run)<HubGateStore.GOAL) return new Hit("Врата ремонтируются");
            var o=options(db,run,true);
            var w=o.window(plan.site.demo(),o.now());
            if (w.start()!=event || !w.open(o.now()) || o.ready()<=o.now()) return new Hit("Врата закрыты");
            int carry=0, personal=0;
            try (var q=db.prepareStatement("""
                    SELECT * FROM coint_gto_resonance_miners WHERE run_id=? AND player_uuid=?
                    ORDER BY last_ms DESC LIMIT 1 FOR UPDATE
                    """)) {
                q.setString(1,run.toString());q.setString(2,id.toString());
                try (var r=q.executeQuery()) {
                    if (r.next()) {
                        var prev=miner(r);
                        if (prev.last()+MIN_INTERVAL>o.now()) return new Hit("Предыдущая серия уже учтена");
                        if (r.getLong("event_ms")==event) {
                            personal=prev.total();
                            if (prev.phase()==expectedPhase) carry=prev.fraction();
                        }
                    }
                }
            }
            var tool=profile(db,run,id,true);
            var yield=o.rules().yieldFor(active,carry,plan.remaining(0,index),tool.bonus()+score.bonus(),boost);
            var earned=tool.earn(yield.paid(),score);
            writeProfile(db,run,id,earned);
            var author=new Author(name,null,"");
            var op=new Delivery(UUID.randomUUID(),run,id,hub,HubReactorMaterial.RESONANCE,yield.paid(),
                    author,plan.rows.get(index).ledgerKey(),"");
            plan.creditResonance(index,yield.paid());
            store.recordDelivery(db,plan,op,yield.paid(),true);
            var current=new Miner(author.name(),personal+yield.paid(),o.now(),yield.carry(),expectedPhase);
            try (var q=db.prepareStatement("""
                    INSERT INTO coint_gto_resonance_miners
                    (run_id,event_ms,player_uuid,player_name,last_ms,crystals,fraction,phase_no)
                    VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE player_name=VALUES(player_name),
                    last_ms=VALUES(last_ms),crystals=VALUES(crystals),fraction=VALUES(fraction),phase_no=VALUES(phase_no)
                    """)) {
                q.setString(1,run.toString());q.setLong(2,event);q.setString(3,id.toString());q.setString(4,current.name());
                q.setLong(5,o.now());q.setInt(6,current.total());q.setInt(7,current.fraction());q.setInt(8,expectedPhase);
                q.executeUpdate();
            }
            return new Hit(plan,current,yield.paid(),"",earned);
        });
    }
}
