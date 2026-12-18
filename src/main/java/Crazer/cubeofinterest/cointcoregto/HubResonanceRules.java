package Crazer.cubeofinterest.cointcoregto;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Times are local Moscow minutes. Never depend on the JVM or MySQL session timezone. */
public record HubResonanceRules(List<Integer> starts, int minutes, List<Integer> tenths) {
    public static final List<Integer> GOALS=List.of(250,500,750,1000,1250,1500,2000,3000,5500);
    public static final List<Integer> STEPS=List.of(1,5,10,20,30,40,50);
    public static final HubResonanceRules DEFAULT=new HubResonanceRules(List.of(30,390,750,1110),30,List.of(10,12,15,20,25,30,40));
    public static final ZoneId MSK=ZoneId.of("Europe/Moscow");
    // Shorter than the fastest five-note phrase. Only guards against replayed receipts.
    public static final long MIN_INTERVAL=4_000L, ACTIVE=90_000L;
    static final long MINUTE=60_000L;

    public HubResonanceRules {
        starts=starts.stream().sorted().toList();
        tenths=List.copyOf(tenths);
        if (starts.isEmpty() || starts.size()>6 || minutes<1 || minutes>120)
            throw new IllegalArgumentException("От 1 до 6 открытий в сутки, длительность 1–120 минут");
        for (int i=0;i<starts.size();i++) {
            int m=starts.get(i), next=i+1<starts.size()?starts.get(i+1):starts.get(0)+1440;
            if (m<0 || m>=1440 || next-m<minutes+15)
                throw new IllegalArgumentException("Между закрытием и открытием оставьте хотя бы 15 минут");
        }
        if (tenths.size()!=STEPS.size()) throw new IllegalArgumentException("Укажите семь множителей");
        int prev=10;
        for (int t:tenths) {
            if (t<prev || t>100) throw new IllegalArgumentException("Множители от 1 до 10 по возрастанию");
            prev=t;
        }
    }

    public String times() {
        return String.join(" ",starts.stream().map(m->LocalTime.of(m/60,m%60).toString()).toList());
    }
    public static String factorLabel(int t) { return t%10==0?""+(t/10):String.format(Locale.ROOT,"%d.%d",t/10,t%10); }
    public String factors() { return String.join(" ",tenths.stream().map(HubResonanceRules::factorLabel).toList()); }
    public static HubResonanceRules parse(String times,String minutes,String factors) {
        try {
            var slots=new ArrayList<Integer>();
            for (var s:times.strip().split("\\s+")) {
                if (!s.matches("[0-9]{2}:[0-9]{2}")) throw new NumberFormatException();
                slots.add(LocalTime.parse(s).toSecondOfDay()/60);
            }
            var values=new ArrayList<Integer>();
            for (var s:factors.strip().split("\\s+")) {
                if (!s.matches("[0-9]{1,2}([.,][0-9])?")) throw new NumberFormatException();
                values.add(new java.math.BigDecimal(s.replace(',','.')).movePointRight(1).intValueExact());
            }
            return new HubResonanceRules(slots,Integer.parseInt(minutes),values);
        } catch (NumberFormatException | java.time.DateTimeException ex) {
            throw new IllegalArgumentException("Время ЧЧ:ММ и множители через пробел, длительность в минутах");
        }
    }
    public int factor(int players) {
        int step=0;
        while (step+1<STEPS.size() && players>=STEPS.get(step+1)) step++;
        return tenths.get(step);
    }
    public int next(int players) {
        for (int i=1;i<STEPS.size();i++)
            if (STEPS.get(i)>players && tenths.get(i)>factor(players)) return STEPS.get(i);
        return 0;
    }
    record Yield(int paid,int carry) {}
    Yield yieldFor(int players,int carry,int room) {
        return yieldFor(players,carry,room,0);
    }
    Yield yieldFor(int players,int carry,int room,int bonusPercent) {
        return yieldFor(players,carry,room,bonusPercent,HubResonanceSession.Boost.NONE);
    }
    Yield yieldFor(int players,int carry,int room,int bonusPercent,HubResonanceSession.Boost boost) {
        // Multiply this phrase only. Never multiply a previous fractional remainder.
        int base=(factor(players)*(100+bonusPercent)*(boost.combo()?115:100)+5000)/10000;
        int units=base*(boost.doubleYield()?2:1)+carry+10*boost.extra();
        return new Yield(Math.min(room,units/10),units/10>=room?0:units%10);
    }

    record Window(long start,long end) {
        static final Window NONE=new Window(0,0);
        boolean open(long now) { return end>0 && start<=now && now<end; }
        boolean charging(long now) { return start>now && start-now<=5*MINUTE; }
        long left(long now) { return Math.max(0,(now<start?start:end)-now); }
    }
    Window window(long now,boolean demo,long forced,long until,long stoppedUntil) {
        if (forced>0 && now>=forced && now<until) return new Window(forced,until);
        if (demo) return Window.NONE;
        var today=Instant.ofEpochMilli(now).atZone(MSK).toLocalDate();
        for (int d=-1;d<=1;d++) {
            long midnight=today.plusDays(d).atStartOfDay(MSK).toInstant().toEpochMilli();
            for (int m:starts) {
                long t=midnight+m*MINUTE, end=t+minutes*MINUTE;
                if (end>now && t>=stoppedUntil) return new Window(t,end);
            }
        }
        return Window.NONE;
    }
}
