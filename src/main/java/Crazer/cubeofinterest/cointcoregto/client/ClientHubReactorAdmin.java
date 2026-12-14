package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorRules.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Keeps unsaved values local, including across resize and validation errors. */
public final class ClientHubReactorAdmin extends Screen {
    private static volatile Connection granted;
    public static boolean available() { var c=granted; return c!=null && c.isConnected(); }
    static void reset() { granted=null; }

    public static void receive(Connection connection, Reply data) {
        if (connection!=ClientHub.connection() || !connection.isConnected()) return;
        var mc=Minecraft.getInstance();
        var screen=mc.screen instanceof ClientHubReactorAdmin a ? a : null;
        switch (data.kind()) {
            case DENY -> { reset(); if (screen!=null) mc.setScreen(null); }
            case ALLOW -> granted=connection;
            case OPEN -> {
                granted=connection;
                if (screen==null) mc.setScreen(new ClientHubReactorAdmin(data));
                else screen.accept(data);
            }
            case SAVED -> { if (screen!=null) screen.accept(data); }
            case ERROR -> {
                if (screen!=null) {
                    screen.waitUntil=0;
                    screen.mode=Mode.EDIT;
                    screen.notice=data.error();
                    screen.rebuildWidgets();
                } else if (mc.player!=null) mc.player.displayClientMessage(Component.literal(data.error()),false);
            }
        }
    }

    private static final int TEXT=0xffeef5ff, MUTED=0xff9db2cf, CYAN=0xff61e2ff, GOLD=0xffffbd62,
            GREEN=0xff6be8bb, ERR=0xffff9394, BORDER=0xff294566;
    private static final int ROWS=6;
    private enum Mode { EDIT, PREVIEW, EXIT, SWITCH, RELOAD, CONTROL }
    private Mode mode=Mode.EDIT;
    private Reply source;
    private final String[] draft=new String[FIELDS.size()];
    private final List<Integer> changed=new ArrayList<>();
    private final List<EditBox> fields=new ArrayList<>();
    private int selectedAction;
    private int page, offset, x, y, w, h, start, end, rail, left, top, row, col;
    private long waitUntil;
    private String notice="", invalid="";
    private Action primary;
    private HubReactorRules candidate;

    private ClientHubReactorAdmin(Reply source) {
        super(Component.literal("Настройки проектов"));
        accept(source);
    }

    private void accept(Reply next) {
        source=next;
        if (page==11 && source.options()==null) page=0;
        for (int i=0;i<draft.length;i++) draft[i]=next.rules().values().get(i).toString();
        mode=Mode.EDIT;
        notice=next.kind()==Kind.SAVED ? "Сохранено  ·  версия "+next.revision() : "";
        waitUntil=0;
        validateDraft();
        if (minecraft!=null) rebuildWidgets();
    }

    private void validateDraft() {
        changed.clear();
        candidate=null;
        invalid="";
        var numbers=new ArrayList<Integer>();
        for (int i=0;i<draft.length;i++) {
            int value=draft[i].isEmpty() ? -1 : Integer.parseInt(draft[i]);
            numbers.add(value);
            if (value!=source.rules().values().get(i)) changed.add(i);
        }
        try { candidate=new HubReactorRules(numbers); }
        catch (IllegalArgumentException ex) { invalid=ex.getMessage(); }
        if (primary!=null && mode==Mode.EDIT) primary.active=candidate!=null && !changed.isEmpty();
    }

    private void show(Mode next) {
        mode=next;
        offset=0;
        notice="";
        rebuildWidgets();
    }
    private void confirm(Mode action) {
        if (waitUntil!=0) return;
        if (changed.isEmpty()) execute(action);
        else show(action);
    }
    private void execute(Mode action) {
        if (waitUntil!=0) return;
        if (action==Mode.EXIT) { super.onClose(); return; }
        if (!available() || granted!=ClientHub.connection()) { super.onClose(); return; }
        waitUntil=Util.getMillis()+12000;
        if (action==Mode.CONTROL) {
            HubReactorAdminNetwork.request(new Control(source.options().token(),selectedAction));
            rebuildWidgets();
            return;
        }
        boolean save=action==Mode.PREVIEW;
        HubReactorAdminNetwork.request(new Request(action==Mode.SWITCH?!source.demo():source.demo(),
                source.revision(),save?candidate:null));
        rebuildWidgets();
    }

