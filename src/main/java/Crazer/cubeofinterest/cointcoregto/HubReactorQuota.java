package Crazer.cubeofinterest.cointcoregto;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One allowance per stage, server, requirement and FTB party (or ungrouped player). */
public final class HubReactorQuota {
    private static final int BASE=5, MAX=10;

    public record View(int used, int limit, int percent, boolean team, boolean changed) {
        public View {
            if (used<0 || used>HubReactorRules.CAP || limit<1 || limit>HubReactorRules.CAP
                    || percent<BASE || percent>MAX) throw new IllegalArgumentException("Invalid daily allowance");
        }
        public int left() { return changed ? 0 : Math.max(0,limit-used); }
        public int tomorrow() { return used>=limit ? Math.min(MAX,percent+1) : BASE; }
        public String status() {
            if (changed) return "Смена команды · повторная сдача с 00:00 МСК";
            return (team?"Команда":"Лично")+" · "+used+" / "+limit+" · "+percent+"% сегодня · "
                    + (used>=limit?"завтра "+tomorrow()+"%":"остаток "+left());
        }
        public String hint() {
            if (changed) return "Этот ресурс уже сдавался в другом составе. Новая квота в 00:00 МСК.";
            return status()+"\n"+(team?"Общая квота всей команды":"Личная квота")+" до 00:00 МСК."
                    +"\nЗакрой её сегодня для "+Math.min(MAX,percent+1)+"% завтра. Иначе снова 5%.";
        }
    }

    record Key(String actor, String resource) {}
    record Counter(int day, String account, int used, int limit, int percent) {
        int rate(int today) {
            if (today==day) return percent;
            return today==day+1 && used>=limit ? Math.min(MAX,percent+1) : BASE;
        }
    }

    final UUID stage;
    final String node;
    final int day;
    final Map<Key,Counter> counters = new HashMap<>();

    HubReactorQuota(UUID stage,String node,int day) {
        this.stage=stage;
        this.node=node;
        this.day=day;
    }

    static String player(UUID id) { return "p"+id; }
    static String account(UUID id,UUID team) { return team==null ? player(id) : "t"+team; }

    View view(UUID player,UUID team,String resource,int goal) {
        String owner=account(player,team);
        Counter personal=counters.get(new Key(player(player),resource));
        boolean changed=personal!=null && personal.day==day && !personal.account.equals(owner);
        Counter group=counters.get(new Key(owner,resource));
        if (group!=null && !group.account.equals(owner)) group=null;
        int rate=group==null ? BASE : group.rate(day);
        int limit=Math.max(1,(int)(goal*(long)rate/100));
        return new View(group!=null && group.day==day ? group.used : 0,limit,rate,team!=null,changed);
    }

    // Only the project worker mutates a fresh delta under the same database lock as the receipt.
    void credit(UUID player,UUID team,String resource,View quote,int amount) {
        if (amount<=0 || amount>quote.left()) throw new IllegalArgumentException("Outside daily quota");
        String owner=account(player,team);
        counters.put(new Key(owner,resource),new Counter(day,owner,quote.used+amount,quote.limit,quote.percent));
        // A switch to solo or to another team must not issue an extra allowance today.
        if (team!=null) counters.put(new Key(player(player),resource),new Counter(day,owner,0,1,BASE));
    }

    boolean merge(HubReactorQuota delta) {
        if (day!=delta.day || !stage.equals(delta.stage) || !node.equals(delta.node)) return false;
        counters.putAll(delta.counters);
        return true;
    }
}
