package Crazer.cubeofinterest.cointcoregto.client;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubHorizonArt.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubScope.*;
import static java.lang.Math.*;

/** Telescope reticle, spectral instruments, and the archive contact sheet. */
final class ClientHubScopeArt implements ClientHubPanel {
    private static final int W=ClientHubScope.W,H=ClientHubScope.H, BG=0xff071120, TILE=0xff101f34;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yy   HH:mm",Locale.ROOT)
            .withZone(ZoneId.of("Europe/Moscow"));
    private final ClientHubScope s;
    private final ClientHubSilhouette twin=new ClientHubSilhouette(ClientHubSilhouette.Shape.ECHO);
    private final ClientHubSilhouette ship=new ClientHubSilhouette(ClientHubSilhouette.Shape.SEAM);
    private Canvas g;
    int hover=-1;

    ClientHubScopeArt(ClientHubScope scope) { s=scope; }

    record Entry(String title,String source,String[] data,String[] log) {}
    static Entry entry(Target t) {
        return switch (t) {
            case NORMAL -> new Entry("Стук в опорах","Радиопост  /  Первая смена",
                    new String[]{"Полоса приёма     1420 МГц","Три коротких импульса, один длинный","Метки совпали с датчиком опоры"},
                    new String[]{"Сначала я списал это на бурение внизу.",
                            "Но мы сняли питание с антенны,","а в наушниках всё ещё стучало."});
            case EXPERT -> new Entry("Холодный след","Тепловизор  /  Контур охлаждения",
                    new String[]{"На фоне лавы     −214 °C","Провал температуры длился 1 секунду",
                            "Отпечаток повторяет форму кольца"},
                    new String[]{"Я наложила кадр с камеры на телеметрию.",
                            "На стекле ещё нет инея. А в отражении",
                            "инженер уже тянется к рубильнику."});
            case TWIN -> new Entry("Вторая станция","Внешний радар  /  Канал 03",
                    new String[]{"Совпадение с «Горизонтом»     99,87%","Биологических сигнатур     17",
                            "Реактор в критическом состоянии","Временное смещение неизвестно"},
                    new String[]{"Принят зашифрованный пакет.",
                            "В заголовке мой табельный номер.",
                            "В графе отправителя тоже."});
            case BUOY -> new Entry("Пропавший рейс","Буй 17  /  Полётный самописец",
                    new String[]{"Восстановлен маршрут судна «Шов»","Сдвиг по четвёртой оси     17 циклов",
                            "Подпись диспетчера подтверждена"},
                    new String[]{"Два плана полёта с одной контрольной суммой.",
                            "В первом у нас посадка через минуту.",
                            "Во втором диспетчер закрыл доки вчера."});
            case SEAM -> new Entry("Свет в окне","«Шов»  /  Бортовой журнал",
                    new String[]{"Тепловых сигнатур     17","Аварийный маяк исправен",
                            "Запрос на стыковку повторяется"},
                    new String[]{"Мы выключили передатчик и моргнули фарами.",
                            "Три раза быстро, потом один раз долго.",
                            "У вас в зале кто-то мигнул в ответ."});
        };
    }

    private void rect(float x,float y,float w,float h,int color) {
        g.quad(x,y,x,y+h,x+w,y+h,x+w,y,color);
    }
    private void line(float x,float y,float a,float b,float w,int color) {
        float length=(float)hypot(a-x,b-y);
        if (length<.001f) return;
        float u=(y-b)*w*.5f/length,v=(a-x)*w*.5f/length;
        g.quad(x-u,y-v,x+u,y+v,a+u,b+v,a-u,b-v,color);
    }
    private void text(String v,int x,int y,int width,float size,int color) {
        g.label(v,x,y,width,size,color,false,0);
    }
    private void title(String v,int x,int y,int width,float size,int color) {
        g.label(v,x,y,width,size,color,true,0);
    }
    private void center(String v,int x,int y,int width,float size,int color) {
        g.label(v,x,y,width,size,color,true,1);
    }
    private static int tint(Mode mode) {
        return switch (mode) { case SPECTRUM -> ICE; case HEAT -> GOLD; case RADIO -> PURPLE; };
    }
    private void ring(float x,float y,float r,int n,int color) {
        for (int i=0;i<n;i++) {
            double a=PI*2*i/n,b=a+PI*2/n;
            line(x+(float)cos(a)*r,y+(float)sin(a)*r,x+(float)cos(b)*r,y+(float)sin(b)*r,.75f,color);
        }
    }
    private void corners(float x,float y,float w,float h,float len,int color) {
        for (int a=-1;a<=1;a+=2) for (int b=-1;b<=1;b+=2) {
            float u=x+(a==1?w:0),v=y+(b==1?h:0);
            line(u,v,u-a*len,v,1.3f,color); line(u,v,u,v-b*len,1.3f,color);
        }
    }

