package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Cargo;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Phase;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorZenithNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;
import static java.lang.Math.max;
import static java.lang.Math.min;

/** A private ledger of receipts. Live motion belongs to the hub, never to the ledger. */
final class ClientLogisticsZenith {
    private static final int PAPER=0xffeff6ff,MUTED=0xffa0b6d2,CYAN=0xff56e5ff,GOLD=0xffffbf72,
            GREEN=0xff65ebbf,EDGE=0xff27415e,CARD=0xff101f36;
    private static final ZoneId MSK=ZoneId.of("Europe/Moscow");
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM  HH:mm").withZone(MSK);
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm").withZone(MSK);
    private static final String[] TABS={"Мои грузы","Сегодня","Серии"};
    private static int sequence;

    private record Row(Port port,Parcel parcel) {}
    private final UUID window;
    private final ArrayDeque<Long> pages=new ArrayDeque<>();
    private final List<Row> ports=new ArrayList<>();
    private int x,y,w,h,top,rowH,visible,offset,section,serial,ticks,freightOffset;
    private long cursor,requested,received,midnight;
    private boolean loading,failed;
    private Panel panel;
    private Cargo pinned;

    ClientLogisticsZenith(UUID window) { this.window=window; }

    void open() {
        close();
        layoutRows();
        fetch(0);
    }

    void close() {
        loading=failed=false;
        panel=null;
        pinned=null;
        cursor=requested=0;
        section=offset=freightOffset=0;
        ports.clear();
        pages.clear();
    }

    private void fetch(long before) {
        requested=before;
        serial=sequence=sequence==Integer.MAX_VALUE?1:sequence+1;
        ticks=0;
        loading=true;
        HubReactorZenithNetwork.request(window,serial,before);
    }

    void tick() {
        if (++ticks<100) return;
        if (loading) {
            // Retry a dropped or throttled request. A slow reply for this exact cursor is still valid.
            if (panel==null) failed=true;
            ticks=0;
            HubReactorZenithNetwork.request(window,serial,requested);
        } else fetch(cursor);
    }

    void receive(int id,Panel data) {
        if (!loading || id!=serial) return;
        loading=false;
        failed=data==null;
        if (failed) return;
        if (requested!=cursor) {
            boolean newer=!pages.isEmpty() && pages.peek()==requested;
            if (newer) pages.pop();
            else pages.push(cursor);
            cursor=requested;
            freightOffset=newer?max(0,data.mine().size()-freightVisible()):0;
            if (section==0) offset=freightOffset;
        } else if (section==0 && panel!=null && offset>0 && offset<panel.mine().size()) {
            long anchor=panel.mine().get(offset).id();
            for (int i=0;i<data.mine().size();i++) if (data.mine().get(i).id()==anchor) offset=i;
        }
        // A nonempty newer page can evict a pinned receipt; only an empty season invalidates it.
        if (cursor==0 && data.mine().isEmpty()) pinned=null;
        panel=data;
        received=Util.getMillis();
        midnight=Instant.ofEpochMilli(data.now()).atZone(MSK).toLocalDate().plusDays(1)
                .atStartOfDay(MSK).toInstant().toEpochMilli();
        ports.clear();
        for (var p:data.ports().devices()) {
            if (p.parcels().isEmpty()) ports.add(new Row(p,null));
            else for (var parcel:p.parcels()) ports.add(new Row(p,parcel));
        }
        if (panel.side()<0) section=0;
        layoutRows();
    }

    void layout(int left,int upper,int width,int height) {
        x=left; y=upper; w=width; h=height;
        layoutRows();
    }

    private boolean small() { return w<420; }
    private int tabW() { return small()?65:84; }
    private int mapH() { return min(144,max(84,(h-24)/2)); }
    private int mapW() { return w*(small()?54:58)/100; }
    private int pinW() { return min(84,mapW()/3); }
    private int pinX() { return x+(mapW()-pinW())/2; }
    private int pinY() { return y+24+mapH()*80/100-3; }
    private int freightVisible() { return max(1,(h-29-mapH())/21); }
    private int count() {
        return panel==null?0:section==0?panel.mine().size():section==1?panel.goals().size():ports.size();
    }
    private void layoutRows() {
        top=y+(section==0?29+mapH():section==1?56:44);
        visible=section==0?freightVisible():max(1,(y+h-top)/(section==1?42:46));
        rowH=(y+h-top)/visible;
        offset=max(0,min(offset,count()-visible));
    }