    @Override public void tick() {
        if (granted==null || granted!=ClientHub.connection()) { super.onClose(); return; }
        if (waitUntil!=0 && Util.getMillis()>waitUntil) {
            waitUntil=0;
            show(Mode.EDIT);
            notice="Нет ответа. Обновите данные.";
        }
        fields.forEach(EditBox::tick);
    }

    @Override public void onClose() {
        if (waitUntil!=0) return;
        if (mode==Mode.EDIT) confirm(Mode.EXIT);
        else show(Mode.EDIT);
    }
    @Override public boolean isPauseScreen() { return false; }
    private boolean frozen() { return page<source.completed(); }
    private static String section(int id) {
        if (id<6) return HubReactorChain.ALL.get(id).title;
        if (id<9) return HubReactorExpedition.ROUTES.get(id-6).title;
        return id==9 ? "Бонусы" : id==10?"Таймеры":"Управление";
    }
    private static int pageOf(int i) { return i<CARGO ? i/10 : 6+(i-CARGO)/6; }

    @Override protected void init() {
        fields.clear();
        primary=null;
        w=Math.min(546,width-10);
        h=Math.min(320,height-8);
        x=(width-w)/2;
        y=(height-h)/2;
        end=x+w-10;
        rail=Math.min(148,w/3);
        left=x+rail+13;
        top=y+33;
        if (waitUntil!=0) return;
        if (mode!=Mode.EDIT) {
            button(x+10,y+h-30,77,21,"Назад",()->show(Mode.EDIT),0);
            if (mode==Mode.PREVIEW && changed.size()>ROWS) {
                button(x+w/2-48,y+h-30,23,21,"‹",()->{offset-=ROWS;rebuildWidgets();},0).active=offset>0;
                button(x+w/2+25,y+h-30,23,21,"›",()->{offset+=ROWS;rebuildWidgets();},0).active=offset+ROWS<changed.size();
            }
            button(end-99,y+h-30,99,21,mode==Mode.PREVIEW?"Сохранить":"Продолжить",()->execute(mode),1);
            return;
        }
        button(end-159,y+6,63,20,source.demo()?"Демо ⇄":"Сезон ⇄",()->confirm(Mode.SWITCH),0);
        button(end-92,y+6,66,20,"Обновить",()->confirm(Mode.RELOAD),0);
        button(end-22,y+6,22,20,"×",this::onClose,0);
        int pages=source.options()==null?11:12;
        for (int i=0;i<pages;i++) {
            int index=i, base=top+i*(h-75)/pages, next=top+(i+1)*(h-75)/pages;
            button(x+8,base,rail-5,next-base-1,section(i),()->{page=index;show(Mode.EDIT);},i==page?2:3);
        }
        if (page==11) {
            var labels=source.options().labels();
            for (int i=0;i<labels.size();i++) {
                int index=i;
                button(left,top+62+32*i,end-left,24,labels.get(i),()->{
                    selectedAction=index;
                    show(Mode.CONTROL);
                },i+1==labels.size()?1:0).active=changed.isEmpty();
            }
            button(end-100,y+h-30,100,21,"К настройкам",()->{page=0;show(Mode.EDIT);},0);
            return;
        }
        start=page<6?page*10:CARGO+(page-6)*6;
        int n=page<6?5:3;
        row=(h-108)/n;
        col=page<9?Math.min(83,(end-left)*27/100):(end-left-6)/2;
        for (int i=0;i<n;i++) for (int side=0;side<2;side++) {
            int key=start+(page<9 ? i*2+side : side*3+i);
            int l=page<9 ? end-(2-side)*col : left+side*(col+6);
            int mid=top+31+i*row+row/2;
            int wid=col-(page<9?7:10);
            int yy=mid+(page<9?-4:3);
            var input=new EditBox(font,l+5,yy,wid-5,11,Component.literal(FIELDS.get(key).label()));
            input.setBordered(false);
            input.setMaxLength(7);
            input.setFilter(v->v.matches("[0-9]{0,7}"));
            input.setValue(draft[key]);
            input.setResponder(value->{draft[key]=value;notice="";validateDraft();});
            input.setEditable(!frozen());
            input.active=!frozen();
            fields.add(addRenderableWidget(input));
        }
        button(x+8,y+h-30,rail-5,21,"По умолчанию",()->{
            for (int i=start;i<start+(page<6?10:6);i++) draft[i]=Integer.toString(FIELDS.get(i).initial(source.demo()));
            validateDraft();
            show(Mode.EDIT);
        },0).active=!frozen();
        primary=button(end-100,y+h-30,100,21,"Проверить",()->show(Mode.PREVIEW),1);
        validateDraft();
    }

