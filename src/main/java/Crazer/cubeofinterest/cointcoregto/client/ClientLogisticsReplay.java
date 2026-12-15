package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplay;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplay.Summary;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplayNetwork;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;
import static java.lang.Math.*;

/** A selected recording is local. Seeking or changing speed never requests a world update. */
final class ClientLogisticsReplay {
    private static final int PAPER=0xffeff6ff,MUTED=0xffa0b6d2,CYAN=0xff56e5ff,GOLD=0xffffbf72,
            GREEN=0xff65ebbf,EDGE=0xff27415e,CARD=0xff101f36;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.of("Europe/Moscow"));
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Moscow"));
    private static final int[] SPEEDS={1,5,10,20};
    private static int sequence;

    private final UUID window;
    private final ArrayDeque<Long> pages=new ArrayDeque<>();
    private final ClientLogisticsReactor model=new ClientLogisticsReactor();
    private final int[] drones=new int[4];
    private List<Summary> shifts;
    private HubReactorReplay clip;
    private int x,y,w,h,visible,rowH,offset,serial;
    private long cursor,requested,sent,last;
    private boolean loading,retried,failed,compact;
    private boolean cinema,playing,scrubbing,turning;
    private int elapsed,speed;
    private float yaw,pitch,zoom,elevation;

    ClientLogisticsReplay(UUID window) { this.window=window; }

    void layout(int left,int top,int width,int height) {
        x=left; y=top; w=width; h=height;
        compact=w<490;
        visible=max(1,(h-26)/36);
        rowH=(h-26)/visible;
        if (shifts!=null) offset=min(offset,max(0,shifts.size()-visible));
    }

    void open(long start) {
        close();
        fetch(start);
    }

    void close() {
        model.close();
        pages.clear();
        shifts=null;
        clip=null;
        offset=0;
        cursor=0;
        playing=loading=failed=turning=scrubbing=false;
    }

    private void fetch(long value) {
        requested=value;
        loading=true;
        retried=false;
        failed=false;
        sent=Util.getMillis();
        serial=++sequence;
        HubReactorReplayNetwork.request(window,serial,value);
    }

    void receive(int id,List<Summary> list,HubReactorReplay recording,boolean error) {
        if (serial!=id || !loading) return;
        loading=false;
        failed=error;
        if (failed) return;
        if (requested>0) {
            if (recording==null || requested!=Long.MAX_VALUE && recording.summary().start()!=requested) {
                failed=true;
                return;
            }
            clip=recording;
            elapsed=0;
            speed=season()?1:5;
            cinema=playing=true;
            turning=scrubbing=false;
            last=Util.getMillis();
            camera();
        } else {
            if (list==null) { failed=true; return; }
            shifts=List.copyOf(list);
            cursor=requested;
            offset=0;
        }
    }

    boolean back() {
        if (clip==null && requested<=0) return false;
        model.close();
        clip=null;
        loading=failed=playing=scrubbing=turning=false;
        requested=cursor;
        if (shifts==null) fetch(0);
        return true;
    }

    private void page(int direction) {
        if (loading || shifts==null || clip!=null) return;
        if (direction<0 && offset==0 && !pages.isEmpty()) fetch(pages.pop());
        else if (direction>0 && offset+visible>=shifts.size() && shifts.size()==HubReactorReplayNetwork.PAGE) {
            pages.push(cursor);
            fetch(-shifts.get(shifts.size()-1).start());
        } else offset=max(0,min(max(0,shifts.size()-visible),offset+direction*visible));
    }

    private boolean season() { return requested==Long.MAX_VALUE; }
    private int seasonWidth() { return compact?112:145; }
    private int seasonX() { return x+w-53-seasonWidth(); }
    private int listX() { return x+w-(compact?41:70); }
    private int cameraX() { return listX()-(compact?36:94); }
    private int playW() { return compact?43:62; }
    private int step() { return compact?24:36; }
    private int speedsX() { return compact?x+113+(w-288)/2:x+w/2-2*step(); }
    private boolean in(double mx,double my,int l,int t,int width,int height) {
        return mx>=l && mx<l+width && my>=t && my<t+height;
    }

    private void advance(long now) {
        if (playing && !scrubbing) {
            int end=clip.summary().duration();
            elapsed=(int)min(end,elapsed+max(0,now-last)*speed);
            if (elapsed==end) playing=false;
        }
        last=now;
        if (cinema) camera();
    }

    private void seek(int ms) {
        elapsed=max(0,min(clip.summary().duration(),ms));
        last=Util.getMillis();
        if (cinema) camera();
    }

    private int timeAt(double mx) {
        return (int)round(clip.summary().duration()*max(0,min(1,(mx-x-4)/(w-8))));
    }

    private void play() {
        if (elapsed==clip.summary().duration()) seek(0);
        playing=!playing;
        last=Util.getMillis();
    }

    private void camera() {
        // One orbit with two close passes. Both the lens and the camera path are tied to the
        // recording time so a seek, a pause and a low frame rate produce the same composition.
        var s=clip.summary();
        double t=(double)elapsed/s.duration();
        double sweep=t*2*PI;
        double approach=pow(sin(sweep),2);
        double height=(s.before()+(s.after()-s.before())*t)/s.total();
        yaw=(float)(-33+360*t-13*sin(2*sweep));
        pitch=(float)(22+11*cos(2*sweep)-7*t);
        zoom=(float)(.97+.39*approach);
        elevation=(float)(clip.at(elapsed).height()*.4*approach*(height-.5));
    }

    boolean click(double mx,double my) {
        if (!in(mx,my,x,y,w,h)) return false;
        if (loading) return true;
        if (failed) {
            if (in(mx,my,x+w/2-53,y+h/2+6,106,20)) fetch(requested);
            return true;
        }
        if (clip==null) {
            if (my<y+22) {
                if (mx>=x+w-23) page(1);
                else if (mx>=x+w-48) page(-1);
                else if (mx>=seasonX() && mx<seasonX()+seasonWidth() && !shifts.isEmpty()) fetch(Long.MAX_VALUE);
            } else if (my>=y+26 && my<y+26+visible*rowH) {
                int row=offset+(int)(my-y-26)/rowH;
                if (row<shifts.size()) fetch(shifts.get(row).start());
            }
            return true;
        }

        advance(Util.getMillis());
        if (my>=y+h-20) {
            if (mx<x+playW()) play();
            else if (mx>=listX()) back();
            else if (mx>=cameraX()) cinema=!cinema;
            else if (mx>=speedsX() && mx<speedsX()+4*step())
                speed=SPEEDS[(int)(mx-speedsX())/step()];
        } else if (my>=y+h-42) {
            scrubbing=true;
            seek(timeAt(mx));
        } else turning=true;
        return true;
    }

    boolean drag(double mx,double my,double dx,double dy) {
        if (scrubbing) seek(timeAt(mx));
        else if (turning) {
            cinema=false;
            yaw=(float)((yaw+.8*dx)%360);
            pitch=(float)max(3,min(72,pitch+.6*dy));
        } else return false;
        return true;
    }

    boolean release() {
        boolean handled=scrubbing || turning;
        if (scrubbing) last=Util.getMillis();
        scrubbing=turning=false;
        return handled;
    }

    boolean scroll(double mx,double my,double delta) {
        if (loading || failed || !in(mx,my,x,y,w,h)) return false;
        if (clip==null) {
            offset=max(0,min(max(0,shifts.size()-visible),offset+(delta>0?-1:1)));
        } else if (my<y+h-42) {
            cinema=false;
            zoom=(float)max(.65,min(1.95,zoom+delta*.1));
        }
        return true;
    }

    boolean key(int key) {
        if (loading || failed) return false;
        if (clip==null) {
            if (key!=266 && key!=267) return false;
            page(key==266?-1:1);
        } else {
            advance(Util.getMillis());
            switch (key) {
                case 32 -> play();
                case 262 -> seek(elapsed+5000);
                case 263 -> seek(elapsed-5000);
                case 268 -> seek(0);
                case 269 -> seek(clip.summary().duration());
                default -> { return false; }
            }
        }
        return true;
    }

    private static String two(int value) { return value<10?"0"+value:Integer.toString(value); }
    private static String clock(int ms) { return two(ms/60000)+":"+two(ms/1000%60); }
    private static String pct(int blocks,int total) {
        int n=1000*blocks/total;
        return n/10+(n%10==0?"":","+n%10)+"%";
    }
    private static String count(int n) { return n<1000?Integer.toString(n):n/1000+" "+Integer.toString(n%1000+1000).substring(1); }
    private static String gain(int n) { return n>=0?"+"+count(n):"−"+count(-n); }

    void render(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now) {
        if (loading && now-sent>12_000) { loading=false; failed=true; }
        // A quick click immediately after opening the list can land in the same server
        // throttle interval. The same serial keeps a late first response valid.
        if (loading && !retried && now-sent>1500) {
            retried=true;
            HubReactorReplayNetwork.request(window,serial,requested);
        }
        if (failed || loading) {
            box(g,x,y,w,h,CARD);
            String text=failed?"Не удалось открыть запись":requested<=0?"Загружаем историю смен…":"Загружаем повтор…";
            ui.text(g,text,x+4,y+h/2-14,w-8,failed?GOLD:PAPER,1,true);
            if (failed) ui.button(g,x+w/2-53,y+h/2+6,106,20,"Повторить",CYAN,in(mx,my,x+w/2-53,y+h/2+6,106,20));
        } else if (clip==null) history(ui,g,mx,my);
        else player(ui,g,mx,my,now);
    }

    private void history(ClientHubLogistics ui,GuiGraphics g,int mx,int my) {
        boolean prev=offset>0 || !pages.isEmpty();
        boolean next=offset+visible<shifts.size() || shifts.size()==HubReactorReplayNetwork.PAGE;
        ui.text(g,compact?"Смены · МСК":"Смены реактора  ·  МСК",x+4,y+6,seasonX()-x-8,PAPER,0,true);
        ui.button(g,seasonX(),y,seasonWidth(),20,"Сезон за минуту",shifts.isEmpty()?EDGE:CYAN,
                !shifts.isEmpty() && in(mx,my,seasonX(),y,seasonWidth(),20));
        ui.button(g,x+w-48,y,23,20,"‹",prev?PAPER:EDGE,prev && in(mx,my,x+w-48,y,23,20));
        ui.button(g,x+w-23,y,23,20,"›",next?PAPER:EDGE,next && in(mx,my,x+w-23,y,23,20));
        if (shifts.isEmpty()) {
            box(g,x,y+26,w,h-26,CARD);
            ui.text(g,pages.isEmpty()?"Пока нет записей":"Более ранних смен нет",x+4,y+h/2-2,w-8,PAPER,1,true);
            ui.text(g,pages.isEmpty()?"Завершённые смены появятся здесь.":"Нажмите ‹, чтобы вернуться.",
                    x+4,y+h/2+15,w-8,MUTED,1,false);
            return;
        }
        for (int i=0;i<visible && offset+i<shifts.size();i++) {
            var s=shifts.get(offset+i);
            int top=y+26+i*rowH,ty=top+(rowH-11)/2;
            boolean hot=in(mx,my,x,top,w,rowH-2);
            int left=x+(compact?81:155),end=x+w-(compact?91:175);
            box(g,x,top,w,rowH-3,hot?0xff1a3454:CARD);
            if (hot) g.fill(x,top+2,x+2,top+rowH-5,CYAN);
            var stamp=Instant.ofEpochMilli(s.start());
            ui.text(g,DATE.format(stamp),x+8,ty-6,left-x-12,PAPER,0,true);
            ui.text(g,TIME.format(stamp)+(s.demo()?"  Демо":"  МСК"),x+8,ty+6,left-x-12,MUTED,0,false);
            ui.text(g,pct(s.before(),s.total())+" → "+pct(s.after(),s.total()),left,ty-6,end-left,PAPER,0,false);
            progress(g,left,ty+8,end-left,s.before(),s.after(),s.total());
            int play=x+w-(compact?26:87),span=play-end-10;
            ui.text(g,gain(s.after()-s.before()),end+3,ty-6,span,GREEN,2,true);
            ui.text(g,clock(s.duration()),end+3,ty+6,span,MUTED,2,false);
            ui.button(g,play,ty-6,x+w-play-5,20,compact?"›":"Смотреть",CYAN,hot);
        }
    }

    private void progress(GuiGraphics g,int l,int t,int width,int before,int after,int total) {
        int start=width*min(before,after)/total,done=width*after/total;
        g.fill(l,t,l+width,t+4,EDGE);
        if (start>0) g.fill(l,t,l+start,t+4,0xff3775bc);
        if (done>start) g.fill(l+start,t,l+done,t+4,GREEN);
    }

    private void player(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now) {
        advance(now);
        var s=clip.summary();
        var view=clip.at(elapsed);
        int workers=0;
        for (int i=0;i<4;i++) {
            drones[i]=view.targets().get(i);
            if (drones[i]>=0) workers++;
        }
        int sceneH=h-42;
        model.draw(g,x,y,w,sceneH,view,view.owned(),drones,yaw,pitch,zoom,elapsed,
                view.phase()==HubReactorBuildView.Phase.ONLINE,elevation,clip);
        var stamp=Instant.ofEpochMilli(s.start());
        String name=season()?"Сезон за минуту":DATE.format(stamp)+" · "+TIME.format(stamp)+" МСК";
        int built=view.built(),change=built-s.before();
        int plaque=compact?min(104,w*28/100):146;
        int left=x+8,base=y+sceneH-36;
        if (compact) {
            g.fillGradient(x,y,x+w,y+26,0xf6091326,0x00091326);
            g.fillGradient(x,y+sceneH-35,x+w,y+sceneH,0x00091326,0xf6091326);
        }
        if (compact || zoom>1.36f) {
            box(g,left-4,base+4,plaque+8,27,0xd809172c);
            box(g,x+w-plaque-12,base+4,plaque+8,27,0xd809172c);
        }
        ui.text(g,name,left,y+8,w-98,PAPER,0,true);
        ui.text(g,"Дроны  "+workers+" / 4",x+w-87,y+8,79,MUTED,2,false);
        if (!compact) {
            String state=elapsed<s.duration()?view.phase().title:season()?"Итог сезона":"Итог смены";
            ui.text(g,state,left,y+24,plaque,CYAN,0,false);
            ui.text(g,count(built)+" / "+count(s.total()),x+w-8-plaque,base+5,plaque,PAPER,2,false);
            ui.text(g,"Установлено блоков",x+w-8-plaque,base+19,plaque,MUTED,2,false);
        } else {
            ui.text(g,count(built)+" / "+count(s.total()),x+w-8-plaque,base+14,plaque,PAPER,2,false);
        }
        ui.text(g,pct(built,s.total()),left,base+9,40,PAPER,0,true);
        ui.text(g,gain(change),left+40,base+9,plaque-40,GREEN,2,true);
        progress(g,left,base+23,plaque,s.before(),built,s.total());
        timeline(ui,g,mx,my,s.duration());
    }

    private void timeline(ClientHubLogistics ui,GuiGraphics g,int mx,int my,int duration) {
        int l=x+4,t=y+h-32,length=w-8;
        int indicator=l+elapsed*length/duration;
        boolean hover=in(mx,my,x,t-10,w,22);
        g.fill(l,t-1,l+length,t+2,EDGE);
        if (elapsed>0) g.fill(l,t-1,indicator,t+2,CYAN);
        for (int i=1;i<10;i++) {
            int p=l+i*length/10;
            g.fill(p,t+3,p+1,t+5,MUTED);
        }
        int n=hover || scrubbing?4:3;
        box(g,indicator-n,t-4,n*2,9,PAPER);
        if (hover || scrubbing) {
            int at=max(x,min(x+w-40,mx-20));
            box(g,at,t-22,40,15,0xff1a3454);
            ui.text(g,clock(timeAt(mx)),at,t-18,40,CYAN,1,true);
        }

        int b=y+h-20;
        String action=playing?"Пауза":elapsed==duration && !compact?"Сначала":"Пуск";
        ui.button(g,x,b,playW(),20,action,CYAN,in(mx,my,x,b,playW(),20));
        int left=x+playW()+1;
        ui.text(g,clock(elapsed)+(compact?"/":" / ")+clock(duration),left,b+6,speedsX()-left-1,PAPER,1,false);
        for (int i=0;i<SPEEDS.length;i++) {
            int sx=speedsX()+i*step(),sw=step()-2;
            boolean active=speed==SPEEDS[i];
            ui.button(g,sx,b,sw,20,"×"+SPEEDS[i],active?CYAN:MUTED,active || in(mx,my,sx,b,sw,20));
            if (active) g.fill(sx+2,b+19,sx+sw-2,b+20,CYAN);
        }
        String lens=compact?"Кино":cinema?"Кино вкл.":"Кино выкл.";
        int cw=listX()-cameraX()-3;
        ui.button(g,cameraX(),b,cw,20,lens,cinema?CYAN:MUTED,in(mx,my,cameraX(),b,cw,20));
        ui.button(g,listX(),b,x+w-listX(),20,"Смены",PAPER,in(mx,my,listX(),b,x+w-listX(),20));
        if (in(mx,my,cameraX(),b,cw,20)) {
            g.renderComponentTooltip(net.minecraft.client.Minecraft.getInstance().font,List.of(
                    Component.literal(cinema?"Остановить камеру":"Включить кинематографическую камеру"),
                    Component.literal("ЛКМ и движение мыши · поворот"),
                    Component.literal("Колесо мыши · масштаб")),mx,my);
        } else if (in(mx,my,x,b,playW(),20)) {
            g.renderComponentTooltip(net.minecraft.client.Minecraft.getInstance().font,List.of(
                    Component.literal("Пробел · пауза или продолжение"),
                    Component.literal("← / → · на 5 секунд назад или вперёд"),
                    Component.literal("Home / End · начало или конец")),mx,my);
        }
    }
}
