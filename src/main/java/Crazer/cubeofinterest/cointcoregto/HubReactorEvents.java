package Crazer.cubeofinterest.cointcoregto;

import java.util.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** Timed effects are part of a clip. Their clock is shared by the studio and installed models. */
public final class HubReactorEvents {
    private HubReactorEvents() {}
    public static final int LIMIT=64, TAIL=4000;
    public enum Lane {
        SOUND("Звук",0xff71dbff), PARTICLES("Частицы",0xffffbd5c), FLASH("Вспышка",0xffd69aff);
        public final String title;
        public final int tint;
        Lane(String title,int tint){this.title=title;this.tint=tint;}
    }
    public enum Style {
        SOUND(Lane.SOUND,"Звук"),
        SPARK(Lane.PARTICLES,"Искры"), RING(Lane.PARTICLES,"Кольцо"), STREAM(Lane.PARTICLES,"Поток"),
        PULSE(Lane.FLASH,"Импульс"), WAVE(Lane.FLASH,"Волна");
        public final Lane lane;
        public final String title;
        Style(Lane lane,String title){this.lane=lane;this.title=title;}
    }
    /** Offset in blocks from a part pivot. Amount is particle count or volume / brightness in percent. */
    public record Mark(int ms,int part,Vec offset,Style style,String sound,int rgb,int duration,float radius,int amount,float pitch) {
        public Mark {
            check(ms>=0 && ms<=300000,"Проверь время события.");
            check(part>=0 && part<PARTS && offset.within(-32,32),"Смещение от детали — до 32 блоков.");
            check(style!=null && sound!=null && (rgb & ~0xffffff)==0,"Проверь тип и цвет события.");
            if(style==Style.SOUND) {
                check(sound.length()<=128 && sound.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"),"Укажи ID звука, например minecraft:block.beacon.activate.");
                check(pitch>=.5f && pitch<=2 && duration==0 && radius==0,"Высота тона от 0.5 до 2.");
            } else {
                check(sound.isEmpty() && pitch==1 && duration>=100 && duration<=TAIL,"Длительность от 0.1 до 4 секунд.");
                check(radius>=.1f && radius<=16,"Радиус от 0.1 до 16 блоков.");
            }
            if(style.lane==Lane.PARTICLES)check(amount>=1 && amount<=64,"От 1 до 64 частиц.");
            else check(amount>=1 && amount<=100,"Задай от 1 до 100%.");
        }
        public Lane lane(){return style.lane;}
        public Mark move(int time,int anchor){return new Mark(time,anchor,offset,style,sound,rgb,duration,radius,amount,pitch);}
    }
    static List<Mark> ordered(List<Mark> events,int length,boolean loop) {
        check(events.size()<=LIMIT,"Не больше 64 событий на сцену.");
        if(events.isEmpty())return List.of();
        var sorted=new ArrayList<>(events);
        sorted.sort(Comparator.comparingInt(Mark::ms).thenComparing(Mark::lane));
        var last=new EnumMap<Lane,Integer>(Lane.class);
        for(var e:sorted){
            check(e.ms<=length,"Событие за концом сцены.");
            var t=last.put(e.lane(),e.ms);
            check(t==null || e.ms>t,"На этой дорожке уже есть событие в это время.");
            if(loop)check(length>=500,"Для событий в цикле нужна сцена от 0.5 с.");
        }
        return List.copyOf(sorted);
    }

    /** A starting point for the designer. All six markers remain ordinary editable events. */
    public static Clip launch(Clip clip,int part) {
        check(clip.events().isEmpty(),"Для примера нужна пустая дорожка событий.");
        int n=clip.length();
        check(n>=1000,"Для примера нужна сцена длиной от секунды.");
        int peak=n*3/5;
        return new Clip(clip.name(),n,clip.loop(),clip.keys(),List.of(
                new Mark(n/12,part,ZERO,Style.SOUND,"minecraft:block.piston.extend",0,0,0,48,.65f),
                new Mark(n/10,part,ZERO,Style.RING,"",0x54faff,Math.min(1900,n/2),5,48,1),
                new Mark(n/9,part,ZERO,Style.WAVE,"",0x54faff,Math.min(1300,n/2),5,86,1),
                new Mark(peak,part,ZERO,Style.SOUND,"minecraft:block.beacon.activate",0,0,0,65,1.3f),
                new Mark(peak,part,ZERO,Style.SPARK,"",0xffb744,Math.min(1600,n/2),6,60,1),
                new Mark(peak,part,ZERO,Style.PULSE,"",0x59deff,Math.min(950,n/3),7,100,1)));
    }

    @FunctionalInterface public interface Visitor { void accept(Mark mark,long at); }

    /** A non-looping preview holds the final pose while its last effects fade away. */
    public static long end(HubReactorMotion scene,int first){
        int duration=first<0?scene.clip().length():HubReactorSequence.duration(scene,first);
        long[] end={duration};
        visit(scene,first,duration-TAIL,duration,(e,t)->end[0]=Math.max(end[0],t+e.duration));
        return end[0];
    }

    /** Occurrences in (after, now]. A blend holds the incoming pose, but its clock starts after the blend.
     * Only the last step can repeat. A negative first denotes the isolated clip in the editor. */
    public static void visit(HubReactorMotion scene,int first,long after,long now,Visitor visit) {
        if(now<0 || after>=now)return;
        after=Math.max(after,now-TAIL);
        if(first<0 || scene.cues().isEmpty()) {
            visitClip(scene.clip(),0,true,after,now,visit);
            return;
        }
        long start=0;
        var cues=scene.cues();
        for(int i=first;i<cues.size();i++){
            var cue=cues.get(i);
            if(i!=first)start+=cue.blendMs();
            if(start>now)break;
            boolean last=i+1==cues.size() || cues.get(i+1).percent()!=cue.percent();
            var clip=scene.clips().get(cue.clip());
            if(last || start+clip.length()>after)visitClip(clip,start,last,after,now,visit);
            if(last)break;
            start+=clip.length();
        }
    }
    private static void visitClip(Clip clip,long start,boolean last,long after,long now,Visitor visit) {
        if(clip.events().isEmpty())return;
        boolean repeat=last && clip.loop();
        if(repeat && after>start)start+=(after-start)/clip.length()*clip.length();
        do {
            for(var e:clip.events()) {
                long t=start+e.ms();
                if(t>now)break;
                if(t>after)visit.accept(e,t);
            }
            start+=clip.length();
        }while(repeat && start<=now);
    }

    /** The sound cursor never seeks backwards in a live phase. Joining or scrubbing primes it silently. */
    public static final class AudioClock {
        private long played;
        private boolean ready;
        public void clear(){ready=false;}
        public void start(long at){played=at-1;ready=true;}
        public void advance(HubReactorMotion scene,int first,long now,Visitor play){
            if(ready && now<=played)return;
            if(ready && now-played<=1200)visit(scene,first,played,now,(e,t)->{
                if(e.lane()==Lane.SOUND)play.accept(e,t);
            });
            played=now;
            ready=true;
        }
    }
}