    private Action button(int x,int y,int w,int h,String text,Runnable run,int kind) {
        return addRenderableWidget(new Action(x,y,w,h,text,run,kind));
    }

    private void label(GuiGraphics g,String value,int x,int y,int max,int tint,boolean bold) {
        var c=Component.literal(value).withStyle(bold ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        float scale=Math.min(1f,(float)max/Math.max(1,font.width(c)));
        g.pose().pushPose();
        g.pose().translate(x,y+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,c,0,0,tint,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,BORDER);
        box(g,x+1,y+1,w-2,h-2,0xff081323);
        g.fill(x+8,y+30,end,y+31,BORDER);
        String profile=source.demo()?"Демо":"Сезон";
        label(g,mode==Mode.EDIT?"Настройки проектов":"Настройки проектов   /   "+profile,x+11,y+12,
                mode==Mode.EDIT?w-184:w-24,TEXT,true);
        if (waitUntil!=0) {
            label(g,"Ждём ответ сервера…",x+w/2-60,y+h/2-4,120,CYAN,false);
            return;
        }
        if (mode==Mode.EDIT) renderFields(g,mx,my);
        else renderReview(g);
        super.render(g,mx,my,dt);
    }

    private void renderFields(GuiGraphics g,int mx,int my) {
        if (page==11) {
            var opts=source.options();
            label(g,"Управление сбором   /   "+(source.demo()?"Демо":"Сезон"),left+4,top+7,end-left-8,CYAN,true);
            label(g,opts.status(),left+4,top+26,end-left-8,TEXT,true);
            String help=opts.labels().isEmpty()?"Для этого режима сейчас нет доступных действий.":
                    !changed.isEmpty()?"Сначала сохраните или отмените правки.":"Действие затронет оба сервера.";
            label(g,help,left+4,top+42,end-left-8,MUTED,false);
            if (!notice.isEmpty()) label(g,notice,left,top+127,end-left,ERR,false);
            return;
        }
        boolean pair=page<9;
        if (pair) {
            label(g,page<6?"Материал":"Груз",left+3,top+6,end-left-col*2-4,MUTED,false);
            label(g,"Normal",end-col*2+5,top+6,col-6,CYAN,true);
            label(g,"Expert",end-col+5,top+6,col-6,GOLD,true);
        } else {
            label(g,"Реактор",left+5,top+6,col-7,CYAN,true);
            label(g,"Экспедиции",left+col+11,top+6,col-7,GOLD,true);
        }
        String info=frozen()?"Этап завершён. Цели зафиксированы.":
                page==9?"Проценты. Ноль отключает вариант со следующего цикла.":
                page==10?"Секунды. Действуют со следующего голосования.":
                page<6?"Текущий сбор обновится. Сданные предметы сохранятся.":"До вылета меняется текущий груз, затем следующий.";
        label(g,info,left+3,top+19,end-left-3,frozen()?GREEN:MUTED,false);
        for (int j=0;j<fields.size();j++) {
            var field=fields.get(j);
            int i=j/2, side=j%2, key=start+(pair?j:side*3+i);
            var f=FIELDS.get(key);
            int base=top+31+i*row, mid=base+row/2;
            int l=field.getX()-5;
            if (pair && side==0) {
                box(g,left,base,end-left,row-2,0xff102039);
                label(g,f.label(),left+6,mid-5,end-left-col*2-10,TEXT,false);
            }
            if (!pair) {
                box(g,l,base,col,row-2,0xff102039);
                label(g,f.label()+(page==9?"  %":""),l+5,mid-11,col-9,TEXT,false);
            }
            int value=draft[key].isEmpty()?-1:Integer.parseInt(draft[key]);
            int tint=value<f.min() || value>f.max()?ERR:changed.contains(key)?GREEN:side==0?CYAN:GOLD;
            field.setTextColor(tint);
            int yy=field.getY()-3;
            box(g,l,yy,col-2,14,field.isFocused()?tint:BORDER);
            box(g,l+1,yy+1,col-4,12,0xff081628);
            if (field.isMouseOver(mx,my) || field.isFocused()) {
                info="От "+f.min()+" до "+f.max()+"   ·   Было "+source.rules().values().get(key);
                if (page==10 && value>=f.min() && value<=f.max()) info+="   ·   "+HubReactorGrid.timer(value*1000);
            }
        }
        String status=!notice.isEmpty()?notice:!invalid.isEmpty()?invalid:changed.isEmpty()?"Версия "+source.revision():
                "Изменений  "+changed.size();
        if (w>=430 && notice.isEmpty() && invalid.isEmpty()) status+="   ·   "+(source.demo()?"Демо":"Сезон");
        label(g,status,left,y+h-24,end-left-104,!invalid.isEmpty() || !notice.isEmpty() && !notice.startsWith("Сохранено")
                ?ERR:!changed.isEmpty()||!notice.isEmpty()?GREEN:MUTED,false);
        if (info.startsWith("От ")) label(g,info,left,top+(h-108)/(page<6?5:3)*(page<6?5:3)+30,end-left,MUTED,false);
    }

    private void renderReview(GuiGraphics g) {
        if (mode==Mode.CONTROL) {
            String action=source.options().labels().get(selectedAction);
            label(g,action+"?",x+18,y+h/2-21,w-36,TEXT,true);
            label(g,source.options().status(),x+18,y+h/2-4,w-36,CYAN,false);
            String hint=action.equals("Запустить сезон")?"Сезон начнётся с нуля. Вернуться к сбору демо будет нельзя.":
                    "Изменение вступит в силу для Normal и Expert.";
            label(g,hint,x+18,y+h/2+13,w-36,GOLD,false);
            return;
        }
        if (mode!=Mode.PREVIEW) {
            label(g,"Отменить несохранённые изменения?",x+18,y+h/2-12,w-36,TEXT,true);
            label(g,"Будет сброшено изменений  "+changed.size(),x+18,y+h/2+6,w-36,GOLD,false);
            return;
        }
        label(g,"Подтверждение   ·   "+changed.size()+" изм.",x+15,top+7,w-30,CYAN,true);
        int stride=(h-108)/ROWS;
        for (int i=0;i<ROWS && offset+i<changed.size();i++) {
            int k=changed.get(offset+i), p=pageOf(k), base=top+23+i*stride;
            String group=k<POWER?section(p)+(k%2==0?"  /  Normal":"  /  Expert"):
                    (k-POWER)%6<3?"Реактор":"Экспедиции";
            String unit=k<TIMES ? k<POWER?"":"%" : " с";
            box(g,x+10,base,w-20,stride-2,0xff11223c);
            label(g,group+"  ·  "+FIELDS.get(k).label(),x+16,base+stride/2-5,w-157,TEXT,false);
            label(g,source.rules().values().get(k)+unit+"  →  "+draft[k]+unit,end-115,base+stride/2-5,110,GREEN,true);
        }
        label(g,"Квоты обновятся сразу. Бонусы и время изменятся со следующего голосования.",
                x+13,y+h-47,w-26,MUTED,false);
        if (changed.size()>ROWS) label(g,(offset/ROWS+1)+" / "+((changed.size()+ROWS-1)/ROWS),x+w/2-14,y+h-24,31,TEXT,false);
    }

    private final class Action extends AbstractButton {
        final Runnable click;
        final int kind;
        Action(int x,int y,int w,int h,String text,Runnable click,int kind) {
            super(x,y,w,h,Component.literal(text));
            this.click=click;
            this.kind=kind;
        }
        @Override public void onPress() { if (active) click.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            boolean hover=active && isHoveredOrFocused();
            box(g,getX(),getY(),width,height,!active ? 0xff142339 : kind==1 ? (hover?0xff447fff:0xff2460db)
                    : kind==2?0xff1a3b66:hover?0xff26466d:kind==3?0xff10213a:0xff182f50);
            if (kind==2) g.fill(getX()+1,getY()+2,getX()+3,getY()+height-2,CYAN);
            var text=getMessage().getString();
            int len=font.width(Component.literal(text).withStyle(ClientHubTabFonts.body()));
            label(g,text,getX()+(kind>=2?7:Math.max(4,(width-len)/2)),getY()+height/2-4,
                    width-(kind>=2?11:8),!active?MUTED:kind==2?CYAN:TEXT,false);
        }
    }
}
