package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

/** Separately accounted, but serialized by the same run lock and player receipt as a delivery. */
final class HubGateStore {
    static final int GOAL=10_000;
    static final String PREFIX="cointcoregto:gate_repair/";
    static final List<String> PARTS=List.of("electric_motor","electric_pump","electric_piston","conveyor_module",
            "robot_arm","emitter","sensor","field_generator");
    static final List<String> ERAS=List.of("hv","ev","iv","luv","zpm","uv","uhv","uev","uiv","uxv","opv","max");

    static int multiplier(String era) {
        return switch(ERAS.indexOf(era)) { case -1->0; case 0->1; case 1->2; default->4; };
    }
    static String itemPrefix(String era) {
        return ("max".equals(era)?"gtocore:":"gtceu:")+era+"_";
    }
    static int value(String item) {
        for (String era:ERAS) {
            String key=itemPrefix(era);
            if(item.startsWith(key) && PARTS.contains(item.substring(key.length()))) return multiplier(era);
        }
        return 0;
    }
    static int count(int total,int offered,int factor) {
        if(factor<=0 || total<0 || total>=GOAL || offered<1)return 0;
        return Math.min(offered,(GOAL-total+factor-1)/factor);
    }
    static boolean repair(Delivery delivery) { return delivery.requirement().startsWith(PREFIX); }

    static void initialize(Connection db) throws SQLException {
        try(var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_gate_repair (
                        seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, op CHAR(36) NOT NULL UNIQUE,
                        run_id CHAR(36) NOT NULL,node_id VARCHAR(64) NOT NULL,player_uuid CHAR(36) NOT NULL,
                        player_name VARCHAR(32) CHARACTER SET utf8mb4 NOT NULL,
                        team_id CHAR(36),team_name VARCHAR(64) CHARACTER SET utf8mb4 NOT NULL,leader CHAR(36),
                        item_id VARCHAR(128) NOT NULL,requested INT NOT NULL,accepted INT NOT NULL,points INT NOT NULL,
                        INDEX gate_run(run_id,seq)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    static int total(Connection db,UUID run) throws SQLException {
        try(var q=db.prepareStatement("SELECT COALESCE(SUM(points),0) FROM coint_gto_gate_repair WHERE run_id=?")) {
            q.setString(1,run.toString());
            try(var rs=q.executeQuery()) { rs.next();return rs.getInt(1); }
        }
    }

    static Result submit(Connection db,HubReactorPlan p,Delivery d) throws SQLException {
        if(d.network() || !d.tag().isEmpty() || value(d.item())==0) throw new SQLException("Invalid gate item");
        try(var q=db.prepareStatement("SELECT * FROM coint_gto_gate_repair WHERE op=? FOR UPDATE")) {
            q.setString(1,d.id().toString());
            try(var rs=q.executeQuery()) {
                if(rs.next()) {
                    if(!d.player().toString().equals(rs.getString("player_uuid")) || !d.item().equals(rs.getString("item_id"))
                            || !d.node().equals(rs.getString("node_id")) || d.amount()!=rs.getInt("requested")
                            || !d.project().toString().equals(rs.getString("run_id"))) throw new SQLException("Conflicting gate receipt");
                    return new Result(rs.getInt("accepted"),p);
                }
            }
        }
        boolean active=p.run.equals(d.project()) && !p.site.demo() && !p.site.paused() && p.phased() && !p.complete();
        if(active)p.side(d.node());
        int before=active?total(db,p.run):GOAL;
        int factor=value(d.item()), accepted=count(before,d.amount(),factor);
        int points=Math.min(GOAL-before,accepted*factor);
        var author=d.author();
        String leader=author.team()==null?null:UUID.fromString(d.requirement().substring(PREFIX.length())).toString();
        try(var q=db.prepareStatement("""
                INSERT INTO coint_gto_gate_repair
                (op,run_id,node_id,player_uuid,player_name,team_id,team_name,leader,item_id,requested,accepted,points)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """)) {
            q.setString(1,d.id().toString());q.setString(2,d.project().toString());q.setString(3,d.node());
            q.setString(4,d.player().toString());q.setString(5,author.name());
            q.setString(6,author.team()==null?null:author.team().toString());
            q.setString(7,author.teamName());q.setString(8,leader);
            q.setString(9,d.item());q.setInt(10,d.amount());q.setInt(11,accepted);q.setInt(12,points);q.executeUpdate();
        }
        return new Result(accepted,p);
    }

    record Account(String node, UUID id) {}
    record Rank(String name,int points,UUID leader) {}
    record Board(int total, Map<Account,Integer> credits, List<String> players,List<String> teams) {
        static final Board EMPTY=new Board(0,Map.of(),List.of(),List.of());
        boolean ready() { return total==GOAL; }
    }
    private static <T> void add(Map<T,Rank> map,T key,String name,int points,UUID leader) {
        map.compute(key,(k,r)->new Rank(name,points+(r==null?0:r.points()),leader));
    }
    static <T> List<Map.Entry<T,Rank>> top(Map<T,Rank> scores) {
        // Linked insertion order resolves ties by first accepted delivery.
        return scores.entrySet().stream().sorted(Comparator.comparingInt(e->-e.getValue().points())).limit(3).toList();
    }
    static Board summarize(int total,Map<Account,Integer> credits,Map<UUID,Rank> users,Map<Account,Rank> parties) {
        var teams=new ArrayList<String>();
        int i=0;
        for(var entry:top(parties)) {
            var rank=entry.getValue();
            teams.add(rank.name()+" · "+rank.points());
            if(total==GOAL)credits.merge(new Account(entry.getKey().node(),rank.leader()),List.of(1000,500,250).get(i),Integer::sum);
            i++;
        }
        return new Board(total,Map.copyOf(credits),top(users).stream().map(e->e.getValue().name()+" · "+e.getValue().points()).toList(),List.copyOf(teams));
    }
    static Board read(Connection db,UUID run,Board cached) throws SQLException {
        if(run==null)return Board.EMPTY;
        int total=total(db,run);
        if(cached!=null && cached.total()==total)return cached;
        var credits=new HashMap<Account,Integer>();
        var users=new LinkedHashMap<UUID,Rank>();
        var teams=new LinkedHashMap<Account,Rank>();
        int points=0;
        try(var q=db.prepareStatement("SELECT * FROM coint_gto_gate_repair WHERE run_id=? AND points>0 ORDER BY seq")) {
            q.setString(1,run.toString());
            try(var rs=q.executeQuery()) {
                while(rs.next()) {
                    var node=rs.getString("node_id");
                    var user=UUID.fromString(rs.getString("player_uuid"));
                    int n=rs.getInt("points");
                    points+=n;
                    credits.merge(new Account(node,user),n,Integer::sum);
                    add(users,user,rs.getString("player_name"),n,null);
                    var team=rs.getString("team_id");
                    if(team!=null) add(teams,new Account(node,UUID.fromString(team)),rs.getString("team_name"),n,UUID.fromString(rs.getString("leader")));
                }
            }
        }
        return summarize(points,credits,users,teams);
    }
}
