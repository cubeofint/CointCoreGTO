package Crazer.cubeofinterest.cointcoregto;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;

/** Server-thread state for one opening of the gate. Trials own a separate instance. */
public final class HubResonanceSession {
    public static final int SURGE_MS=30_000, GLINT=5, SPARKS=10, BONUS=15, SURGE=25, WAVE=50;
    final UUID run;
    final long event;
    final HubUmbraEvent anomaly=new HubUmbraEvent();
    private final Map<UUID,Player> players=new HashMap<>();
    private double charge;
    private long until;
    private int bursts, total;
    private boolean ranked;
    int pending;

    HubResonanceSession(UUID run,long event) {
        this.run=run;
        this.event=event;
    }

    static final class Player {
        final UUID id;
        final HubUmbraEvent.Pouch pouch=new HubUmbraEvent.Pouch();
        int combo,best,attempts,hits,perfect,crystals,xp,spheres,rank,pending;
        long last,personalUntil;
        Player(UUID id) { this.id=id; }
        void breakChain() { combo=0; personalUntil=0; }
        void sphere() { spheres++; xp++; }
    }

    Player join(UUID id) { return players.computeIfAbsent(id,Player::new); }
    void begin(Player p) { pending++; p.pending++; }
    void end(Player p) { pending--; p.pending--; }
    boolean has(UUID id) { return players.containsKey(id); }
    boolean shared(long now) { return now<until; }
    int bursts() { return bursts; }
    boolean hasCrystals() { return total>0; }
    boolean boosted(Player player,long now) { return shared(now) || now<player.personalUntil; }

    /** Read newly scored notes in order, including multiple expired notes on one server tick. */
    void scored(Player player,int before,int after,int active,long now) {
        for (int i=0;i<NOTES;i++) {
            int m=mark(after,i);
            if (m==0 || mark(before,i)!=0) continue;
            player.attempts++;
            if (m==MISS) {
                player.breakChain();
                continue;
            }
            player.hits++;
            if (m!=EXACT) continue;
            player.perfect++;
            player.best=Math.max(player.best,++player.combo);
            if (player.combo==SURGE) player.personalUntil=now+SURGE_MS;
            if (shared(now)) continue;
            // Each hit keeps the value it had when scored. Arrivals never drain the meter.
            charge+=1.0/(25+5*Math.max(0,active-1));
            if (charge>=1-1e-10) {
                charge=0;
                until=now+SURGE_MS;
                bursts++;
            }
        }
    }

    record Boost(boolean combo,boolean doubleYield,int extra) {
        Boost(boolean combo,boolean doubleYield){ this(combo,doubleYield,0); }
        static final Boost NONE=new Boost(false,false);
    }

    Boost boost(Player player,long now) { return new Boost(player.combo>=BONUS,boosted(player,now)); }

    /** Merge absolute, committed totals. Repeated polls must never award XP a second time. */
    void balance(UUID id,int amount,long last) {
        var p=join(id);
        if (amount<=p.crystals) return;
        total+=amount-p.crystals;
        p.crystals=amount;
        p.last=last;
        ranked=false;
    }

    public record Pulse(int charge,int sharedMs,int personalMs,int combo,int best,int bursts) {}
    Pulse pulse(Player p,long now) {
        return new Pulse(shared(now)?1000:(int)(charge*1000+1e-7),(int)Math.max(0,until-now),
                p==null?0:(int)Math.max(0,p.personalUntil-now),p==null?0:p.combo,p==null?0:p.best,bursts);
    }

    public record Results(boolean trial,boolean ended,int participants,int total,int bursts,
                          int crystals,int rank,int attempts,int hits,int perfect,int best,int xp,int spheres) {}

    Results results(UUID id,boolean trial,boolean ended) {
        var p=players.get(id);
        if (p==null) return null;
        if (!ranked) {
            // Same tie break as /resonance top. Sort once for a mass evacuation.
            int rank=0;
            for (var entry:players.values().stream().filter(a->a.crystals>0)
                    .sorted(Comparator.comparingInt((Player a)->a.crystals).reversed()
                            .thenComparingLong(a->a.last).thenComparing(a->a.id.toString())).toList())
                entry.rank=++rank;
            ranked=true;
        }
        return new Results(trial,ended,players.size(),total,bursts,p.crystals,p.rank,
                p.attempts,p.hits,p.perfect,p.best,p.xp,p.spheres);
    }
}
