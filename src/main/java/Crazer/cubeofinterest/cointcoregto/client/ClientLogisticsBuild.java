package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.Phase;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Local controls affect the camera only. No time-based prediction of placed blocks. */
final class ClientLogisticsBuild {
    private static final int PAPER=0xffeff6ff,MUTED=0xffa0b6d2,CYAN=0xff56e5ff,GOLD=0xffffbf72,
            GREEN=0xff65ebbf,EDGE=0xff27415e,CARD=0xff101f36;
    private static final int[] IDLE={-1,-1,-1,-1};
    private final ClientLogisticsReactor model=new ClientLogisticsReactor();
    final ClientLogisticsStation station=new ClientLogisticsStation();
    private HubReactorBuildView view;
    private BitSet installed;
    private final int[] drones=new int[4];
    private long opened,lastFrame,received,ageAtReceipt;
    private boolean hub,unavailable,rotate=true;
    private float yaw=-30,pitch=20,zoom=1;
    private int x,y,w,h,canvas,right,wide,controls;
    private boolean small;

    void layout(int left,int top,int width,int height) {
        x=left+10; y=top+34; w=width-20; h=height-44;
        small=h<222 || w<410;
        wide=Math.min(218,Math.max(127,w*39/100));
        canvas=w-wide-8;
        right=x+canvas+8;
        controls=y+h-20;
        station.layout(x,y,w,h);
    }

    void open(long now) {
        opened=lastFrame=now;
        unavailable=false;
        view=null;
    }

    void close() {
        model.close();
        station.clear();
        view=null;
        installed=null;
    }

    void update(HubReactorBuildView data,boolean onHub,long age,long now) {
        hub=onHub;
        unavailable=data==null;
        if (unavailable) return;
        if (view==null || data.layout()!=view.layout() || data.now()<view.now()) model.close();
        view=data;
        installed=view.owned();
        received=now;
        ageAtReceipt=age;
        for (int i=0;i<4;i++) drones[i]=view.targets().get(i);
    }

    private long age(long now) { return ageAtReceipt+Math.max(0,now-received); }
    void renderStation(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now) {
        station.render(ui,g,mx,my,now,view,live(now),connecting(now),age(now));
    }
    boolean live(long now) { return !unavailable && view!=null && now-received<=4500 && age(now)<14_000; }
    boolean connecting(long now) { return !unavailable && view==null && now-opened<5000; }
    private boolean site() { return view!=null && !view.parts().isEmpty(); }
    private boolean in(double mx,double my,int a,int b,int width,int height) {
        return mx>=a && mx<a+width && my>=b && my<b+height;
    }

    private void zoom(double d) { zoom=(float)Math.max(.72,Math.min(1.85,zoom+d*.1)); }
    boolean scroll(double mx,double my,double delta) {
        if (!site() || !in(mx,my,x,y,canvas,h-23)) return false;
        zoom(delta);
        return true;
    }

    boolean drag(double mx,double my,double dx,double dy) {
        if (!site() || !in(mx,my,x,y,canvas,h-23)) return false;
        rotate=false;
        yaw=(float)((yaw+dx*.86)%360);
        pitch=(float)Math.max(3,Math.min(72,pitch+dy*.6));
        return true;
    }

    boolean click(double mx,double my,Connection link) {
        if (!site()) return false;
        if (in(mx,my,x,controls,canvas,20)) {
            if (mx>=x+canvas-21) zoom(1);
            else if (mx>=x+canvas-46) zoom(-1);
            else if (mx>=x+canvas-94) { yaw=-30; pitch=20; zoom=1; }
            else rotate=!rotate;
            return true;
        }
        if (!hub && live(Util.getMillis()) && in(mx,my,right,controls,wide,20)) {
            var mc=Minecraft.getInstance();
            var listener=mc.getConnection();
            if (listener!=null && link.isConnected() && link==ClientHub.connection()) {
                mc.setScreen(null);
                listener.sendCommand("hub");
            }
            return true;
        }
        return in(mx,my,x,y,canvas,h-23);
    }

