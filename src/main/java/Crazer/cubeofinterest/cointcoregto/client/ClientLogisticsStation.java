package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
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

    void layout(int x,int y,int w,int h) { layout=new ClientLogisticsStationLayout(x,y,w,h); }
    void clear() { pinned=0; data=null; }
    private int selected() { return pinned>0?pinned:data.focus(); }

    boolean click(double mx,double my) {
        if (data==null) return false;
        int target=layout.hit(mx,my,px,py);
        pinned=target==pinned?0:target;
        return true;
    }

    boolean scroll(double mx,double my,double delta) {
        if (data==null || mx<layout.x() || my<layout.y() || mx>=layout.x()+layout.width()
                || my>=layout.y()+layout.height() || delta==0) return false;
        pinned=max(1,min(9,selected()+(delta>0?-1:1)));
        return true;
    }

    boolean key(int key) {
        if (data==null) return false;
        if (key>=49 && key<=57) pinned=key-48;
        else if (key==265 || key==263) pinned=max(1,selected()-1);
        else if (key==264 || key==262) pinned=min(9,selected()+1);
        else if (key==268 || key==48) pinned=0;
        else return false;
        return true;
    }

    void render(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now,HubReactorBuildView view,
                boolean live,boolean connecting,long age) {
        if (view==null) clear();
        else if (data==null || data.view()!=view) data=ClientLogisticsStationData.read(view);
        var l=layout;
        int x=l.x(),y=l.y(),h=l.height(),width=l.mapWidth();
        if (data==null) {
            box(g,x,y,l.width(),h,CARD);
            String reason=connecting?"Получаем схему станции":!live?"Нет данных от хаба":
                    view.parts().isEmpty()?view.phase().title:"Для этой конструкции нет схемы питания";
            ui.text(g,reason,x+5,y+h/2-14,l.width()-10,PAPER,1,true);
            ui.text(g,live?"Нужна площадка реактора «Аврора»":"Данные обновятся автоматически",
                    x+5,y+h/2+5,l.width()-10,MUTED,1,false);
            return;
        }
        var state=data.lighting(ClientHubPower.liveFrame(now),live);
        var mc=Minecraft.getInstance();
        var player=mc.player;
        boolean here=player!=null && HubOrbitLift.station(mc.level)
                && hypot(player.getX()-.5,player.getZ()-.5)<=253;
        px=here?l.u(player.getX()-.5):-1;
        py=here?l.v(player.getZ()-.5):-1;
        int hover=l.hit(mx,my,px,py);
        int focus=hover!=0?hover:selected();
        g.flush();
        ClientLogisticsAtlas.sky(g,x,y,width,h);
        g.fill(x,y,x+width,y+h,0x6506132c);
        g.flush();
        var map=new ClientLogisticsStationMap(g,l,state,focus,live,now);
        map.draw();
        g.flush();
        for (int id=1;id<=9;id++) {
            int a=l.markerX(id,px,py),b=l.markerY(id,px,py);
            int color=id==focus?CYAN:id<=data.powered()?GREEN:id==data.focus()?GOLD:MUTED;
            box(g,a-7,b-7,14,14,color);
            if (id!=focus) box(g,a-6,b-6,12,12,DARK);
            ui.text(g,Integer.toString(id),a-6,b-4,12,id==focus?DARK:color,1,true);
        }
        if (here) {
            g.flush();
            new ClientLogisticsStationMap(g,l,state,focus,live,now).player(px,py,player.getYRot());
            g.flush();
        }
        ui.text(g,"Горизонт",x+7,y+7,width-65,PAPER,0,true);
        ui.text(g,data.powered()+" / 9"+(live && width>=194?" в сети":""),x+width-79,y+7,72,live?GREEN:GOLD,2,true);
        String subtitle=here?"Вы · "+NAMES[ClientHubCircuits.sector(player.getBlockX(),player.getBlockZ())]:
                pinned==0?"Текущий этап":"Автовыбор · 0";
        if (here && pinned!=0 && width>=250) subtitle+="   ·   Автовыбор  0";
        ui.text(g,subtitle,x+6,y+h-15,width-12,live?MUTED:GOLD,1,false);
        details(ui,g,focus,live,age);
        if (hover!=0 && (l.side()<200 || my>=l.listTop() && mx>=l.right())) {
            var c=data.course(hover);
            g.renderComponentTooltip(mc.font,List.of(Component.literal(NAMES[hover]),
                    Component.literal(c.phase().label()), Component.literal(data.status(hover,live,age)),
                    Component.literal("Щелчок · закрепить   0 · текущий этап")),mx,my);
        }
    }

    private void details(ClientHubLogistics ui,GuiGraphics g,int id,boolean live,long age) {
        var l=layout;
        var c=data.course(id);
        int a=l.right(),y=l.y(),w=l.side(),height=l.listTop()-y-5;
        int pad=w<165?6:9,left=a+pad,span=w-2*pad;
        int tint=live && id<=data.powered()?GREEN:live && id==data.focus()?CYAN:GOLD;
        box(g,a,y,w,height,CARD);
        ui.text(g,NAMES[id],left,y+8,span,PAPER,0,true);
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
        for (int i=1;i<=9;i++) {
            int color=i<=data.powered()?GREEN:i==data.focus()?GOLD:MUTED;
            int fill=i==id?0xff1a4165:i%2==0?0xff101f36:0xff0d1a2e;
            if (l.list()) {
                int top=l.listTop()+(i-1)*l.row(),ty=top+(l.row()-8)/2;
                g.fill(a,top,a+w,top+l.row(),fill);
                if (i==id) g.fill(a,top,a+2,top+l.row(),CYAN);
                ui.text(g,"0"+i,a+7,ty,17,color,0,false);
                ui.text(g,NAMES[i],a+27,ty,w-66,i==id?PAPER:MUTED,0,false);
                ui.text(g,data.course(i).phase().tier,a+w-38,ty,30,color,2,false);
            } else {
                int leftCell=l.cell(i-1),rightCell=l.cell(i)-1;
                g.fill(leftCell,l.listTop(),rightCell,l.listTop()+19,fill);
                ui.text(g,Integer.toString(i),leftCell,l.listTop()+5,rightCell-leftCell,color,1,false);
                if (i==id) g.fill(leftCell,l.listTop()+17,rightCell,l.listTop()+19,CYAN);
            }
        }
    }
}
