package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Delivery;
import static Crazer.cubeofinterest.cointcoregto.HubReactorQuota.*;

/** The only clock used for allowance changes is the shared DB clock. No server/session timezone dependency. */
final class HubReactorQuotaStore {
    private HubReactorQuotaStore() {}

    static void initialize(Connection db) throws SQLException {
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_daily (
                        project_id CHAR(36) NOT NULL, node_id VARCHAR(64) NOT NULL,
                        item_id VARCHAR(128) NOT NULL, actor CHAR(37) NOT NULL,
                        day_msk INT NOT NULL, account_id CHAR(37) NOT NULL,
                        paid INT NOT NULL, day_cap INT NOT NULL, rate_pct SMALLINT NOT NULL,
                        PRIMARY KEY(project_id,node_id,item_id,actor),
                        INDEX daily_window (project_id,node_id,day_msk)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    /** Polls read a single node's rolling counters. Each receipt reloads just its two keys under the run lock. */
    static HubReactorQuota read(Connection db,HubReactorPlan plan,String node,Delivery op) throws SQLException {
        if (plan==null || plan.site.demo() || node==null || plan.complete()) return null;
        int day;
        try (var s=db.createStatement(); var r=s.executeQuery("SELECT FLOOR((UNIX_TIMESTAMP()+10800)/86400)")) {
            if (!r.next()) throw new SQLException("Missing database clock");
            day=r.getInt(1);
        }
        return counters(db,plan,node,day,op);
    }

    static HubReactorQuota counters(Connection db,HubReactorPlan plan,String node,int day,Delivery op) throws SQLException {
        var result=new HubReactorQuota(plan.site.id(),node,day);
        String where=op==null ? "" : " AND item_id=? AND actor IN (?,?) FOR UPDATE";
        try (var q=db.prepareStatement("""
                SELECT item_id,actor,day_msk,account_id,paid,day_cap,rate_pct
                FROM coint_gto_project_daily WHERE project_id=? AND node_id=? AND day_msk>=?
                """+where)) {
            q.setString(1,result.stage.toString());
            q.setString(2,node);
            q.setInt(3,day-1);
            if (op!=null) {
                q.setString(4,op.requirement());
                q.setString(5,player(op.player()));
                q.setString(6,account(op.player(),op.author().team()));
            }
            try (var r=q.executeQuery()) {
                while (r.next()) {
                    if (r.getInt(3)>day) throw new SQLException("Project clock moved backwards");
                    result.counters.put(new Key(r.getString(2),r.getString(1)),
                            new Counter(r.getInt(3),r.getString(4),r.getInt(5),r.getInt(6),r.getInt(7)));
                }
            }
        }
        return result;
    }

    static int accept(Connection db,HubReactorPlan plan,Delivery op,HubReactorQuota delta) throws SQLException {
        if (delta==null) return plan.accept(op);
        int i=op.index(plan.rows);
        if (plan.site.paused() || i<0) return 0;
        var team=op.author().team();
        View quota=delta.view(op.player(),team,op.requirement(),plan.rows.get(i).goal(plan.side(op.node())));
        int amount=plan.accept(op,quota.left());
        if (amount==0) return 0;
        delta.credit(op.player(),team,op.requirement(),quota,amount);
        try (var q=db.prepareStatement("""
                INSERT INTO coint_gto_project_daily
                    (project_id,node_id,item_id,actor,day_msk,account_id,paid,day_cap,rate_pct)
                VALUES (?,?,?,?,?,?,?,?,?)
                ON DUPLICATE KEY UPDATE day_msk=VALUES(day_msk),account_id=VALUES(account_id),
                    paid=VALUES(paid),day_cap=VALUES(day_cap),rate_pct=VALUES(rate_pct)
                """)) {
            for (var entry:delta.counters.entrySet()) {
                var counter=entry.getValue();
                q.setString(1,delta.stage.toString());
                q.setString(2,delta.node);
                q.setString(3,entry.getKey().resource());
                q.setString(4,entry.getKey().actor());
                q.setInt(5,counter.day());
                q.setString(6,counter.account());
                q.setInt(7,counter.used());
                q.setInt(8,counter.limit());
                q.setInt(9,counter.percent());
                q.addBatch();
            }
            q.executeBatch();
        }
        return amount;
    }
}
