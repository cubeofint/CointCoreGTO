package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchiveNetwork;
import Crazer.cubeofinterest.cointcoregto.HubArchivePage;
import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static java.lang.Math.*;

/** All fields of one page are a single draft, including the alternate endings. */
final class ClientHubArchiveEditor extends Screen {
    private static final int PAPER=0xffedf6ff, MUTED=0xffaac2db, MINT=0xff6af0bf, WARN=0xffffb966;
    private final ClientHubArchive parent;
    private final HubArchivePage page;
    private final Map<Field,String> before;
    private final EnumMap<Field,String> draft=new EnumMap<>(Field.class);
    private Field selected;
    private MultiLineEditBox box;
    private int x,y,w,h,side,row,waiting;
    private long sent;
    private String error;
    private boolean conflict;

    ClientHubArchiveEditor(ClientHubArchive parent,HubArchivePage page) {
        super(Component.literal("Редактор архива"));
        this.parent=parent;
        this.page=page;
        before=ClientHubArchiveBook.page(page);
        draft.putAll(before);
        selected=page==HubArchivePage.HALL?Field.HEADER:Field.FIRST;
    }

    private String value(Field key) { return page.text(draft,key); }
    private boolean changed(Field key) { return !value(key).equals(page.text(before,key)); }
    private boolean dirty() { return page.fields.stream().anyMatch(this::changed); }
    private boolean stale() { return conflict || !before.equals(ClientHubArchiveBook.page(page)); }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        w=min(548,round(width*.89f));
        h=min(288,round(height*.85f));
        x=(width-w)/2;
        y=(height-h)/2;
        side=min(151,w/3);
        row=min(28,(h-86)/8);
        select(selected);
    }

    private void select(Field key) {
        selected=key;
        if (box!=null) removeWidget(box);
        box=addRenderableWidget(new MultiLineEditBox(font,x+side+10,y+53,w-side-26,h-147,
                Component.literal("Введите текст"),Component.literal(key.label)) {
            @Override protected void renderBackground(GuiGraphics g) {
                int l=getX(),t=getY();
                g.fill(l-1,t-1,l+getWidth()+1,t+getHeight()+1,isFocused()?0xff4e99b2:0xff254666);
                g.fill(l,t,l+getWidth(),t+getHeight(),0xff081625);
            }
        });
        box.setCharacterLimit(key.limit);
        box.setValue(value(key));
        box.setValueListener(s->{
            if (s.equals(page.defaults.get(key))) draft.remove(key);
            else draft.put(key,s);
            error=null;
        });
        setInitialFocus(box);
    }

    @Override public void tick() {
        box.tick();
        if (waiting!=0 && Util.getMillis()-sent>10000) {
            waiting=0;
            error="Нет ответа. Откройте архив снова для сверки.";
            ClientHubArchiveBook.refresh();
        }
    }

    private Field invalid() {
        for (var key:page.fields) if (!key.valid(value(key))) return key;
        return null;
    }

    private void save() {
        if (waiting!=0 || !dirty() || stale() || !ClientHubArchiveBook.editable()) return;
        var bad=invalid();
        if (bad!=null) { select(bad); return; }
        sent=Util.getMillis();
        waiting=ClientHubArchiveBook.save(page,before,page.overrides(draft));
        if (waiting==0) error="Нет связи с архивом.";
    }

    void receive(HubArchiveNetwork.Book msg) {
        if (waiting==0 || msg.token()!=waiting) return;
        waiting=0;
        switch (msg.result()) {
            case SAVED -> {
                minecraft.setScreen(parent);
                minecraft.player.displayClientMessage(Component.literal("Архив станции · Изменения сохранены"),true);
            }
            case CONFLICT -> conflict=true;
            case DENIED -> error="Сохранение доступно только оператору.";
            default -> {}
        }
    }

    @Override public void onClose() {
        if (waiting!=0) return;
        if (!dirty()) { minecraft.setScreen(parent); return; }
        minecraft.setScreen(new ConfirmScreen(leave->minecraft.setScreen(leave?parent:this),
                Component.literal("Выйти без сохранения?"),
                Component.literal("Черновик этой страницы будет потерян."),
                Component.literal("Выйти"),Component.literal("Продолжить правку")));
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (waiting!=0) return true;
        if (key==GLFW.GLFW_KEY_S && hasControlDown()) { save(); return true; }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char ch,int mods) {
        return waiting!=0 || super.charTyped(ch,mods);
    }

    private int fieldAt(double u,double v) {
        if (u<10 || u>side || v<36 || v>=36+row*page.fields.size()) return -1;
        return (int)(v-36)/row;
    }

    private int action(double u,double v) {
        if (v<h-31 || v>=h-8) return -1;
        if (u>=10 && u<side) return 0;
        if (u>=side+10 && u<w-109) return 1;
        if (u>=w-102 && u<w-10) return 2;
        return -1;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (waiting!=0) return true;
        if (button==0) {
            double u=mx-x,v=my-y;
            int index=fieldAt(u,v);
            if (index>=0) { select(page.fields.get(index)); return true; }
            switch (action(u,v)) {
                case 0 -> { onClose(); return true; }
                case 1 -> { box.setValue(page.defaults.get(selected)); setFocused(box); return true; }
                case 2 -> { save(); return true; }
            }
        }
        return super.mouseClicked(mx,my,button);
    }

    private void text(GuiGraphics g,String value,int u,int v,int width,float size,int ink,boolean center) {
        var label=Component.literal(value).withStyle(size>1 ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int length=font.width(label);
        float s=min(size,width/(float)max(1,length));
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x+u+(center?(width-s*length)/2:0),y+v-4*s,0);
        pose.scale(s,s,1);
        g.drawString(font,label,0,0,ink,false);
        pose.popPose();
    }

    private void button(GuiGraphics g,int left,int right,String title,int ink,boolean hot) {
        g.fill(x+left,y+h-31,x+right,y+h-8,hot?ink:0xff18314b);
        text(g,title,left+4,h-20,right-left-8,1,hot?0xff071125:ink,true);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x99020812);
        g.fill(x-1,y-1,x+w+1,y+h+1,0xff395b77);
        g.fill(x,y,x+w,y+h,0xff071322);
        g.fillGradient(x,y,x+w,y+29,0xff193651,0xff0f2338);
        g.fill(x,y,x+72,y+2,MINT);
        text(g,"Редактор архива",11,15,side-15,1.32f,PAPER,false);
        text(g,page==HubArchivePage.HALL?"Стойка и прибытие":value(Field.TAB),side+10,15,w-side-74,1.13f,MINT,false);
        text(g,"OP",w-46,15,34,1,MUTED,true);
        int hot=fieldAt(mx-x,my-y);
        for (int i=0;i<page.fields.size();i++) {
            var key=page.fields.get(i);
            int top=36+row*i;
            g.fill(x+10,y+top,x+side,y+top+row-2,key==selected?0xff22465f:i==hot?0xff18354b:0xff10243a);
            if (key==selected) g.fill(x+10,y+top,x+12,y+top+row-2,MINT);
            text(g,key.label,16,top+row/2-1,side-29,1,key==selected?MINT:PAPER,false);
            if (changed(key)) g.fill(x+side-9,y+top+row/2-3,x+side-5,y+top+row/2+1,WARN);
        }
        text(g,selected.label,side+10,42,w-side-27,1.07f,PAPER,false);
        super.render(g,mx,my,partial);
        text(g,selected.paragraph?"До двух переносов вручную. Текст переносится автоматически.":"Одна строка без переносов",
                side+10,h-68,w-side-23,.91f,MUTED,false);
        var bad=invalid();
        String status=waiting!=0?"Сохраняем…":error!=null?error:
                !ClientHubArchiveBook.editable()?"Нет прав оператора. Изменения не сохранены.":
                stale()?"Страница изменена. Скопируйте правки и откройте её заново.":
                bad!=null?"Проверьте поле «"+bad.label+"». Нужен текст без лишних переносов и кодов цвета.":
                dirty()?"Сохранить все правки страницы   /   Ctrl + S":"Сохранённый текст виден всем игрокам станции.";
        boolean ready=dirty() && waiting==0 && !stale() && bad==null && ClientHubArchiveBook.editable();
        text(g,status,10,h-46,w-20,1,ready?MINT:bad!=null || error!=null || stale()?WARN:MUTED,false);
        int a=waiting==0?action(mx-x,my-y):-1;
        button(g,10,side,"Назад",PAPER,a==0);
        button(g,side+10,w-109,"Сбросить поле",MUTED,a==1);
        button(g,w-102,w-10,"Сохранить",ready?MINT:0xff63829c,ready && a==2);
    }
}
