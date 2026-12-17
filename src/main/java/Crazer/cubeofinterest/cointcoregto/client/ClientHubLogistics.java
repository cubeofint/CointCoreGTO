package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatchNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Cargo;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Panel;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.Phase;
import Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsTabs.Page;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplay;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplayNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorZenith;
import Crazer.cubeofinterest.cointcoregto.HubReactorZenithNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.DROP;
import static Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsTabs.Page.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Read-only child of the current project window. The lobby is the sole source of motion. */
public final class ClientHubLogistics extends Screen {
    private static final int PAPER=0xffeff6ff, MUTED=0xffa0b6d2, CYAN=0xff56e5ff, GOLD=0xffffbf72,
            GREEN=0xff65ebbf, EDGE=0xff27415e, CARD=0xff101f36, DARK=0xff091326;
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Europe/Moscow"));
    private final Screen parent;
    private final Connection connection;
    private final UUID window;
    private final Map<String,ItemStack> icons=new HashMap<>();
    private final Map<String,String> names=new HashMap<>();
    private final long opened=Util.getMillis();
    private Panel panel;
    private List<Cargo> rows=List.of();
    private int ticks,filter=-1,offset;
    private int x,y,w,h,mapW,mapH,table,stride,visible;
    private long selected,received;
    private boolean buildSupported,historySupported,zenithSupported;
    private boolean localChart;
    private Page page=FREIGHT;
    private List<ClientLogisticsTabs.Slot> tabs=List.of();
    private final ClientLogisticsBuild construction=new ClientLogisticsBuild();
    private final ClientLogisticsReplay replay;
    private final ClientLogisticsZenith zenithView;

    ClientHubLogistics(Screen parent,Connection connection,UUID window) {
        super(Component.literal("Орбитальная логистика"));
        this.parent=parent;
        this.connection=connection;
        this.window=window;
        replay=new ClientLogisticsReplay(window);
        zenithView=new ClientLogisticsZenith(window);
    }

    public static void receive(Connection from,UUID token,Panel data) {
        var mc=Minecraft.getInstance();
        if (mc.screen instanceof ClientHubLogistics s && s.page.dispatch() && from==s.connection && from==ClientHub.connection()
                && from.isConnected() && s.window.equals(token)) {
            if (data==null) s.onClose();
            else s.update(data);
        }
    }

    void update(Panel data) {
        panel=data;
        received=Util.getMillis();
        filterRows();
    }

    public static void receiveBuild(Connection from,UUID token,HubReactorBuildView view,boolean onHub,long ageMs) {
        if (Minecraft.getInstance().screen instanceof ClientHubLogistics s && s.page.construction()
                && from==s.connection && from==ClientHub.connection() && from.isConnected() && s.window.equals(token))
            s.updateBuild(view,onHub,ageMs);
    }

    void updateBuild(HubReactorBuildView view,boolean onHub,long ageMs) {
        construction.update(view,onHub,ageMs,Util.getMillis());
    }

    public static void openReplay(Connection from,UUID window,long start) {
        var mc=Minecraft.getInstance();
        if (from==ClientHub.connection() && from.isConnected() && HubReactorReplayNetwork.supported(from)
                && mc.screen instanceof ClientHubReactor parent && parent.acceptsReplay(from,window)) {
            var screen=new ClientHubLogistics(parent,from,window);
            screen.page=HISTORY;
            mc.setScreen(screen);
            if (mc.screen==screen && screen.page==HISTORY) screen.replay.open(start);
        }
    }

    public static void receiveReplay(Connection from,UUID window,int serial,List<HubReactorReplay.Summary> shifts,
                                     HubReactorReplay clip,boolean failed) {
        if (Minecraft.getInstance().screen instanceof ClientHubLogistics s && s.page==HISTORY && from==s.connection
                && from==ClientHub.connection() && from.isConnected() && s.window.equals(window))
            s.replay.receive(serial,shifts,clip,failed);
    }

    public static void receiveZenith(Connection from,UUID window,int serial,HubReactorZenith.Panel panel) {
        if (Minecraft.getInstance().screen instanceof ClientHubLogistics s && s.page==ZENITH && s.zenithSupported
                && from==s.connection && from==ClientHub.connection() && from.isConnected() && s.window.equals(window))
            s.zenithView.receive(serial,panel);
    }