    private void switchTo(int index) {
        if (index==section) return;
        if (section==0) freightOffset=offset;
        section=index;
        offset=index==0?freightOffset:0;
        layoutRows();
    }

    boolean back() {
        if (section==0) return false;
        switchTo(0);
        return true;
    }

    private boolean prev() { return offset>0 || section==0 && !pages.isEmpty(); }
    private boolean next() { return offset+visible<count() || section==0 && count()>0 && panel.more(); }

    private void page(int direction) {
        if (panel==null || loading && requested!=cursor) return;
        if (section==0 && direction<0 && offset==0 && prev()) fetch(pages.peek());
        else if (section==0 && direction>0 && offset+visible>=count() && next())
            fetch(panel.mine().get(count()-1).id());
        else offset=max(0,min(offset+direction*visible,count()-visible));
    }

    private static boolean in(double mx,double my,int l,int t,int width,int height) {
        return mx>=l && mx<l+width && my>=t && my<t+height;
    }

    boolean click(double mx,double my) {
        if (panel==null) {
            if (failed && !loading && in(mx,my,x+w/2-50,y+h/2+6,100,20)) fetch(0);
            return true;
        }
        for (int i=0;i<(panel.side()<0?1:3);i++) if (in(mx,my,x+i*tabW(),y,tabW()-3,19)) {
            switchTo(i);
            return true;
        }
        if (in(mx,my,x+w-44,y,44,19)) {
            page(mx<x+w-22?-1:1);
            return true;
        }
        if (section==0 && in(mx,my,x,top,w,visible*rowH)) {
            int index=offset+(int)(my-top)/rowH;
            if (index<count()) {
                var c=panel.mine().get(index);
                pinned=pinned!=null && pinned.id()==c.id()?null:c;
            }
            return true;
        }
        if (section==0 && pinned!=null && in(mx,my,pinX(),pinY(),pinW(),15)) {
            pinned=null;
            return true;
        }
        return false;
    }

    boolean scroll(double mx,double my,double delta) {
        if (!in(mx,my,x,y,w,h) || panel==null) return false;
        offset=max(0,min(offset+(delta>0?-1:1),count()-visible));
        return true;
    }

    boolean key(int key) {
        if (key!=266 && key!=267) return false;
        page(key==266?-1:1);
        return true;
    }

    private static String origin(int side) { return side==0?"Normal":"Expert"; }
    private static int tint(int side) { return side==0?CYAN:GOLD; }
    private static String unit(String resource) { return HubReactorMaterial.liquid(resource)?" мБ":" шт."; }
    private static String num(int n) {
        return n<1000?Integer.toString(n):num(n/1000)+" "+Integer.toString(n%1000+1000).substring(1);
    }
    private static String two(long n) { return n<10?"0"+n:Long.toString(n); }
    private static void tooltip(GuiGraphics g,int mx,int my,String... lines) {
        var font=Minecraft.getInstance().font;
        var items=new ArrayList<Component>();
        for (var line:lines) if (!line.isBlank()) items.add(Component.literal(line));
        g.renderComponentTooltip(font,items,mx,my);
    }
    private void empty(ClientHubLogistics ui,GuiGraphics g,int first,String title,String hint) {
        int mid=(first+y+h)/2;
        box(g,x,first,w,y+h-first,CARD);
        ui.text(g,title,x+4,mid-11,w-8,PAPER,1,true);
        ui.text(g,hint,x+4,mid+4,w-8,MUTED,1,false);
    }

