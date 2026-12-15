package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.Summary;

/** One immutable row per finished work period. The directory never fetches the recording blobs. */
final class HubReactorReplayStore {
    private static final String COLUMNS="start_ms,duration_ms,layout_id,demo,before_blocks,after_blocks,total_blocks";
    private static final String FROM=" FROM coint_gto_project_replay WHERE hub_id=? AND run_id=?";
    private static final int SEASON_MS=60_000, STEP_MS=50;
    private final String hub;
    private final HubReactorStore.Connections connections;
    private volatile boolean ready;

    HubReactorReplayStore(String hub,HubReactorStore.Connections connections) {
        this.hub=hub;
        this.connections=connections;
    }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_replay (
                      hub_id VARCHAR(64) NOT NULL, run_id CHAR(36) NOT NULL,
                      start_ms BIGINT NOT NULL, duration_ms INT NOT NULL,
                      layout_id INT NOT NULL, demo BOOLEAN NOT NULL,
                      before_blocks INT NOT NULL, after_blocks INT NOT NULL, total_blocks INT NOT NULL,
                      payload MEDIUMBLOB NOT NULL,
                      PRIMARY KEY (hub_id,run_id,start_ms)
                    ) ENGINE=InnoDB
                    """);
        }
        ready=true;
    }

    private void scope(PreparedStatement p,UUID run) throws SQLException {
        p.setString(1,hub);
        p.setString(2,run.toString());
    }

    void save(UUID run,HubReactorReplay clip) throws SQLException {
        var s=clip.summary();
        byte[] payload=clip.encode();
        try (var db=connections.open()) {
            initialize(db);
            try (var p=db.prepareStatement("INSERT INTO coint_gto_project_replay (hub_id,run_id,"+COLUMNS+
                    ",payload) VALUES (?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE start_ms=VALUES(start_ms)")) {
                scope(p,run);
                p.setLong(3,s.start());
                p.setInt(4,s.duration());
                p.setInt(5,s.layout());
                p.setBoolean(6,s.demo());
                p.setInt(7,s.before());
                p.setInt(8,s.after());
                p.setInt(9,s.total());
                p.setBytes(10,payload);
                p.executeUpdate();
            }
        }
    }

    private static Summary summary(ResultSet r) throws SQLException {
        return new Summary(r.getLong(1),r.getInt(2),r.getInt(3),r.getBoolean(4),r.getInt(5),r.getInt(6),r.getInt(7));
    }

    private List<Summary> summaries(Connection db,UUID run,long before,int limit) throws SQLException {
        try (var p=db.prepareStatement("SELECT "+COLUMNS+FROM+" AND start_ms<? ORDER BY start_ms DESC LIMIT ?")) {
            scope(p,run);
            p.setLong(3,before==0?Long.MAX_VALUE:before);
            p.setInt(4,limit);
            try (var r=p.executeQuery()) {
                var entries=new ArrayList<Summary>();
                while (r.next()) entries.add(summary(r));
                return List.copyOf(entries);
            }
        }
    }

    List<Summary> list(UUID run,long before) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            return summaries(db,run,before,HubReactorReplayNetwork.PAGE);
        }
    }

    Summary latest(UUID run) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            var list=summaries(db,run,0,1);
            return list.isEmpty()?null:list.get(0);
        }
    }

    private HubReactorReplay read(Connection db,UUID run,long start) throws SQLException {
        try (var p=db.prepareStatement("SELECT "+COLUMNS+",payload"+FROM+" AND start_ms=? AND LENGTH(payload)<=?")) {
            scope(p,run);
            p.setLong(3,start);
            p.setInt(4,HubReactorReplay.MAX_BYTES);
            try (var r=p.executeQuery()) {
                if (!r.next()) return null;
                var clip=HubReactorReplay.decode(r.getBytes(8));
                if (!clip.summary().equals(summary(r))) throw new SQLException("Incorrect construction replay index");
                return clip;
            }
        }
    }

    HubReactorReplay read(UUID run,long start) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            return read(db,run,start);
        }
    }

    /** Give each shift screen time proportional to the number of blocks added. Never merge different hulls. */
    HubReactorReplay season(UUID run) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            var rows=new ArrayList<Summary>();
            int blocks=0;
            // Each contributing period adds at least one cell. Stop at a dismantle or a different binding.
            for (var s:summaries(db,run,0,40_000)) {
                if (!rows.isEmpty()) {
                    var newer=rows.get(rows.size()-1);
                    if (s.layout()!=newer.layout() || s.demo()!=newer.demo() || s.after()>newer.before()) break;
                }
                if (s.after()<=s.before()) continue;
                blocks+=s.after()-s.before();
                rows.add(s);
                if (s.before()==0) break;
            }
            if (rows.isEmpty()) return null;
            Collections.reverse(rows);
            long start=rows.get(0).start();
            var frames=new ArrayList<HubReactorBuildView>();
            int prior=0,ms=0;
            for (var s:rows) {
                int end=prior+s.after()-s.before();
                if ((long)ms*blocks<(long)end*SEASON_MS || end==blocks) {
                    var source=read(db,run,s.start());
                    if (source==null) return null;
                    while ((long)ms*blocks<(long)end*SEASON_MS) {
                        long position=(long)ms*blocks-(long)prior*SEASON_MS;
                        int local=(int)(position*s.duration()/((long)(end-prior)*SEASON_MS));
                        frames.add(HubReactorReplay.timed(source.at(local),start+ms,false));
                        ms+=STEP_MS;
                    }
                    if (end==blocks)
                        frames.add(HubReactorReplay.timed(source.at(s.duration()),start+SEASON_MS,true));
                }
                prior=end;
            }
            return new HubReactorReplay(start,SEASON_MS,frames);
        }
    }
}