    void showZenith() { select(ZENITH); }
    static void openNavigation() {
        var chart=new ClientHubLogistics(null,ClientHub.connection(),UUID.randomUUID());
        chart.localChart=true;
        chart.page=STATION;
        Minecraft.getInstance().setScreen(chart);
    }
    void showBuild(boolean enabled) { select(enabled ? BUILD : FREIGHT); }

    private void select(Page next) {
        if (next==page) {
            if (page==HISTORY) replay.back();
            return;
        }
        if (next.construction() && !buildSupported || next==ZENITH && !zenithSupported ||
                next==HISTORY && !historySupported) return;
        if (page==HISTORY) replay.close();
        if (page==ZENITH) zenithView.close();
        // Both views use the same subscription and keep the player's 3D camera between switches.
        boolean shared=page.construction() && next.construction();
        if (page.construction() && !shared) construction.close();
        page=next;
        if (shared) return;
        if (page.construction()) construction.open(Util.getMillis());
        request();
        if (page==HISTORY) replay.open(0);
        if (page==ZENITH) zenithView.open();
    }

    private void request() {
        if (page==HISTORY) HubReactorReplayNetwork.keep(window);
        else if (page.construction()) HubReactorBuildNetwork.request(window);
        else HubReactorDispatchNetwork.request(window);
    }

    private void filterRows() {
        long top=offset>0 && offset<rows.size()?rows.get(offset).id():0;
        rows=panel==null?List.of():panel.cargo().stream().filter(c->filter<0 || c.side()==filter).toList();
        if (top!=0) for(int i=0;i<rows.size();i++) if (rows.get(i).id()==top) offset=i;
        scroll(0);
        if (selected!=0 && rows.stream().noneMatch(r->r.id()==selected)) selected=0;
    }

