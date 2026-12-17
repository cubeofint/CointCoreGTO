package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Cargo;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.*;

/** The short-lived crane feed can be purged independently of this index into permanent receipts. */
final class HubReactorZenithStore {
    private final HubReactorStore.Connections connections;

    HubReactorZenithStore(HubReactorStore.Connections connections) { this.connections=connections; }

    static void initialize(Connection db) throws SQLException {
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_zenith_cargo (
                        arrival_id BIGINT NOT NULL PRIMARY KEY, operation_id CHAR(36) NOT NULL UNIQUE,
                        run_id CHAR(36) NOT NULL, player_uuid CHAR(36) NOT NULL,
                        side TINYINT NOT NULL, stage_key VARCHAR(32) NOT NULL, resource_id VARCHAR(128) NOT NULL,
                        INDEX zenith_player (run_id,player_uuid,arrival_id)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    // Only the writer calls this, once inside the transaction that credits this exact receipt.
    static void record(Connection db,HubReactorPlan plan,Delivery op,long sequence) throws SQLException {
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_zenith_cargo
                (arrival_id,operation_id,run_id,player_uuid,side,stage_key,resource_id) VALUES (?,?,?,?,?,?,?)
                """)) {
            q.setLong(1,sequence);
            q.setString(2,op.id().toString());
            q.setString(3,plan.run.toString());
            q.setString(4,op.player().toString());
            q.setInt(5,plan.side(op.node()));
            q.setString(6,plan.project.key);
            q.setString(7,op.item());
            q.executeUpdate();
        }
    }

    // The crane feed only retains one hour. Read the original credited Zenith receipts so a
    // quiet planet or a restarted hub can still show its last shipment from the preceding shift.
    List<HubReactorFreightStore.Arrival> lastFlights(UUID run,HubReactorChain project,HubReactorShift shift) throws SQLException {
        var result=new ArrayList<HubReactorFreightStore.Arrival>(2);
        try (var db=connections.open(); var q=db.prepareStatement("""
                SELECT z.arrival_id,a.player_name,z.resource_id,d.accepted,
                       d.recorded_at >= FROM_UNIXTIME(?)
                FROM coint_gto_zenith_cargo z
                JOIN coint_gto_reactor_delivery d ON d.operation_id=z.operation_id AND d.player_uuid=z.player_uuid
                JOIN coint_gto_reactor_authors a ON a.operation_id=z.operation_id
                WHERE z.run_id=? AND z.stage_key=? AND z.side=? AND d.accepted>0
                  AND d.recorded_at < FROM_UNIXTIME(?)
                ORDER BY z.arrival_id DESC LIMIT 1
                """)) {
            q.setLong(1,shift.previousStart()/1000);
            q.setString(2,run.toString());
            q.setString(3,project.key);
            q.setLong(5,shift.start()/1000);
            for (int side=0;side<2;side++) {
                q.setInt(4,side);
                try (var row=q.executeQuery()) {
                    if (row.next() && row.getBoolean(5))
                        result.add(new HubReactorFreightStore.Arrival(row.getLong(1),project,side,
                                row.getString(2),row.getString(3),row.getInt(4)));
                }
            }
        }
        return List.copyOf(result);
    }

    private static ArrayList<Cargo> mine(Connection db,UUID run,UUID player,long before) throws SQLException {
        var list=new ArrayList<Cargo>();
        try (var q=db.prepareStatement("""
                SELECT z.arrival_id,z.side,z.stage_key,a.player_name,a.team_name,z.resource_id,d.accepted,
                       UNIX_TIMESTAMP(d.recorded_at)*1000
                FROM coint_gto_zenith_cargo z
                JOIN coint_gto_reactor_delivery d ON d.operation_id=z.operation_id AND d.player_uuid=z.player_uuid
                JOIN coint_gto_reactor_authors a ON a.operation_id=z.operation_id
                WHERE z.run_id=? AND z.player_uuid=? AND z.arrival_id<? AND d.accepted>0
                ORDER BY z.arrival_id DESC LIMIT ?
                """)) {
            q.setString(1,run.toString());
            q.setString(2,player.toString());
            q.setLong(3,before==0?Long.MAX_VALUE:before);
            q.setInt(4,PAGE+1);
            try (var r=q.executeQuery()) {
                while (r.next()) list.add(new Cargo(r.getLong(1),r.getInt(2),HubReactorFreightStore.project(r.getString(3)),
                        r.getString(4),r.getString(5),r.getString(6),r.getInt(7),r.getLong(8)));
            }
        }
        return list;
    }

    private static final long DAY=86_400_000L, MSK=10_800_000L;
    static int day(long now) { return (int)((now+MSK)/DAY); }

    /** The first time bucket establishes a baseline. Never extrapolate a single bulk deposit. */
    static final class Totals {
        int paid,network,recent,baseline;
        long first=Long.MAX_VALUE,last;
        void add(long now,long time,int amount,boolean me) {
            paid+=amount;
            if (me) network+=amount;
            if (time<now-1_800_000L || time>now) return;
            recent+=amount;
            if (time<first) { first=time; baseline=amount; }
            else if (time==first) baseline+=amount;
            last=Math.max(last,time);
        }
        long forecast(long now,int remaining,HubReactorQuota.View quota) {
            if (quota==null || quota.left()==0 || remaining<quota.left() || recent<=baseline
                    || last-first<3000 || now-last>300_000) return 0;
            return now+Math.max(1,(now-first)*quota.left()/(recent-baseline));
        }
    }

    private record Key(String actor,String item) {}
    private record Daily(UUID stage,String node,long now,long volume,Map<String,Integer> delivered,HubReactorQuota quota,
                         Map<Key,Integer> personal,Map<Key,Totals> groups) {}
    // Only accessed by the single archive reader. All open panels on the same node share this projection.
    private Daily cached;

    private static String requirement(HubReactorPlan plan,String item) throws SQLException {
        int index=plan.index(item);
        if (index<0) throw new SQLException("Unknown project requirement");
        return plan.rows.get(index).ledgerKey();
    }

    private Daily daily(Connection db,HubReactorPlan plan,String node,long now) throws SQLException {
        int day=day(now);
        long volume=0;
        int side=plan.side(node);
        for (int i=0;i<plan.rows.size();i++) volume+=plan.total(side,i);
        // Share hot reads for 4s. Without new receipts the only change is the rolling pace window.
        if (cached!=null && cached.stage.equals(plan.site.id()) && cached.node.equals(node)
                && day(cached.now)==day && now>=cached.now
                && now-cached.now<(volume==cached.volume?30_000:4000)) return cached;
        // The game thread can still be one poll behind. Calculate the node balance in the same
        // repeatable-read snapshot as the daily counters, using the existing reactor_totals index.
        var delivered=new HashMap<String,Integer>();
        try (var q=db.prepareStatement("""
                SELECT item_id,SUM(accepted) FROM coint_gto_reactor_delivery
                WHERE project_id=? AND node_id=? AND accepted>0 GROUP BY item_id
                """)) {
            q.setString(1,plan.site.id().toString());
            q.setString(2,node);
            try (var r=q.executeQuery()) {
                while (r.next()) delivered.merge(requirement(plan,r.getString(1)),r.getInt(2),Integer::sum);
            }
        }
        var personal=new HashMap<Key,Integer>();
        var groups=new HashMap<Key,Totals>();
        try (var q=db.prepareStatement("""
                SELECT d.player_uuid,a.team_id,d.item_id,d.accepted,UNIX_TIMESTAMP(d.recorded_at)*1000,
                       z.operation_id IS NOT NULL
                FROM coint_gto_reactor_delivery d
                LEFT JOIN coint_gto_reactor_authors a ON a.operation_id=d.operation_id
                LEFT JOIN coint_gto_zenith_cargo z ON z.operation_id=d.operation_id
                WHERE d.project_id=? AND d.node_id=? AND d.accepted>0 AND d.recorded_at>=FROM_UNIXTIME(?)
                """)) {
            q.setString(1,plan.site.id().toString());
            q.setString(2,node);
            q.setLong(3,(day*DAY-MSK)/1000);
            try (var r=q.executeQuery()) {
                while (r.next()) {
                    String player=r.getString(1),team=r.getString(2),item=requirement(plan,r.getString(3));
                    int amount=r.getInt(4);
                    personal.merge(new Key(player,item),amount,Integer::sum);
                    var group=new Key(team==null?"p"+player:"t"+team,item);
                    groups.computeIfAbsent(group,k->new Totals()).add(now,r.getLong(5),amount,r.getBoolean(6));
                }
            }
        }
        var quota=plan.site.demo()?null:HubReactorQuotaStore.counters(db,plan,node,day,null);
        long accepted=delivered.values().stream().mapToLong(Integer::longValue).sum();
        return cached=new Daily(plan.site.id(),node,now,accepted,delivered,quota,personal,groups);
    }

    private List<Goal> goals(Connection db,HubReactorPlan plan,String node,int side,UUID player,Author author,long now)
            throws SQLException {
        var today=daily(db,plan,node,now);
        String account=HubReactorQuota.account(player,author.team());
        var result=new ArrayList<Goal>();
        int phase=plan.phase();
        for (int i=0;i<plan.rows.size();i++) {
            var row=plan.rows.get(i);
            if (row.resonance() || phase>=0 && row.phase().ordinal()!=phase) continue;
            String item=row.ledgerKey();
            var totals=today.groups.getOrDefault(new Key(account,item),new Totals());
            int personal=today.personal.getOrDefault(new Key(player.toString(),item),0);
            int remaining=row.goal(side)-today.delivered.getOrDefault(item,0);
            var quota=today.quota==null?null:today.quota.view(player,author.team(),item,row.goal(side));
            long eta=plan.site.paused()?0:totals.forecast(now,remaining,quota);
            result.add(new Goal(row.id(),personal,totals.paid,totals.network,remaining,quota,eta));
        }
        return result;
    }

    /** null node = lightweight lobby. null author on a game node = team service unavailable. */
    Panel read(HubReactorPlan plan,String node,UUID player,Author author,long before) throws SQLException {
        int side=node==null?-1:plan.side(node);
        boolean ready=side>=0 && author!=null;
        try (Connection db=connections.open()) {
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setAutoCommit(false);
            long now;
            try (var s=db.createStatement(); var r=s.executeQuery("SELECT UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000")) {
                if (!r.next()) throw new SQLException("Missing database clock");
                now=r.getLong(1);
            }
            var mine=mine(db,plan.run,player,before);
            boolean more=mine.size()>PAGE;
            if (more) mine.remove(PAGE);
            var goals=ready?goals(db,plan,node,side,player,author,now):List.<Goal>of();
            db.commit();
            return new Panel(side,ready?author.teamName():"",now,plan.site.demo(),ready,mine,more,goals,Ports.EMPTY);
        }
    }
}
