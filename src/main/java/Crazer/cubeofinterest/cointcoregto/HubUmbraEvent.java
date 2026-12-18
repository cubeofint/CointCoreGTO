package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/** One opening (or one private rehearsal). All timestamps are server monotonic milliseconds. */
public final class HubUmbraEvent {
    public enum Kind {
        NONE("",0), STORM("Гравитационный шторм",45), COLLAPSE("Коллапс",45),
        RAIN("Кристальный дождь",45), GOLD("Золотая жила",45), ECLIPSE("Затмение",45),
        HEART("Сердце Умбры",60), EVAC("Эвакуация",60), TRANSFER("Энергия Шва",6);
        public final String title;
        public final int duration;
        Kind(String title,int seconds) { this.title=title; duration=seconds*1000; }
    }
    public static final int PHRASE_MS=6700, INTRO=2000, BREAK=55600, PHRASES=8, DROPS=12;
    public static final int WARNING=15000, MAX_DROPS=3;
    private static final Kind[] RANDOM={Kind.STORM,Kind.COLLAPSE,Kind.RAIN,Kind.GOLD,Kind.ECLIPSE};
    private final RandomGenerator rng;
    private long next=-1, start;
    private Kind kind=Kind.NONE, previous=Kind.NONE;
    private boolean played;
    private int goal, completed, phrase=-1;
    private double damage;
    private int points;
    private final Set<UUID> singers=new HashSet<>();
    public record View(Kind kind,int age,int progress,int mask,int bank) {
        public int collected() { return Integer.bitCount(mask); }
        public boolean canCollect() { return roomForDrop(mask,bank); }
    }

    // Banked drops can carry over, but spending them does not reset the cap for this anomaly.
    private static boolean roomForDrop(int mask,int bank) {
        return bank<MAX_DROPS && Integer.bitCount(mask)<MAX_DROPS;
    }
    static final class Pouch {
        long source=Long.MIN_VALUE;
        int taken,bank;
        int spend(){ int result=bank; bank=0; return result; }
    }

    HubUmbraEvent() { this(ThreadLocalRandom.current()); }
    HubUmbraEvent(RandomGenerator rng) { this.rng=rng; }
    Kind kind() { return kind; }
    int age(long now) { return (int)(now-start); }
    boolean live(Kind type,long now) { return kind==type && now>=start && now<start+type.duration; }
    boolean warning(Kind type,long now) { return kind==type && now<start; }
    boolean done(){ return progress()>=1000; }
    private void schedule(long now) { next=now+rng.nextInt(180000,300001); }
    private void begin(Kind value,long when,int miners) {
        kind=value;
        start=when;
        completed=points=0;
        goal=3+Math.max(0,miners-1);
        phrase=-1;
        damage=0;
        singers.clear();
        if(value==Kind.HEART) played=true;
    }
    void rehearse(Kind value,long now) { begin(value,now+(value==Kind.EVAC?0:5000),1); schedule(now); }
    void tick(long now,long remaining,int bursts,boolean shared,int miners) {
        if(remaining<=60000) {
            if(kind!=Kind.EVAC) begin(Kind.EVAC,now+Math.max(0,remaining)-60000,1);
            return;
        }
        if(next<0)schedule(now);
        if(kind==Kind.HEART) {
            int due=Math.min(PHRASES,Math.max(-1,Math.floorDiv(age(now)-INTRO,PHRASE_MS)));
            if(due!=phrase) {
                if(!singers.isEmpty())damage+=(double)points/singers.size();
                singers.clear();
                points=0;
                phrase=due;
            }
        }
        if(kind!=Kind.NONE && now>=start+kind.duration)kind=Kind.NONE;
        if(kind!=Kind.NONE)return;
        if(bursts>=3 && !played) {
            if(!shared && remaining>=60000+WARNING+Kind.HEART.duration+1000)begin(Kind.HEART,now+WARNING,miners);
            return;
        }
        if(now+WARNING>=next && remaining>=60000+WARNING+45000+1000) {
            Kind k;
            do k=RANDOM[rng.nextInt(RANDOM.length)];while(k==previous);
            previous=k;
            begin(k,now+WARNING,miners);
            schedule(start);
        }
    }

    int progress() {
        return switch(kind) {
            case HEART -> (int)Math.min(1000, damage*1000/2600);
            case GOLD,COLLAPSE -> Math.min(1000,completed*1000/goal);
            default -> 0;
        };
    }
    void stabilize(Kind source,long trigger) {
        if(source==kind && start==trigger && (kind==Kind.COLLAPSE || kind==Kind.GOLD))completed++;
    }
    long start() { return start; }
    // A phrase is worth at most five perfect notes, regardless of party size. Idle observers do not vote.
    void sing(int slot,UUID id,HubResonanceRhythm.Score score) {
        if(kind==Kind.HEART && slot>=0 && slot<PHRASES && slot==phrase && singers.add(id))
            points+=70*score.hits()+30*score.perfect();
    }
    int slot(long now) {
        if(!live(Kind.HEART,now) || phrase<0 || phrase>=PHRASES)return -1;
        int late=age(now)-INTRO-phrase*PHRASE_MS;
        return late>=0 && late<=350 ? phrase:-1;
    }
    int delay(long now,int slot) { return age(now)-INTRO-slot*PHRASE_MS; }
    static java.util.List<Integer> delayNotes(int late) {
        return java.util.List.of(1500-late,2550-late,3600-late,4650-late,5700-late);
    }
    View view(long now,Pouch bag) {
        return new View(kind,kind==Kind.NONE?0:age(now),progress(),
                bag!=null && bag.source==start?bag.taken:0,bag==null?0:bag.bank);
    }
    public record Drop(double x,double y,double z) {}
    // Draw and collect the same finite set on the five-wide walkway. No world entities or item drops.
    public static Drop drop(Kind k,int age,int i) {
        double x=8.5+((i*3+1)%5-2)*.82, z=6.5+(i*7%13);
        if(k==Kind.STORM)return new Drop(x,84.25+Math.sin(age*.002+i)*.22,z);
        int t=age-i*3050;
        if(k!=Kind.RAIN || t<0 || t>=10000)return null;
        return new Drop(x,81.7+Math.max(0,18-t*.0045)+.12*Math.sin(t*.004),z);
    }
    boolean pick(Pouch bag,long now,double x,double eye,double z) {
        if(!live(Kind.RAIN,now) && !live(Kind.STORM,now))return false;
        if(bag.source!=start){ bag.source=start;bag.taken=0; }
        if(!roomForDrop(bag.taken,bag.bank))return false;
        for(int i=0;i<DROPS;i++) {
            if((bag.taken&(1<<i))!=0)continue;
            var at=drop(kind,age(now),i);
            if(at==null) continue;
            double dx=at.x-x,dz=at.z-z,dy=at.y-eye;
            if(dx*dx+dz*dz<1.10 && dy<=.64 && dy>=-1.6) {
                bag.taken|=1<<i;
                bag.bank++;
                return true;
            }
        }
        return false;
    }
}