    private static String number(long n) { return n<1000?Long.toString(n):number(n/1000)+" "+Long.toString(1000+n%1000).substring(1); }
    private static String supplies(HubReactorBuildView.Supplies data) {
        return number(data.items())+" шт."+(data.fluid()==0?"":"   ·   "+number(data.fluid())+" мБ");
    }
    private static String pct(int n) { return n/100+(n%100>=10?","+(n/10%10):"")+"%"; }
    private static String two(long n) { return n<10?"0"+n:Long.toString(n); }
    private static String clock(long ms) {
        long s=(ms+999)/1000;
        return s>=3600?two(s/3600)+":"+two(s/60%60)+":"+two(s%60):two(s/60)+":"+two(s%60);
    }

    private void bar(GuiGraphics g,int l,int t,int width,int height,int amount,int total,int color) {
        g.fill(l,t,l+width,t+height,EDGE);
        int n=(int)((long)width*amount/Math.max(1,total));
        if (n>0) g.fill(l,t,l+Math.min(width,n),t+height,color);
    }

    void render(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now) {
        boolean live=live(now);
        long age=age(now);
        if (!site()) {
            box(g,x,y,w,h,CARD);
            String message=connecting(now)?"Получаем данные площадки":!live?"Нет данных от хаба":view.phase().title;
            ui.text(g,message,x+8,y+h/2-14,w-16,live?PAPER:GOLD,1,true);
            ui.text(g,live?"Для показа модели нужна площадка реактора в хабе":"Данные обновятся автоматически",
                    x+8,y+h/2+5,w-16,MUTED,1,false);
            return;
        }

        boolean active=live && view.inShift(age) && view.phase()==Phase.BUILDING && age<=1800;
        int workers=0;
        if (active) for (int target:drones) if (target>=0) workers++;
        if (rotate) yaw=(yaw+Math.min(100,Math.max(0,now-lastFrame))*.009f)%360;
        lastFrame=now;
        box(g,x-1,y-1,canvas+2,h-23,EDGE);
        model.draw(g,x,y,canvas,h-25,view,installed,active?drones:IDLE,yaw,pitch,zoom,now-opened,
                live && view.phase()==Phase.ONLINE,0,null);
        String state=!live?"Последние данные":view.phase().title;
        int ink=!live || view.phase()==Phase.BLOCKED || view.phase()==Phase.OCCUPIED
                || view.phase()==Phase.PAUSED?GOLD:view.complete()?GREEN:CYAN;
        int labelWidth=canvas>=225?canvas-100:canvas-16;
        if (zoom>1.03f) g.fill(x,y,x+canvas,y+21,0xd809172c);
        ui.text(g,state,x+8,y+7,labelWidth,ink,0,true);
        if (canvas>=225) ui.text(g,"Дроны  "+workers+" / 4",x+canvas-95,y+7,87,MUTED,2,false);
        else if (!view.complete()) {
            box(g,x+3,y+h-45,73,17,0xe90a172b);
            ui.text(g,"Дроны  "+workers+" / 4",x+8,y+h-41,64,PAPER,0,false);
        }

        String auto=canvas<190?"Авто":rotate?"Вращение вкл.":"Вращение выкл.";
        int autoW=canvas-96;
        ui.button(g,x,controls,autoW,20,auto,rotate?CYAN:MUTED,in(mx,my,x,controls,autoW,20));
        int reset=x+canvas-93;
        ui.button(g,reset,controls,44,20,"Сброс",PAPER,in(mx,my,reset,controls,44,20));
        ui.button(g,x+canvas-46,controls,21,20,"−",PAPER,in(mx,my,x+canvas-46,controls,21,20));
        ui.button(g,x+canvas-21,controls,21,20,"+",PAPER,in(mx,my,x+canvas-21,controls,21,20));

        int pad=wide<160?7:11;
        int l=right+pad, span=wide-2*pad;
        int space=h-24;
        int topH=space*38/100, midH=space*35/100;
        int mid=y+topH+4, bottom=mid+midH+4;
        box(g,right,y,wide,topH,CARD);
        box(g,right,mid,wide,midH,CARD);
        box(g,right,bottom,wide,controls-4-bottom,CARD);
        int total=view.parts().size(), built=view.built();
        int t=y+Math.max(5,topH/9);
        ui.text(g,"Реактор",l,t,span-41,PAPER,0,true);
        ui.text(g,pct(10000*built/total),l+span-44,t,44,GREEN,2,true);
        t=y+topH*34/100;
        ui.text(g,(wide>=170?"Блоки   ":"")+number(built)+" / "+number(total),l,t,span,PAPER,0,false);
        int track=y+topH*56/100;
        bar(g,l,track,span,small?4:6,built,total,GREEN);
        if (view.funded()>built) {
            int from=l+span*built/total,to=l+span*view.funded()/total;
            if (to>from) g.fill(from,track,to,track+(small?4:6),0xff3775bc);
        }
        int remaining=Math.max(0,view.funded()-built);
        ui.text(g,doneLabel(remaining),l,y+topH*74/100,span,view.complete()?GREEN:MUTED,0,false);
        for (int i=0;i<2;i++) {
            int val=i==0?view.normal():view.expert();
            int color=i==0?CYAN:GOLD;
            int row=mid+i*midH/2;
            int ty=row+Math.max(4,midH/10);
            ui.text(g,i==0?"Normal":"Expert",l,ty,span-44,color,0,false);
            ui.text(g,pct(val),l+span-44,ty,44,PAPER,2,false);
            bar(g,l,row+midH*32/100,span,small?3:4,val,10000,color);
        }

        boolean done=view.complete();
        boolean shift=view.inShift(age);
        String info=!live?"Нет связи с хабом":done?"Состояние ядра":view.demo()?"Демо":shift?"До конца смены":"До начала смены";
        String time=!live?"—":done?view.phase()==Phase.ONLINE?"В сети":view.phase()==Phase.IGNITION?"Запуск":"Подготовка":
                view.demo()?"Без расписания":clock(view.untilBoundary(age));
        int clockH=controls-4-bottom;
        ui.text(g,info,l,bottom+Math.max(4,clockH/7),span,MUTED,0,false);
        int line=bottom+clockH*55/100;
        ui.text(g,time,l,line,span,live?PAPER:GOLD,0,true);
        if (live && !done && !view.demo() && !shift && span>=144)
            ui.text(g,view.nextShift(age),l+span-78,line,78,CYAN,2,false);
        boolean travel=live && !hub;
        boolean hover=travel && in(mx,my,right,controls,wide,20);
        box(g,right,controls,wide,20,travel?hover?0xff347df0:0xff235ccc:CARD);
        ui.text(g,hub?"Вы в хабе":"Перейти в хаб",right+3,controls+6,wide-6,travel?PAPER:MUTED,1,travel);

        if (in(mx,my,right,y,wide,topH)) {
            g.renderComponentTooltip(Minecraft.getInstance().font,List.of(Component.literal(view.name()),
                    Component.literal("Установлено блоков   "+number(built)),
                    Component.literal("Доступно по поставкам   "+number(view.funded()))),mx,my);
        } else if (in(mx,my,right,mid,wide,midH)) {
            g.renderComponentTooltip(Minecraft.getInstance().font,List.of(Component.literal("Сдано материалов"),
                    Component.literal("Normal   "+supplies(view.normalSupply())),
                    Component.literal("Expert   "+supplies(view.expertSupply()))),mx,my);
        } else if (in(mx,my,x,controls,autoW,20)) {
            g.renderComponentTooltip(Minecraft.getInstance().font,List.of(Component.literal("Автоматическое вращение"),
                    Component.literal("ЛКМ и движение мыши · поворот"),
                    Component.literal("Колесо мыши · масштаб")),mx,my);
        }
    }

    private String doneLabel(int remaining) {
        return view.complete()?"Монтаж завершён":"К монтажу  "+number(remaining);
    }
}