    @Override protected void init() {
        w=Math.min(604,width-12);
        h=Math.min(350,height-10);
        x=(width-w)/2;
        y=(height-h)/2;
        mapW=(w-26)*63/100;
        mapH=Math.min(164,Math.max(90,Math.min((h-62)*56/100,mapW*56/100)));
        table=y+mapH+63;
        int available=y+h-table-8;
        visible=Math.max(1,available/21);
        stride=available/visible;
        scroll(0);
        if (localChart) {
            construction.layout(x,y,w,h);
            return;
        }
        buildSupported=HubReactorBuildNetwork.supported(connection);
        historySupported=buildSupported && HubReactorReplayNetwork.supported(connection);
        zenithSupported=buildSupported && HubReactorZenithNetwork.supported(connection);
        if (page==ZENITH && !zenithSupported) { zenithView.close(); page=FREIGHT; }
        if (page==HISTORY && !historySupported) { replay.close(); page=FREIGHT; }
        if (page.construction() && !buildSupported) { construction.close(); page=FREIGHT; }
        tabs=buildSupported?ClientLogisticsTabs.layout(w,historySupported,zenithSupported):List.of();
        construction.layout(x,y,w,h);
        replay.layout(x+10,y+34,w-20,h-44);
        zenithView.layout(x+10,y+34,w-20,h-44);
        request();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { construction.close(); replay.close(); zenithView.close(); super.removed(); }
    @Override public void onClose() {
        if (page==HISTORY) {
            if (!replay.back()) showBuild(true);
        } else if (page==ZENITH) {
            if (!zenithView.back()) showBuild(false);
        } else Minecraft.getInstance().setScreen(parent);
    }
    @Override public void tick() {
        if (localChart) {
            if (!HubOrbitLift.station(Minecraft.getInstance().level)) onClose();
            return;
        }
        if (ClientHub.connection()!=connection || !connection.isConnected()) {
            Minecraft.getInstance().setScreen(null);
            return;
        }
        if (++ticks%(page==HISTORY?100:10)==0) request();
        if (page==ZENITH) zenithView.tick();
    }

    private void scroll(int by) { offset=Math.max(0,Math.min(offset+by,rows.size()-visible)); }
    private void selectFilter(int side) {
        filter=side;
        offset=0;
        selected=0;
        filterRows();
    }
    private boolean compact() { return w<450; }
    private int cell() { return compact()?41:53; }
    private int chips() { return x+w-9-3*cell(); }
    private int up() { return chips()-(compact()?38:49); }
    private static boolean inside(double a,double b,int x,int y,int w,int h) {
        return a>=x && a<x+w && b>=y && b<y+h;
    }
    private int region(double mx,double my) {
        if (inside(mx,my,x+10,y+34,mapW,mapH)) {
            double u=(mx-x-10)/mapW;
            if (u<.32) return 0;
            if (u>.68) return 1;
            return -1;
        }
        return -2;
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (button!=0) return false;
        if (inside(mx,my,x+8,y+6,21,21)) { onClose(); return true; }
        if (inside(mx,my,x+w-29,y+6,21,21)) { Minecraft.getInstance().setScreen(null); return true; }
        if (my>=y+6 && my<y+27) for (var tab:tabs) {
            if (tab.contains(mx-x)) { select(tab.page()); return true; }
        }
        if (page==ZENITH) return zenithView.click(mx,my);
        if (page==HISTORY) return replay.click(mx,my);
        if (page==STATION) return construction.station.click(mx,my);
        if (page==BUILD) return construction.click(mx,my,connection);
        if (inside(mx,my,chips(),table-23,cell()*3,18)) {
            selectFilter((int)(mx-chips())/cell()-1);
            return true;
        }
        if (inside(mx,my,up(),table-23,chips()-up(),18)) {
            scroll(mx<(up()+chips())/2 ? -visible : visible);
            return true;
        }
        int side=region(mx,my);
        if (side!=-2) { selectFilter(side==filter?-1:side); return true; }
        if (inside(mx,my,x+9,table,w-18,visible*stride)) {
            int i=offset+(int)(my-table)/stride;
            if (i<rows.size()) selected=rows.get(i).id()==selected?0:rows.get(i).id();
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (delta==0) return false;
        if (page==ZENITH) return zenithView.scroll(mx,my,delta);
        if (page==HISTORY) return replay.scroll(mx,my,delta);
        if (page==STATION) return construction.station.scroll(mx,my,delta);
        if (page==BUILD) return construction.scroll(mx,my,delta);
        scroll(delta>0?-1:1);
        return true;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (page==HISTORY && button==0) return replay.drag(mx,my,dx,dy);
        if (page==BUILD && button==0) return construction.drag(mx,my,dx,dy);
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int button) {
        if (page==HISTORY && button==0 && replay.release()) return true;
        return super.mouseReleased(mx,my,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (page==ZENITH) return zenithView.key(key) || super.keyPressed(key,scan,mods);
        if (page==HISTORY && replay.key(key)) return true;
        if (page==STATION && construction.station.key(key)) return true;
        if (page!=FREIGHT) return super.keyPressed(key,scan,mods);
        if (key==265 || key==264) {
            int pos=offset;
            for (int i=0;i<rows.size();i++) if (rows.get(i).id()==selected) pos=i+(key==265?-1:1);
            if (!rows.isEmpty()) {
                pos=Math.max(0,Math.min(rows.size()-1,pos));
                selected=rows.get(pos).id();
                offset=Math.min(pos,Math.max(offset,pos-visible+1));
            }
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }

    void text(GuiGraphics g,String value,int left,int top,int width,int color,int align,boolean bold) {
        if (width<3 || value.isEmpty()) return;
        var style=bold?ClientHubTabFonts.heading():ClientHubTabFonts.body();
        var c=Component.literal(value).withStyle(style);
        if (font.width(c)>width) {
            var head=font.substrByWidth(c,Math.max(0,width-font.width(Component.literal("…").withStyle(style))));
            c=Component.literal(head.getString()+"…").withStyle(style);
        }
        g.drawString(font,c,left+(width-font.width(c))*align/2,top,color,false);
    }
    private void label(GuiGraphics g,String value,int l,int t,int width,int color) { text(g,value,l,t,width,color,0,false); }
    private void center(GuiGraphics g,String value,int mid,int t,int width,int color) { text(g,value,mid-width/2,t,width,color,1,false); }
    void button(GuiGraphics g,int left,int top,int width,int height,String name,int color,boolean hot) {
        box(g,left,top,width,height,hot?0xff234575:0xff142943);
        center(g,name,left+width/2,top+(height-8)/2,width-2,color);
    }

    private static String origin(int side) { return side==0?"Normal":"Expert"; }
    private static int tint(int side) { return side==0?CYAN:GOLD; }
    private static String amount(Cargo c) {
        return Integer.toString(c.amount()).replaceAll("(?<=\\d)(?=(\\d{3})+$)"," ")
                +(HubReactorMaterial.liquid(c.resource())?" мБ":" шт.");
    }
    private ItemStack icon(Cargo c) { return icon(c.resource()); }
    ItemStack icon(String resource) { return icons.computeIfAbsent(resource,ClientHubReactorCatalog::icon); }
    private String material(Cargo c) { return material(c.resource()); }
    String material(String resource) {
        return names.computeIfAbsent(resource,id->{
            String name=ClientHubReactorCatalog.name(new HubReactorMaterial(id,"",1,1),icon(id));
            return name.endsWith(" · мБ")?name.substring(0,name.length()-5):name;
        });
    }
    private Cargo focus(boolean live) {
        if (selected!=0) for (var c:rows) if(c.id()==selected) return c;
        if (live) for (var c:rows) if (panel.lane(c.side()).contains(c.id())) return c;
        return rows.isEmpty()?null:rows.get(0);
    }
    private Phase phase(Cargo c,long age,boolean live) {
        return live?panel.lane(c.side()).phase(c.id(),age):Phase.CREDIT;
    }
    private static int ink(Phase phase,int side) {
        return switch(phase) {
            case CREDIT,DONE -> GREEN;
            case QUEUE -> MUTED;
            default -> tint(side);
        };
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        renderBackground(g);
        long now=Util.getMillis(), age=now-received;
        boolean stale=panel==null?now-opened>6000:age>6000;
        boolean live=panel!=null && panel.online() && !stale;
        Cargo c=focus(live);
        box(g,x,y,w,h,EDGE);
        box(g,x+1,y+1,w-2,h-2,DARK);
        button(g,x+8,y+6,21,21,"‹",PAPER,inside(mx,my,x+8,y+6,21,21));
        button(g,x+w-29,y+6,21,21,"×",PAPER,inside(mx,my,x+w-29,y+6,21,21));
        if (localChart) {
            text(g,"Навигация по станции",x+37,y+12,w-74,PAPER,0,true);
            construction.renderStation(this,g,mx,my,now);
            return;
        }
        String status=stale?"Нет обновлений":panel==null?"Соединение":live?"Хаб на связи":"Нет связи с хабом";
        int tabEnd=x;
        if (buildSupported) {
            if (ClientLogisticsTabs.title(w)) text(g,"Диспетчерская",x+37,y+12,104,PAPER,0,true);
            for (var tab:tabs) {
                int left=x+tab.x();
                tabEnd=left+tab.width();
                button(g,left,y+6,tab.width(),21,tab.title(),tab.page()==page?CYAN:MUTED,
                        inside(mx,my,left,y+6,tab.width(),21));
                if (tab.page()==page) g.fill(left+2,y+26,tabEnd-2,y+27,CYAN);
            }
            if (page==HISTORY) {
                replay.render(this,g,mx,my,now);
                return;
            } else if (page.construction()) {
                live=construction.live(now);
                status=live?"Хаб на связи":construction.connecting(now)?"Соединение":"Нет связи с хабом";
            }
            if (x+w-55-tabEnd<94) status=live?"В сети":status.equals("Соединение")?"Поиск":"Нет связи";
        }
        int number=font.width(Component.literal(status).withStyle(ClientHubTabFonts.body()));
        if (x+w-55-number<tabEnd) {
            status="";
            number=0;
        }
        int lx=x+w-39-number;
        int dot=live?GREEN:GOLD;
        if (!buildSupported) text(g,title.getString(),x+37,y+12,lx-x-56,PAPER,0,true);
        if (lx-14>=tabEnd) {
            box(g,lx-12,y+13,7,7,(live?0x405cfbc2:0x45ffbc66));
            g.fill(lx-10,y+15,lx-7,y+18,dot);
            label(g,status,lx,y+12,number+1,dot);
        }
        if (page==ZENITH) {
            zenithView.render(this,g,mx,my,now,panel,age,live);
            return;
        }
        if (page==STATION) {
            construction.renderStation(this,g,mx,my,now);
            return;
        }
        if (page==BUILD) {
            construction.render(this,g,mx,my,now);
            return;
        }
        int a=x+10,b=y+34;
        box(g,a-1,b-1,mapW+2,mapH+2,EDGE);
        int hovered=region(mx,my);
        ClientLogisticsMap.draw(g,a,b,mapW,mapH,now-opened,live?panel.normal().travel(age):-1,
                live?panel.expert().travel(age):-1,hovered!=-2?hovered:c==null?filter:c.side());
        boolean preview=live && (panel.normal().preview() || panel.expert().preview());
        center(g,preview?"Пробный рейс":"Хаб GTO",a+mapW/2,b+mapH*66/100,mapW/3,preview?GOLD:PAPER);
        for (int side=0;side<2;side++) {
            int mid=a+mapW*(side==0?16:84)/100;
            center(g,origin(side),mid,b+mapH*80/100,mapW*30/100,tint(side));
            if (mapH>=121 && panel!=null) {
                int count=0;
                for (var entry:panel.cargo()) if (entry.side()==side) count++;
                center(g,"Грузов "+count,mid,b+mapH*80/100+12,mapW*30/100,MUTED);
            }
        }
        details(g,a+mapW+7,b,w-mapW-27,c,age,live);
        journal(g,mx,my,c,age,live);
    }

    private void details(GuiGraphics g,int l,int t,int wide,Cargo c,long age,boolean live) {
        box(g,l,t,wide,mapH,CARD);
        int inset=wide>=145?10:5;
        int left=l+inset, space=wide-2*inset;
        if (c==null) {
            int mid=l+wide/2;
            center(g,"Доки хаба",mid,t+9,space,PAPER);
            for (int i=0;i<2;i++) {
                int top=t+mapH*(i+1)/3;
                String state=!live?"Нет данных":!panel.lane(i).dock()?"Без площадки":panel.lane(i).active()?"Разгрузка":"Свободен";
                if (live && panel.lane(i).preview()) state="Пробный рейс";
                if (space>=147) {
                    label(g,origin(i),left,top,54,tint(i));
                    text(g,state,left+54,top,space-54,MUTED,2,false);
                } else {
                    center(g,origin(i),mid,top-5,space,tint(i));
                    center(g,state,mid,top+6,space,MUTED);
                }
            }
            return;
        }
        Phase phase=phase(c,age,live);
        int color=tint(c.side()),bottom=t+mapH;
        boolean large=mapH>=141 && wide>=145;
        int row=large?17:13;
        int top=t+(large?10:5);
        int idWidth=space>125?space-58:space/2;
        text(g,(wide>=170?"Груз ":"")+"№"+c.id(),left,top,idWidth,PAPER,0,true);
        text(g,origin(c.side()),left+idWidth,top,space-idWidth,color,2,false);
        g.fill(left,top+row-3,left+space,top+row-2,EDGE);
        int iconY=top+row+(large?8:4);
        ClientHubReactorCatalog.draw(g,c.resource(),icon(c),left,iconY);
        text(g,material(c),left+20,iconY-1,space-20,PAPER,0,true);
        label(g,amount(c),left+20,iconY+10,space-20,color);
        int by=iconY+(large?26:21);
        label(g,c.player()+(c.team().isBlank()?"":"  ·  "+c.team()),left,by,space,PAPER);
        if (mapH>=103) label(g,c.project().title,left,by+row-2,space,MUTED);
        var lane=panel.lane(c.side());
        int elapsed=live && lane.contains(c.id())?lane.position(age):0;
        boolean moving=phase==Phase.FLIGHT || phase==Phase.UNLOAD || phase==Phase.TRANSFER;
        int line=bottom-(large?33:19), state=line-(large?18:12);
        int highlight=ink(phase,c.side());
        String action=phase.label;
        if (phase==Phase.TRANSFER && large) action="Передача в проект";
        label(g,action,left,state,space-(moving?27:0),highlight);
        if (moving) text(g,((DROP-elapsed+999)/1000)+" с",left+space-28,state,28,PAPER,2,false);
        int done=moving?Math.max(1,elapsed*space/DROP):phase==Phase.QUEUE?0:space;
        g.fill(left,line,left+space,line+3,EDGE);
        if (done>0) g.fill(left,line,left+done,line+3,highlight);
        if (large) {
            String hint=!live?"Данные дока недоступны":!lane.dock()?"Вклад принят без дока":
                    phase==Phase.QUEUE?"Ожидает свободный кран":moving?"Вклад уже засчитан":"Вклад засчитан";
            label(g,hint,left,line+12,space,MUTED);
        }
    }

    private void journal(GuiGraphics g,int mx,int my,Cargo focus,long age,boolean live) {
        int base=table-23, left=x+9;
        String slice=rows.isEmpty()?"":(offset+1)+"–"+Math.min(rows.size(),offset+visible)+" / "+rows.size();
        String heading=compact()?"Поставки":"Поставки  ·  последний час";
        text(g,heading,left+2,base+5,up()-left-5,PAPER,0,true);
        if (up()-left>font.width(Component.literal(heading).withStyle(ClientHubTabFonts.heading()))+75)
            text(g,slice,up()-73,base+5,65,MUTED,2,false);
        int step=(chips()-up())/2;
        button(g,up(),base,step-2,18,"‹",offset>0?PAPER:EDGE,offset>0 && inside(mx,my,up(),base,step,18));
        button(g,up()+step,base,step-2,18,"›",offset+visible<rows.size()?PAPER:EDGE,
                offset+visible<rows.size() && inside(mx,my,up()+step,base,step,18));
        for (int i=-1;i<2;i++) {
            int l=chips()+(i+1)*cell();
            button(g,l,base,cell()-2,18,i<0?"Все":origin(i),i<0?PAPER:tint(i),
                    filter==i || inside(mx,my,l,base,cell()-2,18));
        }
        if (rows.isEmpty()) {
            int mid=table+visible*stride/2;
            String empty=panel==null?(Util.getMillis()-opened>6000?"Откройте проект заново":"Загрузка журнала…"):
                    "За последний час нет поставок"+(filter<0?"":" с "+origin(filter));
            center(g,empty,x+w/2,mid-10,w-32,PAPER);
            center(g,"Здесь появятся грузы, принятые через «Зенит».",x+w/2,mid+4,w-32,MUTED);
            return;
        }
        Cargo tooltip=null;
        for (int i=0;i<visible && offset+i<rows.size();i++) {
            Cargo c=rows.get(offset+i);
            int top=table+i*stride, right=x+w-12, ty=top+(stride-8)/2;
            boolean hot=inside(mx,my,left,top,w-19,stride-1);
            if (hot) tooltip=c;
            int color=tint(c.side());
            boolean chosen=focus!=null && c.id()==focus.id();
            box(g,left,top,w-19,stride-2,chosen?0xff1a3454:hot?0xff192e4a:i%2==0?CARD:0xff0d1a2e);
            if (chosen) g.fill(left,top+2,left+2,top+stride-4,color);
            int cur=left+7;
            if (w>=530) {
                label(g,CLOCK.format(Instant.ofEpochMilli(c.time())),cur,ty,52,MUTED);
                cur+=57;
            }
            int source=compact()?40:49;
            label(g,origin(c.side()),cur,ty,source-2,color);
            cur+=source;
            if (!compact()) {
                int sender=w>=530?96:81;
                label(g,c.player(),cur,ty,sender-5,PAPER);
                cur+=sender;
            }
            int status=compact()?65:82,qty=compact()?62:85;
            int end=right-status-qty;
            ClientHubReactorCatalog.draw(g,c.resource(),icon(c),cur,ty-4);
            label(g,material(c),cur+20,ty,end-cur-22,PAPER);
            text(g,amount(c),end,ty,qty-4,MUTED,2,false);
            var phase=phase(c,age,live);
            text(g,phase.label,right-status,ty,status-5,ink(phase,c.side()),2,false);
        }
        if (rows.size()>visible) {
            int size=visible*stride, n=Math.max(6,size*visible/rows.size());
            int t=table+offset*(size-n)/(rows.size()-visible);
            g.fill(x+w-8,t,x+w-6,t+n,0xff6497c6);
        }
        if (tooltip!=null) {
            var c=tooltip;
            g.renderComponentTooltip(font,List.of(
                    Component.literal("№"+c.id()+"  ·  "+CLOCK.format(Instant.ofEpochMilli(c.time()))+" МСК  ·  "+origin(c.side())),
                    Component.literal(c.player()+(c.team().isBlank()?"":"  ·  "+c.team())),
                    Component.literal(material(c)+"  ×  "+amount(c)),
                    Component.literal(c.project().title+"  ·  "+phase(c,age,live).label)),mx,my);
        }
    }
}