    void render(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now,HubReactorDispatch.Panel dispatch,long age,boolean live) {
        if (panel==null) {
            empty(ui,g,y,failed?"Личная сводка недоступна":"Загружаем сводку «Зенита»…","");
            if (failed) ui.button(g,x+w/2-50,y+h/2+6,100,20,loading?"Обновление…":"Повторить",CYAN,
                    !loading && in(mx,my,x+w/2-50,y+h/2+6,100,20));
            return;
        }
        boolean stale=failed || now-received>12_000;
        int n=panel.side()<0?1:3;
        for (int i=0;i<n;i++) {
            int left=x+i*tabW();
            ui.button(g,left,y,tabW()-3,19,TABS[i],i==section?CYAN:MUTED,
                    i==section || in(mx,my,left,y,tabW()-3,19));
        }
        int start=x+n*tabW(),space=x+w-48-start;
        String slice=count()==0?"":(offset+1)+"–"+min(offset+visible,count())+" / "+count();
        if (section==0 && !slice.isEmpty()) {
            if (panel.more()) slice+="+";
            if (space>=180) slice=(n==1?"Normal + Expert":"Сезон")+"  ·  "+slice;
        }
        String info=stale?(small()?"Сбой":"Нет обновлений"):loading && requested!=cursor?"…":slice;
        ui.text(g,info,start,y+5,space,stale?GOLD:MUTED,2,false);
        ui.button(g,x+w-44,y,21,19,"‹",prev()?PAPER:EDGE,prev() && in(mx,my,x+w-44,y,21,19));
        ui.button(g,x+w-21,y,21,19,"›",next()?PAPER:EDGE,next() && in(mx,my,x+w-21,y,21,19));
        if (section==0) freight(ui,g,mx,my,now,dispatch,age,live && !stale);
        else if (section==1) today(ui,g,mx,my,now,stale);
        else series(ui,g,mx,my);
        if (count()>visible) {
            int size=rowH*visible,bar=max(6,size*visible/count());
            int a=top+offset*(size-bar)/(count()-visible);
            g.fill(x+w-2,a,x+w,a+bar,0xff6497c6);
        }
        if (section==0 && in(mx,my,x,y,tabW()-3,19))
            tooltip(g,mx,my,"Мои поставки через «Зенит» за сезон","Normal и Expert с момента обновления","Нажмите на груз, чтобы следить за ним.");
    }

    private static String phaseText(Phase phase) {
        if (phase==null) return "Нет связи";
        return phase==Phase.FLIGHT?"Полёт":phase==Phase.TRANSFER?"Передача":phase.label;
    }

    static String dockStatus(HubReactorDispatch.Lane lane,long age) {
        if (!lane.dock()) return "Без площадки";
        if (lane.active() && lane.position(age)<HubReactorDispatch.END) {
            if (lane.preview()) return "Пробный рейс";
            return phaseText(lane.phase(lane.first(),age));
        }
        return lane.waiting()>0?"В очереди":"Свободен";
    }

    private static int phaseColor(Phase phase,int side) {
        if (phase==null) return GOLD;
        return switch (phase) {
            case DONE,CREDIT -> GREEN;
            case QUEUE -> MUTED;
            default -> tint(side);
        };
    }