    /** Drawn inside a clipped viewport. Only the recorded contact is reconstructed in a plate. */
    void optics(Canvas canvas) {
        g=canvas;
        var p=s.plate();
        float x=p.x()+p.w()*.5f,y=p.y()+p.h()*.5f;
        int accent=tint(p.aim().mode());
        var shot=s.find(s.selected);
        if (s.cipher) return;
        if (s.archive && shot==null) {
            rect(p.x(),p.y(),p.w(),p.h(),TILE);
            for (int j=0;j<90;j++) rect(18+j*j*7%279,52+j*71%154,1,1,0x765280b3);
            ring(x,y-13,30,60,LINE); ring(x,y-13,20,48,LINE);
            return;
        }
        for (var t:TARGETS) {
            if (s.archive ? t!=s.selected : !s.visible(t)) continue;
            float f=s.archive?shot.phase():max(0,s.phase(t));
            var b=t.bearing(f);
            float a=p.px(b),d=p.py(b),r=p.pixels();
            if (a<p.x()-r*20 || a>p.x()+p.w()+r*20 || d<p.y()-r*20 || d>p.y()+p.h()+r*20) continue;
            if (t.echo!=null) {
                boolean vessel=t==Target.SEAM;
                (vessel?ship:twin).draw(g,a,d,r*(vessel?9:12),650,vessel?.24:.2*f,vessel?.32:.44,
                        0,.96f,true,f*t.echo.duration*.05);
            } else if (t==Target.BUOY) {
                ring(a,d,r*4,48,0x7787cfff);
                ring(a,d,r*6,48,0x406699dd);
                rect(a-1,d-17,2,34,STEEL);
                rect(a-18,d-3,36,6,0xff235478);
                for (int j=-3;j<=3;j++) rect(a+j*5-1.6f,d-2,3,4,0xff67c0ed);
                rect(a-4,d-7,8,14,WHITE); rect(a-3,d-5,6,9,LINE);
                rect(a-2,d-2,4,4,GOLD);
            }
            if (p.aim().mode()==Mode.HEAT && t==Target.EXPERT && s.stage>=t.stage) {
                // A cold annulus drifting over a hot world, fixed in sky coordinates.
                for (int i=0;i<6;i++) ring(a-r*2,d+r*.65f,r*(5+i*.16f),64,0xa12ddafa);
                ring(a-r*2,d+r*.65f,r*5.4f,64,0xffcbffff);
            }
            if (p.aim().mode()==Mode.HEAT && t==Target.SEAM) {
                for (int j=0;j<17;j++) {
                    float u=a+(j%9-4)*r*.85f,v=d+(j/9-.5f)*r*.7f;
                    rect(u-2,v-2,4,4,0x88ff5b35); rect(u-1,v-1,2,2,0xfffffd8a);
                }
            }
            if (!s.archive && t!=s.selected && s.freight<0) corners(a-5,d-5,10,10,3,TEXT);
        }
        if (!s.archive) for (int i=0;i<2;i++) {
            var b=s.flights[i];
            if (b==null) continue;
            float a=p.px(b),d=p.py(b);
            int color=i==0?ICE:GOLD;
            corners(a-13,d-12,26,24,6,color);
            rect(a-5,d-4,10,8,0xff293a4f); rect(a-3,d-5,6,10,WHITE);
            rect(a-5,d-2,10,4,color); rect(a-1,d+5,2,5,color);
        }
        if (p.aim().mode()==Mode.HEAT) {
            rect(p.x(),p.y(),p.w(),p.h(),0x29ee4814);
            for (int j=0;j<42;j++) rect(p.x()+p.w()-17,y-42+j*2,4,2,
                    0xff000000|(max(24,255-j*5)<<16)|(max(36,240-j*9)<<8)|min(255,60+j*4));
        } else if (p.aim().mode()==Mode.RADIO) {
            rect(p.x(),p.y(),p.w(),p.h(),0x3721247a);
            for (int j=0;j<4;j++) ring(x,y,31+j*23,80,0x557c9cfa);
        }
        if (!s.archive) {
            for (int j=-12;j<=12;j++) rect(x+j*12,77,1,j%3==0?7:3,0xafa7e9ff);
            for (int j=-6;j<=6;j++) rect(27,y+j*12,j%3==0?7:3,1,0xafa7e9ff);
            var focus=s.centered();
            int col=focus==null?accent:MINT;
            corners(x-24,y-24,48,48,8,col);
            for (int j=-1;j<=1;j+=2) {
                line(x+j*7,y,x+j*16,y,.8f,col);
                line(x,y+j*7,x,y+j*16,.8f,col);
            }
            rect(x-1,y-1,2,2,WHITE);
            if (s.exposing) rect(12,46+226f*s.elapsed/EXPOSURE,398,1.5f,MINT);
        }
    }
    private static final int STEEL=0xff9fbed2;

