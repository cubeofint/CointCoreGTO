package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubHorizon.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import static java.lang.Math.*;

/** Same vector artwork on the two world planes and on the close-up inspection screen. */
final class ClientHubHorizonArt implements ClientHubPanel {
    static final int W=448,H=238;
    static final int WHITE=0xffeff8ff, ICE=0xff5fe6ff, GOLD=0xffffbb62, PURPLE=0xffc7a6ff,
            MINT=0xff72f1c1, TEXT=0xffa4bbd6, LINE=0xff274764, DARK=0xff0a1626, HOVER=0xff21405d;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yy   HH:mm",Locale.ROOT)
            .withZone(ZoneId.of("Europe/Moscow"));
    interface Canvas extends ClientHubSilhouette.Plot {
        void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color);
        void label(String text,int x,int y,int width,float size,int color,boolean bold,int align);
        void face(UUID player,int x,int y,int size);
    }
    private final boolean helios,detail,timeline,local;
    private final View data;
    private final Season page;
    private final int index,hover,unlocked,accent;
    private final ClientHubHelios.Tape tape;
    private final long elapsed;
    private final float t;
    private Canvas g;

    ClientHubHorizonArt(View data,boolean helios,boolean detail,boolean timeline,boolean local,
                        int index,int hover,long now,long elapsed) {
        this.helios=helios; this.detail=detail; this.timeline=timeline; this.local=local;
        this.data=data;
        this.index=index;
        this.hover=hover;
        this.elapsed=elapsed;
        this.t=(now%60000)/1000f;
        this.accent=helios?PURPLE:ICE;
        this.unlocked=data==null?0:data.unlocked();
        this.page=helios || data==null || index<0 || index>=data.seasons().size()?null:data.seasons().get(index);
        this.tape=helios && detail?ClientHubHelios.read(unlocked,index):null;
    }

    private void rect(float x,float y,float w,float h,int color) {
        g.quad(x,y,x,y+h,x+w,y+h,x+w,y,color);
    }

    private void line(float x,float y,float a,float b,float weight,int color) {
        double len=hypot(a-x,b-y);
        if (len<.001) return;
        float dx=(float)((y-b)*weight*.5/len),dy=(float)((a-x)*weight*.5/len);
        g.quad(x-dx,y-dy,x+dx,y+dy,a+dx,b+dy,a-dx,b-dy,color);
    }

    private void arc(float x,float y,float rx,float ry,double start,double turn,float thick,int color) {
        int count=max(4,(int)(56*turn));
        float a=x+rx*(float)cos(start),b=y+ry*(float)sin(start);
        for (int i=1;i<=count;i++) {
            double at=start+2*PI*i*turn/count;
            float u=x+rx*(float)cos(at),v=y+ry*(float)sin(at);
            line(a,b,u,v,thick,color);
            a=u;b=v;
        }
    }

    private void label(String value,int x,int y,int w,float size,int color) {
        g.label(value,x,y,w,size,color,false,0);
    }
    private void title(String value,int x,int y,int w,float size,int color) {
        g.label(value,x,y,w,size,color,true,0);
    }
    private void right(String value,int x,int y,int w,float size,int color) {
        g.label(value,x,y,w,size,color,false,2);
    }
    private void center(String value,int x,int y,int w,float size,int color) {
        g.label(value,x,y,w,size,color,true,1);
    }
    private static String score(int points) {
        return BigDecimal.valueOf(points,3).stripTrailingZeros().toPlainString().replace('.',',')+"%";
    }
    private static String date(long at) { return at<=0?"—":DATE.format(Instant.ofEpochMilli(at)); }

    @Override public void glass(Canvas canvas) {
        g=canvas;
        rect(0,0,W,H,detail?0xf506101f:0xff06101f);
        rect(0,0,W,1.3f,LINE);
        rect(0,0,84,1.3f,accent);
        rect(12,38,424,.8f,LINE);
        rect(12,201,424,.8f,LINE);
        for (int x:new int[]{0,W-2}) {
            rect(x,0,2,13,accent); rect(x,H-13,2,13,accent);
        }
        if (detail) {
            rect(409,8,26,22,hover==11?HOVER:LINE);
            if (helios) rect(270,8,129,22,hover==13?HOVER:LINE);
            if (!helios) {
                if (data!=null && data.seasons().size()>1) {
                    rect(267,8,22,22,hover==9?HOVER:LINE);
                    rect(378,8,22,22,hover==10?HOVER:LINE);
                }
                rect(288,207,147,24,hover==12?HOVER:LINE);
            }
        }
        if (helios) {
            rect(13,47,163,145,0xff0e1931);
            for (int i=0;i<68;i++) {
                float px=18+i*127%153,py=50+i*i*31%138;
                rect(px,py,1,1,0x646e8eb9);
            }
            for (int i=0;i<8;i++) rect(17,54+i*18,155,.45f,0x39294667);
            if (tape==null) recorder(); else telemetry();
            for (int i=0;i<9;i++) {
                int x=13+47*i;
                boolean selected=detail && i==index && i<unlocked;
                rect(x,208,44,22,i>=unlocked?0xff0e1b2b:selected?0xff46356c:hover==i?HOVER:0xff1a3148);
                rect(x,228,44,2,i>=unlocked?LINE:selected?PURPLE:MINT);
            }
            if (tape!=null) {
                rect(189,182,242,2,LINE);
                rect(189,182,242*fraction(),2,PURPLE);
            }
        } else if (timeline) {
            for (int i=0;i<9;i++) {
                var period=page==null?null:page.dates().get(i);
                int y=65+i*15;
                if ((i&1)==0) rect(13,y-3,422,14,0xff101f33);
                rect(17,y,2,8,period==null?LINE:period.end()>0?MINT:period.start()>0?GOLD:LINE);
            }
        } else {
            for (int i=0;i<3;i++) {
                int y=63+30*i;
                rect(13,y,206,27,0xff10243a);
                rect(226,y,209,27,0xff101f33);
                rect(13,y,2,27,i==0?GOLD:LINE);
                rect(226,y,2,27,i==0?GOLD:LINE);
            }
            rect(13,159,422,33,0xff10243a);
            rect(222,164,1,23,LINE);
        }
    }

    private void recorder() {
        float x=94,y=110+3*(float)sin(t*1.9);
        for (int i=0;i<4;i++) {
            arc(x,159,30+10*i,7+2*i,t+.8*i,.85,.85f,0x8c816ccf);
            arc(x,159,30+10*i,7+2*i,t+.8*i,.17,1.3f,PURPLE);
        }
        g.quad(58,y+14,70,158,118,158,130,y+14,0x3945deff);
        for (int i=0;i<9;i++) {
            float h=(float)((t*21+i*7)%27);
            rect(72+i*5,158-h,1,4,0x7660dfff);
        }
        g.quad(x-41,y-17,x,y-35,x+41,y-17,x,y+1,0xff455779);
        g.quad(x-41,y-17,x,y+1,x,y+31,x-41,y+13,0xff243759);
        g.quad(x+41,y-17,x,y+1,x,y+31,x+41,y+13,0xff142340);
        for (int sign:new int[]{-1,1}) {
            line(x,y+1,x+41*sign,y-17,1.5f,ICE);
            line(x,y+31,x+41*sign,y+13,1.5f,0xff7c92bd);
            line(x,y-35,x+41*sign,y-17,1.1f,0xff9fbeee);
            line(x+41*sign,y-17,x+41*sign,y+13,1.1f,0xff7c92bd);
            for (int i=0;i<2;i++) {
                int a=(9+24*i)*sign;
                line(x+a,y+1-abs(a)*.44f,x+a,y+31-abs(a)*.44f,4,GOLD);
                line(x+a,y+1-abs(a)*.44f,x+a-41*sign,y-17-abs(a)*.44f,3,0xff99682e);
            }
            for (int i=0;i<5;i++) rect(x+(14+i*3)*sign,y+7-i*1.3f,1.5f,8,sign==1?PURPLE:ICE);
        }
        line(x,y+1,x,y+31,1,ICE);
        arc(x,78,13,4,t,.92,1.6f,PURPLE);
        rect(x-1,58,2,21,0x889b77ff);
    }

    private float fraction() { return min(1,elapsed/(float)(tape.length()*36L)); }

    private void telemetry() {
        float x=94,y=111;
        int color=index==8?GOLD:index==7?PURPLE:ICE;
        for (int i=0;i<4;i++) arc(x,y,13+i*11,13+i*11,0,1,.65f,0xff2a4060);
        for (int i=0;i<36;i++) {
            double a=PI*i/18;
            float dx=(float)cos(a),dy=(float)sin(a);
            line(x+48*dx,y+48*dy,x+51*dx,y+51*dy,1,i%3==0?color:LINE);
        }
        arc(x,y,55,55,-PI/2,fraction(),1.7f,color);
        double sweep=t*1.5;
        switch (index) {
            case 0,5,7 -> {
                for (int i=0;i<43;i++) {
                    double a=(i/43d+t*.57)%1;
                    float h=2+(float)(abs(sin(a*PI*31))*(a>.7?23:a%.19<.055?13:1));
                    rect(31+i*3,y-h,1.7f,h*2,color);
                }
                if (index==7) for (int i=0;i<3;i++) arc(x,y,9+8*i,9+8*i,-t+i,.64,1,PURPLE);
            }
            case 1,3,6 -> {
                for (int i=0;i<8;i++) {
                    float a=61+i*9;
                    rect(a,y-28,6,56,LINE);
                    float v=(float)(.5+.45*sin(i*.9+t*2));
                    rect(a,y+28-v*56,6,v*56,i==index?GOLD:color);
                }
                float at=y+33*(float)sin(t*2);
                line(42,at,146,at,1.4f,WHITE);
            }
            default -> {
                for (int i=0;i<2;i++) {
                    int s=i==0?-1:1;
                    float a=x+s*(index==8?25:16),b=y+(float)sin(t)*s*6;
                    arc(a,b,13,13,0,1,3,i==0?ICE:GOLD);
                    arc(a,b,19,19,sweep*s,.67,1,i==0?ICE:GOLD);
                    rect(a-3,b-3,6,6,WHITE);
                }
                line(x,y,x+47*(float)cos(sweep),y+47*(float)sin(sweep),1,0xaa81febf);
            }
        }
    }

    @Override public void ink(Canvas canvas) {
        g=canvas;
        title(helios?"Чёрный ящик «Гелиоса»":"Стена инженеров",14,12,249,1.55f,WHITE);
        if (detail) center("×",409,13,26,1.45f,WHITE);
        if (helios) {
            if (detail && hover>=unlocked && hover<9)
                center(HubReactorPhase.ALL.get(hover).label(),270,14,129,.87f,PURPLE);
            else if (detail) center("Расследование",270,14,129,1.04f,PURPLE);
            else right((local?"Просмотр   /   ":"Сигнал   /   ")+unlocked+" из 9",256,14,178,1.04f,PURPLE);
            if (tape==null) {
                center("HELIOS",18,177,154,1,ICE);
                title(data==null?"Поиск связи":unlocked==0?"Питание от резерва":"Сигнал восстановлен",188,59,245,1.36f,WHITE);
                label(unlocked==0?"Первый журнал откроется после":"Доступно записей   "+unlocked+" из 9",189,86,242,1.06f,TEXT);
                label(unlocked==0?"монтажа фундамента «Авроры».":"Выберите восстановленный канал.",189,102,242,1.06f,TEXT);
                label(unlocked==0?"LuV   /   Фундамент":unlocked<9?"Далее   /   "+HubReactorPhase.ALL.get(unlocked).label():
                        "Все каналы восстановлены",189,135,242,1.06f,PURPLE);
                label(detail?"Источник   /   станция «Горизонт»":"ПКМ   /   Открыть архив",189,170,242,1.14f,ICE);
            } else {
                center("Канал 0"+(index+1)+"   /   "+tape.tier(),16,173,157,1.03f,PURPLE);
                title(tape.title(),188,51,246,1.25f,WHITE);
                label(tape.source(),189,70,244,1,TEXT);
                int y=93, remaining=(int)min(tape.length(),elapsed/36);
                for (String line:tape.lines()) {
                    int count=min(remaining,line.length());
                    label(line.substring(0,count)+(count<line.length()?"▏":""),189,y,245,1.04f,WHITE);
                    if (count<line.length()) break;
                    remaining-=count;
                    y+=15;
                }
                label(fraction()<1?"Пробел   /   Весь текст":"Пробел   /   Повтор",189,187,244,.82f,TEXT);
            }
            for (int i=0;i<9;i++) center(ClientHubHelios.TAPES.get(i).tier(),13+i*47,215,44,1,
                    i>=unlocked?0xff708099:i==index && detail?WHITE:MINT);
            return;
        }
        boolean live=data!=null && data.live() && index==0;
        long closed=page==null?0:page.dates().get(8).end();
        String season=page==null?"Аврора":live?"Аврора   /   "+unlocked+" из 9":
                closed>0?"Архив   "+date(closed).substring(0,8):"Архив   "+page.run().toString().substring(0,6);
        if (detail && data!=null && data.seasons().size()>1) {
            center("‹",267,13,22,1.4f,WHITE);
            center(season,290,15,87,.9f,ICE);
            center("›",378,13,22,1.4f,WHITE);
        } else right(season,260,14,detail?135:175,1.08f,ICE);
        if (timeline) {
            title("Монтаж",16,47,155,1,ICE);
            title("Начало   /   МСК",190,47,116,1,TEXT);
            title("Завершение   /   МСК",307,47,130,1,MINT);
            for (int i=0;i<9;i++) {
                int y=65+i*15;
                label(HubReactorPhase.ALL.get(i).label(),25,y,161,1,WHITE);
                if (page!=null) {
                    var p=page.dates().get(i);
                    label(date(p.start()),190,y,115,1,TEXT);
                    label(date(p.end()),307,y,126,1,p.end()>0?MINT:TEXT);
                }
            }
        } else {
            title("Поставщики",14,46,200,1.08f,ICE);
            title("Команды",227,46,200,1.08f,GOLD);
            for (int i=0;i<3;i++) {
                int y=63+i*30;
                if (page!=null && i<page.engineers().size()) {
                    Entry e=page.engineers().get(i);
                    g.face(e.id(),20,y+4,19);
                    title(e.place()+"   "+e.name(),45,y+9,112,1.04f,WHITE);
                    right(score(e.points()),157,y+9,56,.98f,MINT);
                } else label("—",23,y+9,180,1,TEXT);
                if (page!=null && i<page.teams().size()) {
                    Entry e=page.teams().get(i);
                    title(e.place()+"   "+e.name(),235,y+4,137,1,WHITE);
                    label(e.side()==0?"Normal":"Expert",235,y+16,127,.83f,e.side()==0?ICE:GOLD);
                    right(score(e.points()),373,y+9,56,.98f,MINT);
                } else label("—",235,y+9,182,1,TEXT);
            }
            label("Первый рейс «Зенита»",21,163,194,.9f,TEXT);
            label("Последний вклад",232,163,194,.9f,TEXT);
            title(page==null || page.first().isBlank()?"—":page.first(),21,176,194,1.12f,WHITE);
            title(page==null || page.last().isBlank()?"—":page.last(),232,176,194,1.12f,WHITE);
        }
        if (detail) center(timeline?"К поставкам":"Хронология стройки",288,215,147,.95f,ICE);
        else right("ПКМ   /   Подробнее",290,214,144,1,ICE);
        if (page==null || !page.ready()) {
            label(data==null?"Связь с хабом…":page==null?"Ожидание сезона «Авроры»":"Загрузка журнала…",14,214,270,1.02f,TEXT);
        } else {
            var p=page.mine();
            label("Ваш вклад   "+score(p.normal()+p.expert())+"    /    Поставки   "+p.deliveries(),14,207,269,.98f,MINT);
            label("Normal "+score(p.normal())+"    Expert "+score(p.expert())+"    Умбра "+p.crystals(),14,221,269,.92f,TEXT);
        }
    }
}