    private void freight(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now,HubReactorDispatch.Panel dispatch,
                         long age,boolean live) {
        Cargo focus=pinned!=null?pinned:panel.mine().isEmpty()?null:panel.mine().get(0);
        int a=y+24,mw=mapW(),mh=mapH(),side=focus==null?-1:focus.side();
        var lane=live && focus!=null?dispatch.lane(side):HubReactorDispatch.IDLE;
        boolean mine=focus!=null && lane.contains(focus.id());
        float flight=mine?lane.travel(age):-1;
        box(g,x-1,a-1,mw+2,mh+2,EDGE);
        ClientLogisticsMap.track(g,x,a,mw,mh,live?now:0,side,flight);
        ui.text(g,"Хаб GTO",x+mw/3,a+mh*66/100,mw/3,PAPER,1,false);
        for (int i=0;i<2;i++) ui.text(g,origin(i),x+mw*(i==0?1:69)/100,a+mh*80/100,mw*30/100,tint(i),1,false);
        if (pinned!=null) ui.button(g,pinX(),pinY(),pinW(),15,pinW()<72?"Снять ×":"Открепить ×",CYAN,
                in(mx,my,pinX(),pinY(),pinW(),15));
        else if (focus!=null && pinW()>=80) ui.text(g,cursor==0?"Последний груз":"Архив",pinX(),pinY()+3,pinW(),MUTED,1,false);
        int card=x+mw+6,wide=w-mw-6;
        box(g,card,a,wide,mh,CARD);
        if (focus==null) {
            ui.text(g,"Доки хаба",card+5,a+mh/2-12,wide-10,PAPER,1,true);
            ui.text(g,"Normal  +  Expert",card+5,a+mh/2+3,wide-10,CYAN,1,false);
        } else {
            var phase=live?lane.phase(focus.id(),age):null;
            int color=phaseColor(phase,side);
            boolean large=mh>=119 && wide>=166;
            int margin=large?10:5,left=card+margin,space=wide-2*margin,b=a+margin;
            int source=wide>=150?51:41;
            ui.text(g,"№"+focus.id(),left,b,space-source,PAPER,0,true);
            ui.text(g,origin(side),left+space-source,b,source,tint(side),2,false);
            int iconY=b+(large?20:13);
            ClientHubReactorCatalog.draw(g,focus.resource(),ui.icon(focus.resource()),left,iconY+1);
            ui.text(g,ui.material(focus.resource()),left+20,iconY,space-20,PAPER,0,true);
            ui.text(g,num(focus.amount())+unit(focus.resource()),left+20,iconY+10,space-20,tint(side),0,false);
            String flightId=mine?"Капсула №"+lane.first():focus.project().title;
            ui.text(g,flightId,left,iconY+(large?25:22),space,mine?PAPER:MUTED,0,false);
            if (large && mine && mh>=138) ui.text(g,focus.project().title,left,iconY+40,space,MUTED,0,false);
            int bar=a+mh-(large?25:10);
            int progress=mine?lane.position(age):0;
            int seconds=(HubReactorDispatch.DROP-progress+999)/1000;
            boolean countdown=mine && seconds>0;
            ui.text(g,phaseText(phase),left,bar-13,countdown?space-32:space,color,0,true);
            if (countdown) ui.text(g,seconds+" с",left+space-30,bar-13,30,PAPER,2,false);
            int done=mine?min(space,progress*space/HubReactorDispatch.DROP):phase==Phase.CREDIT?space:0;
            g.fill(left,bar,left+space,bar+3,EDGE);
            if (done>0) g.fill(left,bar,left+done,bar+3,color);
            if (mine) {
                int land=left+space*HubReactorDispatch.LAND/HubReactorDispatch.DROP;
                int grip=left+space*HubReactorDispatch.GRIP/HubReactorDispatch.DROP;
                g.fill(land,bar,land+2,bar+3,CARD);
                g.fill(grip,bar,grip+2,bar+3,CARD);
            }
            if (large) ui.text(g,!live?"Положение неизвестно":phase==Phase.QUEUE?"Ожидает свободный док":
                    !lane.dock()?"Вклад принят без дока":"Вклад засчитан",left,bar+9,space,MUTED,0,false);
        }
        if (panel.mine().isEmpty()) empty(ui,g,top,cursor==0?"Поставок через «Зенит» пока нет":"Нет более ранних поставок",
                cursor==0?"Здесь появятся грузы с Normal и Expert.":"Вернитесь к предыдущей странице.");
        Cargo hover=in(mx,my,card,a,wide,mh)?focus:null;
        for (int i=0;i<visible && offset+i<count();i++) {
            var c=panel.mine().get(offset+i);
            int base=top+i*rowH,ty=base+(rowH-9)/2;
            boolean hot=in(mx,my,x,base,w,rowH-1),chosen=c.id()==focus.id();
            if (hot) hover=c;
            box(g,x,base,w,rowH-2,chosen?0xff1a3454:hot?0xff192e4a:CARD);
            if (chosen) g.fill(x,base+2,x+2,base+rowH-4,tint(c.side()));
            int left=x+6;
            if (w>=485) {
                ui.text(g,DATE.format(Instant.ofEpochMilli(c.time())),left,ty,77,MUTED,0,false);
                left+=82;
            }
            ui.text(g,origin(c.side()),left,ty,42,tint(c.side()),0,false);
            left+=small()?43:50;
            if (!small()) {
                ui.text(g,"№"+c.id(),left,ty,60,MUTED,0,false);
                left+=64;
            }
            ClientHubReactorCatalog.draw(g,c.resource(),ui.icon(c.resource()),left,ty-4);
            int status=small()?66:85,amount=small()?73:85,end=x+w-6-status-amount;
            ui.text(g,ui.material(c.resource()),left+20,ty,end-left-23,PAPER,0,false);
            ui.text(g,num(c.amount())+unit(c.resource()),end,ty,amount,MUTED,2,false);
            Phase rowPhase=live?dispatch.lane(c.side()).phase(c.id(),age):null;
            ui.text(g,phaseText(rowPhase),end+amount,ty,status,phaseColor(rowPhase,c.side()),2,false);
        }
        if (hover!=null) {
            var route=live?dispatch.lane(hover.side()):HubReactorDispatch.IDLE;
            tooltip(g,mx,my,"Груз №"+hover.id()+"  ·  "+DATE.format(Instant.ofEpochMilli(hover.time()))+" МСК",
                    origin(hover.side())+"  ·  "+hover.project().title,
                    ui.material(hover.resource())+"  ×  "+num(hover.amount())+unit(hover.resource()),
                    (route.contains(hover.id())?"Капсула №"+route.first()+"  ·  ":"")+phaseText(live?route.phase(hover.id(),age):null),
                    my<top?"":pinned!=null && pinned.id()==hover.id()?"Нажмите, чтобы открепить":"Нажмите, чтобы закрепить");
        }
    }