    private void trace(float x,float y,float w,float h,int accent) {
        rect(x,y,w,h,0xd705101e);
        for (int i=1;i<12;i++) rect(x+w*i/12,y,.5f,h,0x50264560);
        float prev=0;
        for (int i=0;i<116;i++) {
            double f=(i+(s.archive?0:s.tick*.6))%116;
            double pulse=f>20 && f<26 || f>38 && f<44 || f>56 && f<62 || f>75 && f<103 ? .8 : .12;
            float v=(float)(h*.42*pulse*sin(f*1.72));
            line(x+w*i/116,y+h/2+prev,x+w*(i+1)/116,y+h/2+v,.7f,accent);
            prev=v;
        }
    }
    @Override public void glass(Canvas canvas) {
        g=canvas;
        var p=s.plate();
        rect(0,0,W,p.y(),BG);
        rect(0,p.y(),p.x(),p.h(),BG);
        rect(p.x()+p.w(),p.y(),W-p.x()-p.w(),p.h(),BG);
        rect(0,p.y()+p.h(),W,H-p.y()-p.h(),BG);
        int color=s.archive?PURPLE:ICE;
        rect(0,0,W,1,LINE); rect(0,0,124,1.4f,color);
        rect(12,40,576,1,LINE);
        rect(410,8,144,26,hover==ARCHIVE?HOVER:TILE);
        rect(562,8,26,26,hover==EXIT?HOVER:TILE);
        if (s.archive && s.shots.size()==TARGETS.size()) rect(220,8,179,26,hover==CIPHER?HOVER:0xff312947);
        if (s.cipher) {
            rect(0,46,W,H-46,BG);
            rect(12,46,576,282,TILE);
            corners(12,46,576,282,14,PURPLE);
            for (int i=0;i<4;i++) {
                int x=144+i*80;
                rect(x,103,71,35,BG);
                if (i<s.pulse.length()) {
                    int w=s.pulse.charAt(i)=='.'?9:49;
                    rect(x+(71-w)/2,116,w,9,s.decoded()?MINT:ICE);
                }
            }
            trace(93,154,408,48,s.decoded()?MINT:PURPLE);
            if (!s.decoded()) for (int i=0;i<3;i++) rect(94+i*137,230,129,36,hover==TAP+i?HOVER:LINE);
            return;
        }
        corners(12,46,p.w(),p.h(),12,tint(p.aim().mode()));
        if (s.archive) {
            var shot=s.find(s.selected);
            rect(12,223,298,55,TILE);
            if (shot!=null) trace(12,186,298,30,tint(p.aim().mode()));
            rect(323,46,265,232,TILE);
            rect(335,167,241,1,LINE);
            for (int i=0;i<5;i++) {
                int x=12+i*115;
                boolean selected=s.selected.ordinal()==i;
                rect(x,291,111,37,hover==i?HOVER:selected?0xff24345a:TILE);
                rect(x,291,111,1.5f,selected?PURPLE:s.find(TARGETS.get(i))!=null?MINT:LINE);
            }
            return;
        }
        rect(13,47,396,21,0xc0061121);
        rect(13,250,396,22,0xc0061121);
        if (s.lens.mode()==Mode.RADIO) trace(258,251,150,20,PURPLE);
        for (int i=0;i<5;i++) {
            var t=TARGETS.get(i);
            boolean selected=s.selected==t && s.freight<0;
            int y=70+i*30;
            rect(422,y,166,28,hover==i?HOVER:selected?0xff153550:TILE);
            rect(422,y,2,28,s.find(t)!=null?MINT:selected?ICE:LINE);
        }
        for (int i=0;i<2;i++) rect(422+i*84,245,82,28,hover==CARGO+i?HOVER:TILE);
        for (var m:Mode.values()) {
            int x=12+m.ordinal()*95;
            rect(x,285,91,31,hover==DIAL+m.ordinal()?HOVER:TILE);
            if (s.lens.mode()==m) rect(x,314,91,2,tint(m));
        }
        rect(308,285,29,31,hover==LESS?HOVER:TILE);
        rect(381,285,29,31,hover==MORE?HOVER:TILE);
        boolean ready=s.centered()!=null && s.find(s.centered())==null && s.connected;
        rect(422,285,166,31,ready?(hover==SCAN?0xff268399:0xff106477):TILE);
        if (s.exposing) rect(422,313,166f*s.elapsed/EXPOSURE,3,MINT);
    }

