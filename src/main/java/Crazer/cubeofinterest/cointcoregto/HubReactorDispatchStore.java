package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;

/** A lobby pulse is optional telemetry, outside the receipt transaction. Only two rows per hub.
 * Clock differences between hosts do not affect phase tracking: age is measured by MariaDB. */
final class HubReactorDispatchStore {
    private final String hub;
    private final HubReactorStore.Connections connections;
    private final HubReactorFreightStore freight;
    private boolean ready;

    HubReactorDispatchStore(String hub,HubReactorStore.Connections connections,HubReactorFreightStore freight) {
        this.hub=hub;
        this.connections=connections;
        this.freight=freight;
    }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_dispatch (
                        hub_id VARCHAR(64) NOT NULL, side TINYINT NOT NULL, run_id CHAR(36) NOT NULL,
                        dock BOOLEAN NOT NULL, first_id BIGINT NOT NULL, last_id BIGINT NOT NULL,
                        elapsed_ms INT NOT NULL, waiting_id BIGINT NOT NULL, preview BOOLEAN NOT NULL,
                        updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        PRIMARY KEY(hub_id,side)
                    ) ENGINE=InnoDB
                    """);
        }
        ready=true;
    }

    void publish(UUID run,Lane normal,Lane expert,long capturedNanos) throws SQLException {
        try (Connection db=connections.open()) {
            initialize(db);
            try (var p=db.prepareStatement("""
                    INSERT INTO coint_gto_project_dispatch
                        (hub_id,side,run_id,dock,first_id,last_id,elapsed_ms,waiting_id,preview)
                    VALUES (?,0,?,?,?,?,?,?,?),(?,1,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE run_id=VALUES(run_id),dock=VALUES(dock),first_id=VALUES(first_id),
                        last_id=VALUES(last_id),elapsed_ms=VALUES(elapsed_ms),waiting_id=VALUES(waiting_id),
                        preview=VALUES(preview),updated_at=CURRENT_TIMESTAMP(3)
                    """)) {
                long delay=Math.max(0,(System.nanoTime()-capturedNanos)/1_000_000);
                if (delay>=5000) return;
                int index=1;
                for (var lane:new Lane[]{normal,expert}) {
                    p.setString(index++,hub);
                    p.setString(index++,run.toString());
                    p.setBoolean(index++,lane.dock());
                    p.setLong(index++,lane.first());
                    p.setLong(index++,lane.last());
                    p.setInt(index++,lane.active()?Math.min(END-1,lane.position(delay)):0);
                    p.setLong(index++,lane.waiting());
                    p.setBoolean(index++,lane.preview());
                }
                p.executeUpdate();
            }
        }
    }

    record Sample(Panel panel, long capturedNanos) {
        Flights flights() {
            return Flights.from(panel, Math.max(0, System.nanoTime() - capturedNanos) / 1_000_000);
        }
    }

    Sample read(UUID run, boolean manifest) throws SQLException {
        try (Connection db=connections.open()) {
            initialize(db);
            Lane[] lanes=new Lane[2];
            try (var p=db.prepareStatement("""
                    SELECT side,dock,first_id,last_id,elapsed_ms,waiting_id,preview,
                        TIMESTAMPDIFF(MICROSECOND,updated_at,CURRENT_TIMESTAMP(3)) DIV 1000
                    FROM coint_gto_project_dispatch WHERE hub_id=? AND run_id=?
                    """)) {
                p.setString(1,hub);
                p.setString(2,run.toString());
                try (var r=p.executeQuery()) {
                    while (r.next()) {
                        int side=r.getInt(1);
                        long age=r.getLong(8);
                        if (side<0 || side>1 || age<0 || age>14000) continue;
                        long first=r.getLong(3);
                        boolean preview=r.getBoolean(7);
                        int elapsed=first>0 || preview?(int)Math.min(END-1,age+r.getInt(5)):0;
                        lanes[side]=new Lane(r.getBoolean(2),first,r.getLong(4),elapsed,r.getLong(6),preview);
                    }
                }
            }
            boolean online=lanes[0]!=null && lanes[1]!=null;
            if (!online) lanes[0]=lanes[1]=IDLE;
            long captured=System.nanoTime();
            if (!manifest) return new Sample(new Panel(online,lanes[0],lanes[1],List.of()),captured);
            // Keep the first manifest line of each active load in view even during a burst.
            // LIMIT is applied before the union, using the existing (run_id,arrival_id) cursor.
            String fields="SELECT arrival_id,side,stage_key,player_name,"+(freight.teams()?"team_name":"''")+
                    ",resource_id,accepted,UNIX_TIMESTAMP(recorded_at)*1000 FROM coint_gto_project_freight "+
                    "WHERE run_id=? AND recorded_at >= CURRENT_TIMESTAMP(3) - INTERVAL 1 HOUR ";
            var entries=new ArrayList<Cargo>();
            try (var p=db.prepareStatement("("+fields+" ORDER BY arrival_id DESC LIMIT "+HISTORY+
                    ") UNION ("+fields+" AND arrival_id IN (?,?)) ORDER BY arrival_id DESC")) {
                p.setString(1,run.toString());
                p.setString(2,run.toString());
                p.setLong(3,lanes[0].first());
                p.setLong(4,lanes[1].first());
                try (var r=p.executeQuery()) {
                    while (r.next()) entries.add(new Cargo(r.getLong(1),r.getInt(2),
                            HubReactorFreightStore.project(r.getString(3)),r.getString(4),r.getString(5),
                            r.getString(6),r.getInt(7),r.getLong(8)));
                }
            }
            return new Sample(new Panel(online,lanes[0],lanes[1],entries),captured);
        }
    }
}
