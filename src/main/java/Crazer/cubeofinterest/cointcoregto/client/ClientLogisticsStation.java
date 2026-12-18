package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.Target;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubCircuits.NAMES;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;
import static java.lang.Math.*;

/** Local inspection of the construction subscription. No changes to the site, team or dimension. */
final class ClientLogisticsStation {
    private static final int PAPER=0xffeff6ff,MUTED=0xffa0b6d2,CYAN=0xff56e5ff,GOLD=0xffffbf72,
            GREEN=0xff65ebbf,EDGE=0xff27415e,CARD=0xff101f36,DARK=0xff091326;
    private ClientLogisticsStationData data;
    private ClientLogisticsStationLayout layout;
    private int px=-1,py=-1;
    private int pinned;
    private List<Target> choices=List.of();
    private int variant;
    private ClientHubRoute chart;
    private ClientHubRoute.Path preview;
    private Target previewGoal;
    private HubStationBoard.Pose previewPose;
    private int endpoint;
    private int origin=-1;

    void layout(int x,int y,int w,int h) {
        layout=new ClientLogisticsStationLayout(x,y,w,h,HubOrbitLift.station(Minecraft.getInstance().level));
    }
    void clear() {
        pinned=0;
        data=null;
        choices=List.of();
        chart=null;
        preview=null;
        previewGoal=null;
    }
    private int selected() {
        if (pinned>0) return pinned;
        var nav=ClientHubNavigation.current();
        if (layout.navigation() && nav!=null) return nav.target.sector;
        return data==null?1:sector(data.focus());
    }

    private int sector(int index) { return data==null?index:ClientLogisticsStationData.sector(index); }
    private int index(int sector) { return data==null?sector:ClientLogisticsStationData.stage(sector); }
    private int hit(double mx,double my) {
        int raw=layout.hit(mx,my,px,py);
        return mx>=layout.right()?sector(raw):raw;
    }

    private Target destination() {
        int id=selected();
        if (choices.isEmpty() || choices.get(0).sector!=id) {
            choices=Target.choices(id);
            var nav=ClientHubNavigation.current();
            variant=nav==null?0:max(0,choices.indexOf(nav.target));
        }
        return choices.get(variant);
    }

    boolean click(double mx,double my) {
        if (layout==null || data==null && !layout.navigation()) return false;
        if (layout.navigation()) {
            var goal=destination();
            int hit=layout.navHit(mx,my,choices.size()>1);
            if (hit!=0) {
                if (hit==2) {
                    var nav=ClientHubNavigation.current();
                    if (nav!=null && nav.target==goal) ClientHubNavigation.stop();
                    else ClientHubNavigation.start(goal);
                } else {
                    pinned=goal.sector;
                    variant=floorMod(variant+hit,choices.size());
                }
                return true;
            }
        }
        int target=hit(mx,my);
        pinned=target==pinned && !layout.navigation()?0:target;
        if (layout.navigation() && target>0 && mx<layout.right()) {
            destination();
            // A click directly on a spoke chooses its side. A list entry keeps the last choice.
            double nearest=Double.MAX_VALUE;
            for (int i=0;i<choices.size();i++) {
                Target t=choices.get(i);
                int point=ClientHubRoute.destination(t,pose(t));
                if (point<0) continue;
                double d=hypot(mx-layout.u(ClientHubRoute.x(point)),my-layout.v(ClientHubRoute.z(point)));
                if (d<nearest) { nearest=d; variant=i; }
            }
        }
        return true;
    }

    boolean scroll(double mx,double my,double delta) {
        if (layout==null || data==null && !layout.navigation() || mx<layout.x() || my<layout.y() || mx>=layout.x()+layout.width()
                || my>=layout.y()+layout.height() || delta==0) return false;
        pinned=sector(max(1,min(9,index(selected())+(delta>0?-1:1))));
        return true;
    }

    boolean key(int key) {
        if (layout==null || data==null && !layout.navigation()) return false;
        if (key>=49 && key<=57) pinned=sector(key-48);
        else if (key==265 || key==263) pinned=sector(max(1,index(selected())-1));
        else if (key==264 || key==262) pinned=sector(min(9,index(selected())+1));
        else if (key==268 || key==48) pinned=0;
        else return false;
        return true;
    }