    private static String coord(float yaw,float pitch) {
        return String.format(Locale.ROOT,"AZ  %05.1f°    EL  %+.1f°",yaw<0?yaw+360:yaw,pitch);
    }

    @Override public void ink(Canvas canvas) {
        g=canvas;
        title(s.archive?"Авария «Гелиоса»":"Обсерватория",13,13,220,1.62f,WHITE);
        if (s.archive && s.shots.size()==TARGETS.size())
            center(s.cipher?"К уликам":"Расшифровать пакет",220,16,179,1.08f,PURPLE);
        else text(s.local?"Учебный режим":s.archive?"Архив станции":"Горизонт   /   Кольцо 08",205,16,165,.98f,s.local?GOLD:TEXT);
        center(s.archive?s.fromWall?"К записям":"К телескопу":"Расследование   "+s.shots.size()+"/5",410,16,144,1.06f,s.archive?ICE:PURPLE);
        center("×",562,14,26,1.35f,WHITE);
        if (s.cipher) {
            center(s.decoded()?"Пакет принят   /   Гелиос":"Повторите световой сигнал «Шва»",24,66,552,1.42f,s.decoded()?MINT:WHITE);
            if (s.decoded()) {
                center("За секунду до аварии   /   Пульт 02",30,220,540,1.13f,ICE);
                center("«Рубильник я опустил сам. У нас на экране два кольца.",30,248,540,1.16f,WHITE);
                center("Когда я отключил первое, во втором зажёгся свет.",30,270,540,1.16f,WHITE);
                center("Если слышите стук, значит, вы на другом конце».",30,292,540,1.16f,WHITE);
            } else {
                center("Короткий",94,243,129,1.12f,WHITE);
                center("Длинный",231,243,129,1.12f,WHITE);
                center("Сбросить",368,243,129,1.12f,WHITE);
                center(s.pulse.length()==4?"Нет ответа. Сбросьте код и сверьтесь с журналом судна.":
                        "Сравните данные радиопоста с последней записью экипажа.",24,291,552,1.03f,s.pulse.length()==4?GOLD:TEXT);
            }
            return;
        }
        if (s.archive) { dossier(); return; }
        title(coord(s.lens.yaw(),s.lens.pitch()),23,53,233,.96f,WHITE);
        g.label(s.lens.mode().label+"   /   ×"+s.lens.zoom(),244,53,154,1,tint(s.lens.mode()),true,2);
        String target=s.freight>=0?"Зенит   /   "+(s.freight==0?"Normal":"Expert"):
                name(s.centered()==null?s.selected:s.centered());
        text((s.freight>=0 || s.following?"Захват   /   ":"Цель   /   ")+target,23,257,227,.95f,WHITE);
        title("Объекты",423,52,98,1.1f,WHITE);
        g.label("Канал",505,53,76,.93f,TEXT,false,2);
        for (var t:TARGETS) {
            int y=79+t.ordinal()*30;
            boolean found=s.find(t)!=null;
            title(name(t),431,y,97,1,found?MINT:s.visible(t)?WHITE:TEXT);
            boolean locked=s.stage<t.stage;
            String value=locked?ClientHubHelios.TAPES.get(t.stage-1).tier():
                    s.phase(t)<0?s.countdown(t):t.mode.label;
            g.label(value,525,y,55,.91f,locked?TEXT:s.phase(t)<0?GOLD:tint(t.mode),false,2);
        }
        title("Зенит   /   Подлёт",423,227,165,1.03f,WHITE);
        for (int i=0;i<2;i++) {
            boolean active=s.flights[i]!=null;
            center((i==0?"Normal":"Expert")+(active?" •":"   —"),422+i*84,254,82,.98f,active?(i==0?ICE:GOLD):TEXT);
        }
        for (var m:Mode.values()) center(m.label,12+m.ordinal()*95,295,91,1.04f,s.lens.mode()==m?tint(m):TEXT);
        center("−",308,294,29,1.3f,WHITE); center("+",381,294,29,1.3f,WHITE);
        center("×"+s.lens.zoom(),337,295,44,1.06f,WHITE);
        center(s.hint(),422,295,166,.99f,s.exposing?MINT:WHITE);
        text("ЛКМ   /   Наведение       Колесо   /   Зум       1–3   /   Канал       Пробел   /   Снимок",13,323,570,.92f,TEXT);
    }

