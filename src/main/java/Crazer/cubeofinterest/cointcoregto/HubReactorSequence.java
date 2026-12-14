package Crazer.cubeofinterest.cointcoregto;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.check;

/** A threshold starts a group of consecutive clips. The last clip alone can loop.
 * World rendering, scrubbing and preview use the same clock, including after a late join. */
public final class HubReactorSequence {
    private HubReactorSequence() {}
    public static final int LIMIT=32;
    public record Cue(int percent,int clip,int blendMs) {
        public Cue {
            check(percent>=0 && percent<=100,"Порог должен быть от 0 до 100%.");
            check(clip>=0 && clip<HubReactorMotion.CLIPS,"Неверная сцена.");
            check(blendMs>=0 && blendMs<=10000,"Переход должен длиться от 0 до 10 секунд.");
        }
    }
    public record Frame(int step,int clip,int ms,int cursor,boolean ended,int from,float mix) {}

    static void validate(List<Cue> cues,int clips) {
        check(cues.size()<=LIMIT,"Не больше 32 шагов в сценарии.");
        int last=-1;
        for(var c:cues){
            check(c.clip<clips,"Сцена сценария не найдена.");
            check(c.percent>=last,"Пороги должны идти по возрастанию.");
            last=c.percent;
        }
    }
    /** Progress is in hundredths of one percent. Return the first step of the highest reached threshold. */
    public static int phase(HubReactorMotion scene,int progress) {
        if(scene.cues().isEmpty())return progress>=scene.start()*100?0:-1;
        int first=-1,last=-1;
        for(int i=0;i<scene.cues().size();i++){
            int p=scene.cues().get(i).percent;
            if(p*100>progress)break;
            if(p!=last){first=i;last=p;}
        }
        return first;
    }
    public static boolean first(HubReactorMotion scene,int index) {
        var cues=scene.cues();
        return index==0 || index>0 && index<cues.size() && cues.get(index-1).percent!=cues.get(index).percent;
    }
    public static int duration(HubReactorMotion scene,int first) {
        if(first<0)return 0;
        if(scene.cues().isEmpty())return scene.clip().length();
        int length=0;
        var steps=scene.cues();
        for(int i=first;i<steps.size() && steps.get(i).percent==steps.get(first).percent;i++) {
            var c=steps.get(i);
            length+=scene.clips().get(c.clip).length()+(i==first?0:c.blendMs);
        }
        return length;
    }
    public static Frame sample(HubReactorMotion scene,int first,long elapsed) {
        check(first(scene,first),"Неизвестный этап анимации.");
        elapsed=Math.max(0,elapsed);
        if(scene.cues().isEmpty()) {
            var clip=scene.clip();
            int ms=clip.at(elapsed);
            return new Frame(0,scene.active(),ms,ms,!clip.loop() && elapsed>=clip.length(),-1,1);
        }
        int cursor=0;
        var steps=scene.cues();
        for(int i=first;;i++){
            var c=steps.get(i);
            if(i!=first && c.blendMs>0) {
                if(elapsed<c.blendMs) {
                    float f=(float)elapsed/c.blendMs;
                    return new Frame(i,c.clip,0,cursor+(int)elapsed,false,steps.get(i-1).clip,f*f*(3-2*f));
                }
                cursor+=c.blendMs;
                elapsed-=c.blendMs;
            }
            var clip=scene.clips().get(c.clip);
            boolean last=i+1==steps.size() || steps.get(i+1).percent!=c.percent;
            if(last || elapsed<clip.length()) {
                int ms=clip.at(elapsed);
                return new Frame(i,c.clip,ms,cursor+ms,last && !clip.loop() && elapsed>=clip.length(),-1,1);
            }
            elapsed-=clip.length();
            cursor+=clip.length();
        }
    }
}