    void render(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now,HubReactorBuildView view,
                boolean live,boolean connecting,long age) {
        if (view==null) data=null;
        else if (data==null || data.view()!=view) data=ClientLogisticsStationData.read(view);
        var l=layout;
        int x=l.x(),y=l.y(),h=l.mapHeight(),width=l.mapWidth();
        if (data==null && !l.navigation()) {
            box(g,x,y,l.width(),h,CARD);
            String reason=connecting?"Получаем схему станции":!live?"Нет данных от хаба":
                    view.parts().isEmpty()?view.phase().title:"Для этой конструкции нет схемы питания";
            ui.text(g,reason,x+5,y+h/2-14,l.width()-10,PAPER,1,true);
            ui.text(g,live?"Нужна площадка реактора «Аврора»":"Данные обновятся автоматически",
                    x+5,y+h/2+5,l.width()-10,MUTED,1,false);
            return;
        }
        var state=data==null?ClientHubPower.liveFrame(now):data.lighting(ClientHubPower.liveFrame(now),live);
        int powered=data==null?state.circuits():data.powered();
        var mc=Minecraft.getInstance();
        var player=mc.player;
        boolean here=player!=null && HubOrbitLift.station(mc.level)
                && hypot(player.getX()-.5,player.getZ()-.5)<=253;
        px=here?l.u(player.getX()-.5):-1;
        py=here?l.v(player.getZ()-.5):-1;
        int hover=hit(mx,my);
        int focus=hover!=0?hover:selected();
        g.flush();
        ClientLogisticsAtlas.sky(g,x,y,width,h);
        g.fill(x,y,x+width,y+h,0x6506132c);
        g.flush();
        var map=new ClientLogisticsStationMap(g,l,state,focus,live,now);
        map.draw();
        if (l.navigation() && player!=null)
            route(map,ClientHubRoute.cell(player.getBlockX(),player.getBlockZ()),now);
        g.flush();
        for (int id=1;id<=9;id++) {
            int a=l.markerX(id,px,py),b=l.markerY(id,px,py);
            boolean on=data==null?state.power(id,l.markerRadius(id))>.5:index(id)<=powered;
            int color=id==focus?CYAN:on?GREEN:data!=null && index(id)==data.focus()?GOLD:MUTED;
            box(g,a-7,b-7,14,14,color);
            if (id!=focus) box(g,a-6,b-6,12,12,DARK);
            ui.text(g,Integer.toString(index(id)),a-6,b-4,12,id==focus?DARK:color,1,true);
        }
        if (here) {
            g.flush();
            new ClientLogisticsStationMap(g,l,state,focus,live,now).player(px,py,player.getYRot());
            g.flush();
        }
        ui.text(g,"Горизонт",x+7,y+7,width-65,PAPER,0,true);
        String header=powered<0?"Палуба":powered==0?HubStationSystems.system(0):powered+" / 9"+(live && width>=194?" в сети":"");
        ui.text(g,header,x+width-79,y+7,72,powered==0?GOLD:live?GREEN:MUTED,2,true);
        String subtitle=here?"Вы · "+NAMES[ClientHubCircuits.sector(player.getBlockX(),player.getBlockZ())]:
                pinned==0?"Текущий этап":"Автовыбор · 0";
        if (here && pinned!=0 && width>=250 && data!=null) subtitle+="   ·   Автовыбор  0";
        ui.text(g,subtitle,x+6,y+h-15,width-12,live || l.navigation()?MUTED:GOLD,1,false);
        details(ui,g,data==null?selected():focus,live,age);
        if (l.navigation()) controls(ui,g,mx,my);
        if (data!=null && hover!=0 && (l.side()<200 || my>=l.listTop() && mx>=l.right())) {
            int stage=index(hover);
            var c=data.course(stage);
            g.renderComponentTooltip(mc.font,List.of(Component.literal(NAMES[hover]),
                    Component.literal(HubStationSystems.system(stage)),
                    Component.literal(c.phase().label()), Component.literal(data.status(stage,live,age)),
                    Component.literal("Щелчок · закрепить   0 · текущий этап")),mx,my);
        }
    }

    private static HubStationBoard.Pose pose(Target target) {
        var id=ClientHubRoute.board(target);
        return id==null?HubStationBoard.Pose.DEFAULT:ClientHubBoards.saved(id);
    }

    private void route(ClientLogisticsStationMap map,int here,long now) {
        var goal=destination();
        var nav=ClientHubNavigation.current();
        if (nav!=null && nav.target==goal) {
            previewGoal=null;
            endpoint=nav.goal();
            map.route(nav.path(),nav.start(),goal,endpoint,now);
            return;
        }
        // Preview the nominal deck. Once walking, use the actual path including local detours.
        var offset=pose(goal);
        if (previewGoal!=goal || origin!=here || !offset.equals(previewPose)) {
            if (chart==null) chart=new ClientHubRoute();
            previewGoal=goal;
            previewPose=offset;
            origin=here;
            endpoint=ClientHubRoute.destination(goal,offset);
            preview=chart.find(here,endpoint);
        }
        map.route(preview,0,goal,endpoint,now);
    }

    private void controls(ClientHubLogistics ui,GuiGraphics g,int mx,int my) {
        var goal=destination();
        var nav=ClientHubNavigation.current();
        boolean stop=nav!=null && nav.target==goal,multiple=choices.size()>1;
        int x=layout.x(),y=layout.navTop(),w=layout.mapWidth(),pad=multiple?23:0;
        int hit=layout.navHit(mx,my,multiple);
        if (multiple) {
            ui.button(g,x,y,20,20,"‹",PAPER,hit==-1);
            ui.button(g,x+w-20,y,20,20,"›",PAPER,hit==1);
        }
        String action=w-2*pad<155?(stop?"×  ":"→  "):(stop?"Отключить · ":"Маршрут · ");
        ui.button(g,x+pad,y,w-pad*2,20,action+goal.title,stop?GOLD:0xff000000|goal.color,hit==2);
        if (hit==2) g.renderComponentTooltip(Minecraft.getInstance().font,List.of(
                Component.literal(goal.title),Component.literal(stop?"Отключить дорожку":"Проложить путь по палубе")),mx,my);
    }