    private void dossier() {
        var t=s.selected;
        var shot=s.find(t);
        var e=entry(t);
        title(shot==null?name(t):e.title,335,58,242,1.42f,WHITE);
        if (shot==null) {
            center("?",12,103,298,2.4f,PURPLE);
            center("Снимок отсутствует",12,162,298,1.08f,TEXT);
            title("Условия наблюдения",23,234,273,1.1f,ICE);
            text(ClientHubHelios.TAPES.get(t.stage-1).tier()+"   /   "+t.mode.label+"   /   Зум от ×2",23,255,273,1,TEXT);
            text("Начальные координаты",335,94,236,1,TEXT);
            title(coord(t.origin.yaw(),t.origin.pitch()),335,117,236,1.14f,ICE);
            text(t.echo==null?"Постоянный источник":"Кратковременный контакт",335,140,238,1,WHITE);
            text("В обсерватории выберите объект",335,186,238,1.04f,TEXT);
            text("и нужный канал. Дождитесь сигнала",335,205,238,1.04f,TEXT);
            text("и нажмите «Сканировать».",335,224,238,1.04f,TEXT);
            text("/observatory    /    Путь к телескопу",335,254,238,1,ICE);
        } else {
            var lens=shot.lens();
            title(shot.observer(),23,234,108,1.12f,MINT);
            g.label(DATE.format(Instant.ofEpochMilli(shot.time()))+" МСК",133,234,165,.96f,TEXT,false,2);
            text(coord(lens.yaw(),lens.pitch())+"    /    "+lens.mode().label+"   ×"+lens.zoom(),23,255,273,.95f,WHITE);
            for (int i=0;i<e.data.length;i++)
                text(e.data[i],335,88+i*18,240,1.02f,i==0?ICE:TEXT);
            title(e.source,335,180,242,1.04f,PURPLE);
            for (int i=0;i<e.log.length;i++) text(e.log[i],335,204+i*19,242,1,WHITE);
        }
        for (int i=0;i<5;i++) {
            var item=TARGETS.get(i);
            center(name(item),12+i*115,299,111,1,WHITE);
            center(s.find(item)==null?"Нет данных":"Получено",12+i*115,315,111,.81f,s.find(item)==null?TEXT:MINT);
        }
    }
}
