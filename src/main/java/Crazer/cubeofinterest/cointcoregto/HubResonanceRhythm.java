package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.random.RandomGenerator;

/** Shared musical score. Only the server scores strikes and rolls a new pattern. */
public final class HubResonanceRhythm {
    public static final List<Integer> LEVELS=List.of(0,12,35,80,160,260,400,600,900,1300);
    public static final int COST=6, NOTES=5, REQUIRED=3, WINDOW=245, PERFECT=110;
    private static final int FIRST=1550;
    private HubResonanceRhythm() {}

    public record Profile(int xp,int shards,boolean forged) {
        public static final Profile START=new Profile(0,0,false);
        public int level() {
            if (!forged) return 0;
            int n=1;
            while (n<LEVELS.size() && xp>=LEVELS.get(n)) n++;
            return n;
        }
        public int bonus() { int n=level(); return Math.min(5,n)*20+Math.max(0,n-5)*10; }
        public int nextXp() { return level()==LEVELS.size()?-1:LEVELS.get(level()); }
        public boolean canForge() { return !forged && shards>=COST; }
        public Profile forge() { return canForge()?new Profile(xp,shards-COST,true):this; }
        Profile earn(int paid,Score score) {
            if (paid<=0 || !score.success()) return this;
            return new Profile((int)Math.min(Integer.MAX_VALUE,(long)xp+paid),
                    forged?shards:Math.min(COST,shards+score.shards()),forged);
        }
    }

    public record Score(int hits,int perfect) {
        public Score {
            if (hits<0 || hits>NOTES || perfect<0 || perfect>hits) throw new IllegalArgumentException("Invalid score");
        }
        public boolean success() { return hits>=REQUIRED; }
        public int shards() { return success()?1+(hits==NOTES?1:0)+(perfect>=3?1:0):0; }
        public int bonus() { return (hits==NOTES?20:0)+(perfect>=3?30:0); }
    }

    // Four intervals packed in pairs of bits. Each pulse has one attempt; early spam spends it.
    public static int time(int pattern,int note) {
        int ms=FIRST;
        for (int i=0;i<note;i++) ms+=900+((pattern>>>(2*i))&3)*180;
        return ms;
    }
    // Vary the approach, never the scored instant. A music track keeps its original beat grid.
    public static int approach(int serial,int note,int interval) {
        int mixer=Integer.rotateLeft(serial*0x9e3779b9+note*0x7f4a7c15,13);
        int ms=580+Math.floorMod(mixer^(mixer>>>16),221);
        return Math.max(1,Math.min(ms,interval-WINDOW));
    }
    public static int mark(int marks,int note) { return (marks>>>(2*note))&3; }
    public static final int MISS=1, HIT=2, EXACT=3;
    static int latency(int value) { return Math.max(0,Math.min(value,350)); }
    static final class Round {
        final int pattern;
        final List<Integer> music;
        final long start;
        int marks;
        private int cursor;
        Round(long now,int latency,RandomGenerator random) {
            this(now,latency,random,List.of());
        }
        Round(long now,int latency,RandomGenerator random,List<Integer> notes) {
            start=now+latency(latency);
            music=List.copyOf(notes);
            pattern=music.isEmpty()?random.nextInt(256):0;
        }
        int at(int note) { return music.isEmpty()?time(pattern,note):music.get(note); }
        void advance(long now) {
            while (cursor<NOTES && now-start>at(cursor)+WINDOW) set(MISS);
        }
        private void set(int result) { marks|=result<<(2*cursor++); }
        int strike(long now) {
            advance(now);
            if (done()) return 0;
            long delta=now-start-at(cursor);
            if (delta< -510) return 0;
            int result=delta< -WINDOW ? MISS : Math.abs(delta)<=PERFECT ? EXACT : HIT;
            set(result);
            return result;
        }
        boolean done() { return cursor==NOTES; }
        Score score() {
            int hits=0,perfect=0;
            for (int i=0;i<NOTES;i++) {
                int m=mark(marks,i);
                if (m>=HIT) hits++;
                if (m==EXACT) perfect++;
            }
            return new Score(hits,perfect);
        }
    }
}