    private void details(ClientHubLogistics ui,GuiGraphics g,int id,boolean live,long age) {
        var l=layout;
        int a=l.right(),y=l.y(),w=l.side(),height=l.listTop()-y-5;
        int pad=w<165?6:9,left=a+pad,span=w-2*pad;
        box(g,a,y,w,height,CARD);
        ui.text(g,data==null?NAMES[id]:HubStationSystems.system(index(id)),left,y+8,span,PAPER,0,true);
        if (data!=null) powerDetails(ui,g,index(id),live,age,left,y,span,height);
        else {
            var goal=destination();
            ui.text(g,"Пункт назначения",left,y+26,span,MUTED,0,false);
            ui.text(g,goal.title,left,y+44,span,0xff000000|goal.color,0,true);
            String position=endpoint<0?"Нет места у табло":
                    "X "+ClientHubRoute.x(endpoint)+"   Y "+HubOrbitLift.DECK+"   Z "+ClientHubRoute.z(endpoint);
            ui.text(g,position,left,y+58,span,PAPER,0,false);
            var nav=ClientHubNavigation.current();
            boolean active=nav!=null && nav.target==goal;
            var path=active?nav.path():preview;
            String distance=path==null?"Путь пока недоступен":
                    "По палубе · "+(active?nav.remaining():(int)ceil(path.remaining(0)))+" м";
            ui.text(g,distance,left,y+72,span,CYAN,0,false);
            ui.text(g,"1–9  Выбор сектора",left,y+90,span,MUTED,0,false);
            ui.text(g,"‹  ›  Выбор цели",left,y+103,span,MUTED,0,false);
        }
        sectors(ui,g,index(id),a,w);
    }

    private void powerDetails(ClientHubLogistics ui,GuiGraphics g,int id,boolean live,long age,
                              int left,int y,int span,int height) {
        var c=data.course(id);
        int tint=live && id<=data.powered()?GREEN:live && id==data.focus()?CYAN:GOLD;
        ui.text(g,c.phase().label(),left,y+23,span,MUTED,0,false);
        int step=(height-59)/3;
        for (int i=0;i<3;i++) {
            int top=y+39+i*step;
            int pct=i==0?c.normal():i==1?c.expert():c.percent();
            int color=i==0?CYAN:i==1?GOLD:GREEN;
            String label=i==0?"Normal":i==1?"Expert":"Монтаж";
            if (i==2 && span>=171) label+="   "+c.built()+" / "+c.total();
            ui.text(g,label,left,top,span-35,color,0,false);
            ui.text(g,pct+"%",left+span-35,top,35,PAPER,2,false);
            g.fill(left,top+11,left+span,top+14,EDGE);
            if (pct>0) g.fill(left,top+11,left+span*pct/100,top+14,color);
        }
        ui.text(g,data.status(id,live,age),left,y+height-15,span,tint,0,false);
    }

    private void sectors(ClientHubLogistics ui,GuiGraphics g,int id,int a,int w) {
        var l=layout;
        for (int i=1;i<=9;i++) {
            int color=data==null?CYAN:i<=data.powered()?GREEN:i==data.focus()?GOLD:MUTED;
            int fill=i==id?0xff1a4165:i%2==0?0xff101f36:0xff0d1a2e;
            if (l.list()) {
                int top=l.listTop()+(i-1)*l.row(),ty=top+(l.row()-8)/2;
                g.fill(a,top,a+w,top+l.row(),fill);
                if (i==id) g.fill(a,top,a+2,top+l.row(),CYAN);
                ui.text(g,"0"+i,a+7,ty,17,color,0,false);
                String name=data!=null?HubStationSystems.system(i):switch(i) {
                    case 1 -> "Зал прибытия и лифты";
                    case 4 -> "Параллакс и западный мост";
                    case 9 -> "Реактор «Аврора»";
                    default -> NAMES[i];
                };
                ui.text(g,name,a+27,ty,w-(data==null?34:66),i==id?PAPER:MUTED,0,false);
                if (data!=null) ui.text(g,data.course(i).phase().tier,a+w-38,ty,30,color,2,false);
            } else {
                int leftCell=l.cell(i-1),rightCell=l.cell(i)-1;
                g.fill(leftCell,l.listTop(),rightCell,l.listTop()+19,fill);
                ui.text(g,Integer.toString(i),leftCell,l.listTop()+5,rightCell-leftCell,color,1,false);
                if (i==id) g.fill(leftCell,l.listTop()+17,rightCell,l.listTop()+19,CYAN);
            }
        }
    }
}