    private String forecast(Goal goal,long clock) {
        var quota=goal.quota();
        if (quota!=null && quota.changed()) return "Смена команды";
        if (goal.remaining()==0) return "Цель достигнута";
        if (quota==null) return "Без лимита";
        if (quota.left()==0) return "Квота закрыта";
        if (goal.eta()>=midnight) return "Не успеем до сброса";
        if (goal.eta()<=clock) return "Нет прогноза";
        return "Прогноз  "+CLOCK.format(Instant.ofEpochMilli(goal.eta()))+" МСК";
    }

    private void today(ClientHubLogistics ui,GuiGraphics g,int mx,int my,long now,boolean stale) {
        long clock=panel.now()+max(0,now-received);
        long seconds=max(0,(midnight-clock+999)/1000);
        String timer=two(seconds/3600)+":"+two(seconds/60%60)+":"+two(seconds%60);
        boolean team=!panel.team().isBlank();
        ui.text(g,origin(panel.side())+"  ·  "+(team?panel.team():"Лично"),x+4,y+26,w-142,tint(panel.side()),0,true);
        ui.text(g,"Сброс в 00:00 МСК",x+w-134,y+26,130,PAPER,2,false);
        ui.text(g,"Текущий проект"+(panel.demo()?"  ·  Демо":""),x+4,y+40,w-136,MUTED,0,false);
        ui.text(g,stale?"Нет обновлений":seconds==0?"Обновление…":"Через "+timer,x+w-130,y+40,126,
                stale?GOLD:MUTED,2,false);
        if (!panel.teamsReady()) {
            empty(ui,g,top,"Нет данных о команде","Дождитесь подключения FTB Teams.");
            return;
        }
        if (count()==0) {
            empty(ui,g,top,"Нет активных целей","Здесь появятся ресурсы текущего проекта.");
            return;
        }
        Goal hover=null;
        for (int i=0;i<visible && offset+i<count();i++) {
            var goal=panel.goals().get(offset+i);
            int base=top+i*rowH;
            boolean hot=in(mx,my,x,base,w,rowH-1);
            if (hot) hover=goal;
            box(g,x,base,w,rowH-2,hot?0xff192e4a:CARD);
            int left=x+7,right=x+w-8,b=base+(rowH-40)/2+4;
            int split=right-(small()?105:174);
            var quota=goal.quota();
            String id=goal.resource(),units=unit(id);
            ClientHubReactorCatalog.draw(g,id,ui.icon(id),left,b-2);
            ui.text(g,ui.material(id),left+20,b,split-left-23,PAPER,0,true);
            String paid=quota==null?num(goal.paid())+units:num(quota.used())+" / "+num(quota.limit())+units;
            ui.text(g,paid,split,b,right-split,CYAN,2,false);
            String stats=small()?"Вы "+goal.personal()+(team?" · Команда "+goal.paid():"")+" · МЭ "+goal.network()
                    :"Вы "+num(goal.personal())+(team?"  ·  Команда "+num(goal.paid()):"")+"  ·  МЭ "+num(goal.network());
            ui.text(g,stats,left,b+14,split-left-3,MUTED,0,false);
            String eta=stale || seconds==0?"—":forecast(goal,clock);
            boolean blocked=quota!=null && (quota.changed() || goal.eta()>=midnight);
            ui.text(g,eta,split,b+14,right-split,blocked?GOLD:eta.equals("Нет прогноза")?MUTED:GREEN,2,false);
            if (quota!=null) {
                int bar=base+rowH-8;
                g.fill(left,bar,right,bar+2,EDGE);
                int filled=(int)((right-left)*(long)min(quota.used(),quota.limit())/quota.limit());
                if (filled>0) g.fill(left,bar,left+filled,bar+2,quota.left()==0 && !quota.changed()?GREEN:CYAN);
            }
        }
        if (hover!=null) {
            String units=unit(hover.resource());
            var q=hover.quota();
            tooltip(g,mx,my,ui.material(hover.resource()),"Вы  "+num(hover.personal())+units,
                    team?"Команда  "+num(hover.paid())+units:"",
                    "Через МЭ с обновления  "+num(hover.network())+units,
                    q==null?"Демо без дневного лимита":"Квота "+q.percent()+"%  ·  "+num(q.used())+" / "+num(q.limit())+units,
                    q==null?"":q.changed()?"После смены команды сдача с 00:00 МСК":"Доступно  "+num(min(q.left(),hover.remaining()))+units,
                    "Нужно проекту  "+num(hover.remaining())+units,
                    hover.eta()>0 && !stale && seconds>0?"Прогноз по темпу за последние 30 минут":"");
        }
    }

    private void series(ClientHubLogistics ui,GuiGraphics g,int mx,int my) {
        var devices=panel.ports();
        ui.text(g,origin(panel.side())+"  ·  Мои МЭ-приёмники",x+4,y+27,w-103,tint(panel.side()),0,true);
        ui.text(g,(small()?"":"Загружено  ")+devices.devices().size()+" / "+devices.total(),x+w-95,y+27,91,MUTED,2,false);
        if (count()==0) {
            empty(ui,g,top,"Нет загруженных приёмников","Здесь видны ваши приёмники в загруженных чанках.");
            return;
        }
        Row hover=null;
        for (int i=0;i<visible && offset+i<count();i++) {
            Row entry=ports.get(offset+i);
            var p=entry.port();
            int base=top+i*rowH,b=base+(rowH-40)/2+2;
            boolean hot=in(mx,my,x,base,w,rowH-1);
            if (hot) hover=entry;
            int color=switch (p.status()) {
                case FLIGHT,RUNNING -> GREEN;
                case WAITING -> CYAN;
                case PAUSED,BLOCKED -> GOLD;
                case IDLE -> MUTED;
            };
            box(g,x,base,w,rowH-2,hot?0xff192e4a:CARD);
            g.fill(x,base+2,x+2,base+rowH-4,color);
            int left=x+8,right=x+w-8;
            var parcel=entry.parcel();
            String item=p.parcels().size()>1?"  ·  "+(p.parcels().indexOf(parcel)+1)+"/"+p.parcels().size():"";
            String address=p.tier()+"  ·  "+p.x()+"  "+p.y()+"  "+p.z()+item;
            ui.text(g,address+(small()?"":"  ·  "+p.dimension()),left,b,w-144,PAPER,0,true);
            ui.text(g,p.status().title+(p.ticks()==0?"":"  "+((p.ticks()+19)/20)+" с"),right-126,b,126,color,2,false);
            if (parcel!=null) {
                String id=parcel.resource(),units=unit(id);
                ClientHubReactorCatalog.draw(g,id,ui.icon(id),left,b+9);
                int quantity=small()?110:204;
                ui.text(g,ui.material(id),left+20,b+13,right-left-quantity-22,CYAN,0,false);
                String rest="Осталось "+num(parcel.left())+units;
                ui.text(g,rest+(small()?"":"  ·  Рейс "+num(parcel.rate())+units),right-quantity,b+13,quantity,PAPER,2,false);
            } else ui.text(g,"Нет запланированных грузов",left,b+13,right-left,MUTED,0,false);
            ui.text(g,p.reason(),left,b+27,right-left,MUTED,0,false);
        }
        if (hover!=null) {
            var p=hover.port();
            var parcel=hover.parcel();
            tooltip(g,mx,my,p.tier()+"  ·  "+p.status().title,p.dimension()+"  ·  "+p.x()+"  "+p.y()+"  "+p.z(),
                    parcel==null?"":ui.material(parcel.resource()),
                    parcel==null?"":"Осталось  "+num(parcel.left())+unit(parcel.resource()),
                    parcel==null?"":"За рейс  "+num(parcel.rate())+unit(parcel.resource()),p.reason());
        }
    }
}
