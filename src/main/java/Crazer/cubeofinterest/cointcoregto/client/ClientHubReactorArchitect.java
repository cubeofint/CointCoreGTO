package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffectNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import static Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.Action.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** The hub owns the selections, blueprints and installations. Only drafts live in this screen. */
public final class ClientHubReactorArchitect extends Screen {
    private static final int TEXT=0xffeef5ff, MUTED=0xff9db2cf, CYAN=0xff61e2ff, GOLD=0xffffbd62,
            GREEN=0xff6be8bb, ERR=0xffff9394, BORDER=0xff294566, CARD=0xff102039;
    private static final Pattern NAME=Pattern.compile("[А-Яа-яЁёA-Za-z0-9][А-Яа-яЁёA-Za-z0-9 _-]{0,39}");
    private enum View { LIBRARY, CAPTURE, POSITION, MOUNT, WARNING, FINAL }
    private final Connection connection;
    private final Screen parent;
    private Panel panel;
    private View view;
    private Request pending, checked;
    private long deadline;
    private Card selected;
    private int first,visible,rail;
    private String name="",notice="";
    private HubReactorChain project=HubReactorChain.GATE;
    private final String[] coords={"","",""};
    private int turns;
    private int x,y,w,h,l,r,top,base,footer;
    private final List<EditBox> fields=new ArrayList<>();
    private Button primary;

    public static void display(Panel panel) {
        var client=Minecraft.getInstance();
        var connection=ClientHub.connection();
        if (connection==null || !connection.isConnected() || client.player==null) return;
        if (client.screen instanceof ClientHubReactorArchitect a && a.connection==connection) {
            a.accept(panel);
        } else {
            Screen parent=client.screen instanceof ClientHubReactorAdmin ? client.screen : null;
            client.setScreen(new ClientHubReactorArchitect(connection,parent,panel));
        }
    }

    private ClientHubReactorArchitect(Connection connection,Screen parent,Panel data) {
        super(Component.literal("Чертежи хаба"));
        this.connection=connection;
        this.parent=parent;
        accept(data);
    }

    private void accept(Panel data) {
        var sent=pending;
        pending=checked=null;
        if (panel==null || !Objects.equals(panel.first(),data.first()) || !Objects.equals(panel.second(),data.second())) {
            name="";
            project=HubReactorChain.GATE;
        }
        panel=data;
        notice=data.message();
        UUID id=data.selected()!=null?data.selected():selected==null?null:selected.id();
        var cards=panel.cards();
        selected=cards.stream().filter(c->c.id().equals(id)).findFirst().orElse(cards.isEmpty()?null:cards.get(0));
        view=data.capture()?View.CAPTURE:View.LIBRARY;
        if (!data.capture() && sent!=null && (sent.action()==CHECK || sent.action()==BIND)
                && selected!=null && sent.id().equals(selected.id()) && !selected.mounted()) {
            view=View.POSITION;
            // A capture token can never authorize placement. Bind the check to its exact request.
            if (sent.action()==CHECK && data.token()!=null && sent.id().equals(data.selected())) {
                checked=new Request(BIND,sent.id(),"",selected.project(),sent.center(),sent.turns(),data.token());
                view=View.MOUNT;
            }
        }
        reveal();
        if (minecraft!=null) rebuildWidgets();
    }

    private void show(View next) {
        if (pending!=null) return;
        checked=null;
        notice="";
        view=next;
        rebuildWidgets();
    }

    private void send(Action action) {
        if (pending!=null || minecraft.screen!=this || connection!=ClientHub.connection()) return;
        var id=selected==null?null:selected.id();
        var stage=selected==null?project:selected.project();
        switch (action) {
            case SAVE -> {
                if (view!=View.CAPTURE || !validName()) return;
                pending=new Request(SAVE,null,name.trim(),project,BlockPos.ZERO,0,panel.token());
            }
            case CHECK -> {
                var p=center();
                if (view!=View.POSITION || p==null || selected.mounted()) return;
                pending=new Request(CHECK,id,"",stage,p,turns,null);
            }
            case BIND -> {
                if (view!=View.MOUNT || checked==null || !checked.id().equals(id)
                        || !checked.center().equals(center()) || checked.turns()!=turns) return;
                pending=checked;
                checked=null;
            }
            case PAUSE, RESUME, REMOVE, DELETE -> {
                if (selected==null || selected.removing()) return;
                if (action==REMOVE || action==DELETE) {
                    if (view!=View.FINAL || selected.mounted()!=(action==REMOVE)) return;
                } else if (view!=View.LIBRARY || !selected.mounted() || selected.paused()!=(action==RESUME)) return;
                pending=new Request(action,id,"",stage,selected.center(),selected.turns(),null);
            }
            default -> pending=Request.simple(action,BlockPos.ZERO);
        }
        deadline=Util.getMillis()+15000;
        HubReactorArchitectNetwork.request(pending);
        rebuildWidgets();
    }

    @Override public void tick() {
        if (connection!=ClientHub.connection() || !connection.isConnected()) { super.onClose(); return; }
        if (pending!=null && Util.getMillis()>=deadline) {
            pending=null;
            if (view!=View.CAPTURE && view!=View.POSITION) view=View.LIBRARY;
            notice="Нет ответа от хаба. Обновите список чертежей.";
            rebuildWidgets();
        }
        fields.forEach(EditBox::tick);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        if (pending!=null) return;
        switch (view) {
            case LIBRARY -> minecraft.setScreen(ClientHubReactorAdmin.available()?parent:null);
            case MOUNT -> show(View.POSITION);
            default -> show(View.LIBRARY);
        }
    }

    @Override protected void init() {
        fields.clear();
        primary=null;
        w=Math.min(560,width-10);
        h=Math.min(332,height-8);
        x=(width-w)/2;
        y=(height-h)/2;
        l=x+10;
        r=x+w-10;
        top=y+34;
        footer=y+h-31;
        base=footer-(h<270?33:45);
        rail=Math.min(188,(r-l)*36/100);
        visible=(base-top-23)/32;
        if (pending!=null) return;
        button(l,footer,78,21,view==View.LIBRARY?"Закрыть":"Назад",this::onClose);
        switch (view) {
            case LIBRARY -> initLibrary();
            case CAPTURE -> initCapture();
            case POSITION -> initPosition();
            case MOUNT, WARNING, FINAL -> initReview();
        }
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,BORDER);
        box(g,x+1,y+1,w-2,h-2,0xff081323);
        g.fill(l,y+30,r,y+31,BORDER);
        String header=switch (view) {
            case LIBRARY -> "Чертежи хаба   /   "+panel.cards().size()+" из "+HubReactorArchitectNetwork.CAPACITY;
            case CAPTURE -> "Новый чертёж";
            case POSITION -> "Установка чертежа";
            case MOUNT -> "Подтверждение монтажа";
            case WARNING, FINAL -> (selected.mounted()?"Разборка":"Удаление")+"   /   "+(view==View.WARNING?1:2)+" из 2";
        };
        label(g,header,l+1,y+12,r-l-(view==View.LIBRARY?239:0),TEXT,true);
        if (pending!=null) {
            label(g,"Ждём ответ хаба…",x+w/2-50,y+h/2-4,100,CYAN,false);
            return;
        }
        switch (view) {
            case LIBRARY -> renderLibrary(g);
            case CAPTURE -> renderCapture(g);
            case POSITION -> renderPosition(g);
            case MOUNT, WARNING, FINAL -> renderReview(g);
        }
        renderHint(g,mx,my);
        super.render(g,mx,my,dt);
    }

    private void reveal() {
        if (selected==null) { first=0; return; }
        int index=panel.cards().indexOf(selected);
        if (index<first || index>=first+Math.max(1,visible)) first=Math.max(0,index);
    }

    private void scroll(int by) {
        first=Math.max(0,Math.min(first+by,panel.cards().size()-visible));
        rebuildWidgets();
    }

    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (view==View.LIBRARY && pending==null && delta!=0 && mx>=l && mx<l+rail && my>=top && my<base) {
            scroll(delta>0?-1:1);
            return true;
        }
        return super.mouseScrolled(mx,my,delta);
    }

    private void initLibrary() {
        if(selected!=null && !selected.removing() && Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.supported(connection))
            button(r-233,y+6,73,20,"Анимация",()->{
                var editor=new ClientHubReactorStudio(this,selected);
                minecraft.setScreen(editor);
                editor.load();
            }).primary();
        button(r-156,y+6,76,20,"Стержень",()->send(TOOL)).tip("Получить инструмент для выделения постройки");
        button(r-76,y+6,76,20,"Обновить",()->send(OPEN));
        boolean pair=panel.first()!=null && panel.second()!=null;
        if (pair) button(r-132,footer,132,21,"Сохранить выделение",()->send(EDIT)).primary();
        if (pair || panel.first()!=null || panel.second()!=null || panel.target()!=null)
            button(l+82,footer,Math.min(116,r-l-218),21,"Сбросить",()->send(CLEAR)).tip("Снять выделение и метку установки");
        if (selected==null) return;
        var cards=panel.cards();
        first=Math.min(first,Math.max(0,cards.size()-visible));
        for (int i=0;i<visible && first+i<cards.size();i++) {
            Card card=cards.get(first+i);
            button(l,top+i*32,rail,29,card.name(),()->{
                selected=card;
                show(View.LIBRARY);
            }).item(card.project().title,card.project().tint,selected==card)
                    .tip(card.name()+"\n"+card.project().title+"\n"+card.status());
        }
        button(l,base-21,21,20,"‹",()->scroll(-visible)).active=first>0;
        button(l+rail-21,base-21,21,20,"›",()->scroll(visible)).active=first+visible<cards.size();
        if (selected.removing()) return;
        if (HubReactorEffectNetwork.supported(connection))
            button(l+25,base-21,rail-50,21,"Эффекты",()->{
                var editor=new ClientHubReactorEffectEditor(this,selected);
                minecraft.setScreen(editor);
                editor.load();
            }).primary();
        int start=l+rail+12;
        int split=r-Math.min(104,(r-start)*43/100);
        if (selected.mounted()) {
            boolean paused=selected.paused();
            button(start,base-24,split-start-4,21,paused?"Продолжить":"Пауза",()->send(paused?RESUME:PAUSE))
                    .tip("Управление монтажом. Сбор ресурсов продолжается.");
        } else {
            button(start,base-24,split-start-4,21,"Разместить",()->{
                turns=0;
                fill(panel.target()!=null?panel.target():minecraft.player.blockPosition());
            }).primary();
        }
        button(split,base-24,r-split-4,21,selected.mounted()?"Разобрать":"Удалить",()->show(View.WARNING)).danger();
    }

    private void renderLibrary(GuiGraphics g) {
        if (selected==null) {
            box(g,l,top,r-l,base-top,CARD);
            int yy=top+(base-top)/2-36;
            label(g,"Сохраните первую постройку",l+12,yy,r-l-24,CYAN,true);
            label(g,"1    Получите стержень кнопкой вверху.",l+12,yy+22,r-l-24,TEXT,false);
            label(g,"2    ЛКМ и ПКМ укажите противоположные углы.",l+12,yy+38,r-l-24,TEXT,false);
            label(g,"3    Введите название и укажите мировой проект.",l+12,yy+54,r-l-24,TEXT,false);
            return;
        }
        if (selected.removing() || !HubReactorEffectNetwork.supported(connection))
            label(g,(first+1)+"–"+Math.min(first+visible,panel.cards().size())+" / "+panel.cards().size(),
                    l+26,base-15,rail-52,MUTED,false);
        int left=l+rail+7,span=r-left-14;
        box(g,left,top,r-left,base-top,CARD);
        int accent=selected.project().tint;
        g.fill(left+1,top+3,left+3,base-3,accent);
        int step=(base-top-34)/6;
        label(g,selected.project().title,left+8,top+6,span,accent,true);
        label(g,selected.name(),left+8,top+6+step,span,TEXT,true);
        label(g,details(selected,selected.mounted()?selected.turns():0),left+8,top+6+step*2,span,MUTED,false);
        String location=selected.mounted()?"Центр   "+point(selected.center())+"   /   "+angle(selected.turns()):
                panel.target()==null?"Метка не задана":"Метка   "+point(panel.target());
        label(g,location,left+8,top+6+step*3,span,TEXT,false);
        int tint=selected.removing() || selected.paused()?GOLD:selected.mounted()?GREEN:MUTED;
        var status=font.split(Component.literal(selected.status()).withStyle(ClientHubTabFonts.body()),span);
        int count=Math.min(status.size(),(step*2-1)/11);
        for (int i=0;i<count;i++) g.drawString(font,status.get(i),left+8,top+6+step*4+11*i,tint,false);
    }

    private boolean validName() {
        return panel.capture() && panel.token()!=null && NAME.matcher(name.trim()).matches();
    }

    private void initCapture() {
        var input=field(l+74,top+18,r-l-74,"Название",40,name);
        input.setHint(Component.literal("Например, Горизонт"));
        input.setResponder(s->{name=s; notice=""; if (primary!=null) primary.active=validName();});
        setInitialFocus(input);
        int stride=(base-top-58)/3;
        for (int i=0;i<HubReactorChain.ALL.size();i++) {
            var stage=HubReactorChain.ALL.get(i);
            int col=(r-l+4)/2;
            button(l+(i%2)*col,top+58+(i/2)*stride,col-4,stride-3,stage.title,()->{
                project=stage;
                show(View.CAPTURE);
            }).item(stride>=37?ClientHubReactor.purpose(stage):"",stage.tint,project==stage);
        }
        primary=button(r-132,footer,132,21,"Сохранить чертёж",()->send(SAVE)).primary();
        primary.active=validName();
    }

    private void renderCapture(GuiGraphics g) {
        var a=panel.first();
        var b=panel.second();
        if (a!=null && b!=null) {
            String size=dimensions(Math.abs(a.getX()-b.getX())+1,Math.abs(a.getY()-b.getY())+1,Math.abs(a.getZ()-b.getZ())+1);
            label(g,point(a)+"    →    "+point(b),l,top+3,r-l-96,MUTED,false);
            label(g,size,r-90,top+3,90,CYAN,true);
        }
        label(g,"Название",l,top+24,69,TEXT,false);
        label(g,"Проект",l,top+44,r-l-58,TEXT,true);
        label(g,name.length()+" / 40",r-48,top+44,48,MUTED,false);
        border(g,fields.get(0),0);
    }

    private void fill(BlockPos p) {
        coords[0]=Integer.toString(p.getX());
        coords[1]=Integer.toString(p.getY());
        coords[2]=Integer.toString(p.getZ());
        show(View.POSITION);
    }

    private BlockPos center() {
        try {
            return new BlockPos(Integer.parseInt(coords[0]),Integer.parseInt(coords[1]),Integer.parseInt(coords[2]));
        } catch (NumberFormatException incomplete) { return null; }
    }
    private int line(int i) { return top+2+i*(base-top-24)/5; }
    private int column(int i) { return l+i*(r-l+4)/3; }
    private void initPosition() {
        for (int i=0;i<3;i++) {
            int axis=i;
            var field=field(column(i)+14,line(3),column(i+1)-column(i)-18,"XYZ".substring(i,i+1),9,coords[i]);
            field.setFilter(v->v.matches("-?[0-9]{0,8}"));
            field.setResponder(v->{coords[axis]=v; notice=""; checked=null; if (primary!=null) primary.active=center()!=null;});
        }
        var target=panel.target();
        var mark=button(l,line(4),column(1)-l-4,20,"Метка",()->fill(target));
        mark.tip(target==null?"Shift + ПКМ стержнем по основанию":point(target));
        mark.active=target!=null;
        button(column(1),line(4),column(2)-column(1)-4,20,"Моя позиция",()->fill(minecraft.player.blockPosition()));
        var hit=minecraft.hitResult instanceof BlockHitResult b && b.getType()==HitResult.Type.BLOCK
                ?b.getBlockPos().above():null;
        var aim=button(column(2),line(4),r-column(2),20,"По прицелу",()->fill(hit));
        aim.tip("Центр над блоком под прицелом");
        aim.active=hit!=null;
        button(r-114,line(5),114,20,"Поворот   "+angle(turns)+"  ›",()->{
            turns=(turns+1)%4;
            show(View.POSITION);
        });
        primary=button(r-126,footer,126,21,"Проверить место",()->send(CHECK)).primary();
        primary.active=center()!=null;
    }

    private void renderPosition(GuiGraphics g) {
        label(g,selected.name(),l,line(0)+4,r-l,TEXT,true);
        label(g,selected.project().title,l,line(1)+4,r-l,selected.project().tint,false);
        label(g,"Центр нижнего слоя",l,line(2)+4,r-l,MUTED,false);
        for (int i=0;i<3;i++) {
            border(g,fields.get(i),14);
            label(g,"XYZ".substring(i,i+1),column(i)+5,line(3)+6,10,CYAN,true);
        }
        label(g,details(selected,turns),l,line(5)+6,r-l-120,MUTED,false);
    }

    private void initReview() {
        // Change button position between steps so a double-click cannot confirm an action.
        if (view==View.WARNING) {
            button(r-100,footer,100,21,"Далее",()->show(View.FINAL)).danger();
        } else if (view==View.MOUNT) {
            button(r-158,base-23,158,21,"Подтвердить монтаж",()->send(BIND)).primary();
        } else {
            var action=selected.mounted()?REMOVE:DELETE;
            button(r-158,base-23,158,21,selected.mounted()?"Подтвердить разборку":"Подтвердить удаление",
                    ()->send(action)).danger();
        }
    }

    private void renderReview(GuiGraphics g) {
        boolean mount=view==View.MOUNT;
        String question=mount?"Установить чертёж в хабе?":selected.mounted()?"Разобрать постройку в хабе?":"Удалить чертёж из библиотеки?";
        label(g,question,l,line(0)+4,r-l,mount?CYAN:ERR,true);
        box(g,l,line(1),r-l,line(4)-line(1)-2,CARD);
        label(g,selected.name(),l+6,line(1)+5,r-l-12,TEXT,true);
        label(g,selected.project().title,l+6,line(2)+5,r-l-12,selected.project().tint,false);
        int rotation=mount?turns:selected.turns();
        String pos=mount || selected.mounted()?point(mount?checked.center():selected.center())+"   /   "+angle(rotation)+"     ":"";
        label(g,pos+details(selected,rotation),l+6,line(3)+5,r-l-12,TEXT,false);
        String hint=mount?"Монтаж зависит от общего прогресса проекта.":selected.mounted()?
                "Блоки проекта будут сняты. Чертёж останется в библиотеке.":"Вернуть чертёж можно только повторным сохранением постройки.";
        label(g,hint,l,line(4)+5,r-l,GOLD,false);
    }

    private static String point(BlockPos p) { return p.getX()+"  "+p.getY()+"  "+p.getZ(); }
    private static String angle(int n) { return n*90+"°"; }
    private static String dimensions(int a,int b,int c) { return a+" × "+b+" × "+c; }
    private static String details(Card c,int n) {
        String size=n%2==0?dimensions(c.width(),c.height(),c.depth()):dimensions(c.depth(),c.height(),c.width());
        return size+"    /    Блоков  "+c.blocks();
    }

    private void renderHint(GuiGraphics g,int mx,int my) {
        String text=notice.isBlank()?switch (view) {
            case LIBRARY -> panel.first()!=null && panel.second()==null?"Первый угол   "+point(panel.first())+"   ·   Выберите второй угол.":
                    "Shift + ПКМ стержнем по основанию ставит метку для монтажа.";
            case CAPTURE -> name.isBlank() || validName()?"До 64 блоков по оси, 131 072 в объёме, 40 000 в чертеже.":
                    "Начните с буквы или цифры. Допустимы также пробел, _ и -.";
            case POSITION -> "Координата Y соответствует первому слою постройки.";
            case MOUNT -> "Место проверено. Изменить координаты можно кнопкой «Назад».";
            case WARNING, FINAL -> "Нажмите «Назад» для отмены.";
        }:notice;
        var value=Component.literal(text).withStyle(ClientHubTabFonts.body());
        var lines=font.split(value,r-l-12);
        int count=(footer-base-7)/11;
        box(g,l,base+3,r-l,footer-base-6,CARD);
        for (int i=0;i<Math.min(lines.size(),count);i++)
            g.drawString(font,lines.get(i),l+6,base+6+11*i,notice.isBlank()?MUTED:TEXT,false);
        if (lines.size()>count && mx>=l && mx<r && my>=base && my<footer)
            g.renderTooltip(font,value,mx,my);
    }

    private EditBox field(int left,int yy,int width,String title,int length,String value) {
        var input=new EditBox(font,left+5,yy+6,width-10,11,Component.literal(title));
        input.setBordered(false);
        input.setMaxLength(length);
        input.setValue(value);
        fields.add(addRenderableWidget(input));
        return input;
    }

    private void border(GuiGraphics g,EditBox field,int pad) {
        int left=field.getX()-5-pad,yy=field.getY()-6,width=field.getWidth()+10+pad;
        box(g,left,yy,width,20,field.isFocused()?CYAN:BORDER);
        box(g,left+1,yy+1,width-2,18,0xff081628);
    }

    private void label(GuiGraphics g,String text,int left,int yy,int width,int tint,boolean bold) {
        var value=Component.literal(text).withStyle(bold?ClientHubTabFonts.heading():ClientHubTabFonts.body());
        float scale=Math.min(1f,(float)width/Math.max(1,font.width(value)));
        g.pose().pushPose();
        g.pose().translate(left,yy+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,value,0,0,tint,false);
        g.pose().popPose();
    }

    private Button button(int left,int yy,int width,int height,String text,Runnable run) {
        return addRenderableWidget(new Button(left,yy,width,height,text,run));
    }

    private final class Button extends AbstractButton {
        final Runnable run;
        boolean danger,primary,chosen;
        String subtitle="";
        int accent;
        Button(int x,int y,int w,int h,String text,Runnable run) {
            super(x,y,w,h,Component.literal(text));
            this.run=run;
        }
        Button primary() { primary=true; return this; }
        Button danger() { danger=true; return this; }
        Button item(String subtitle,int accent,boolean chosen) {
            this.subtitle=subtitle;
            this.accent=accent;
            this.chosen=chosen;
            return this;
        }
        Button tip(String value) { setTooltip(Tooltip.create(Component.literal(value))); return this; }
        @Override public void onPress() {
            if (active && pending==null && ClientHubReactorArchitect.this.children().contains(this)) run.run();
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            boolean hover=active && isHoveredOrFocused();
            int left=getX(),yy=getY(),width=getWidth(),height=getHeight();
            int color=!active?0xff142339:danger?(hover?0xffab4054:0xff762e45):primary?(hover?0xff447fff:0xff2460db):
                    chosen?0xff1a3b66:hover?0xff26466d:accent!=0?CARD:0xff182f50;
            box(g,left,yy,width,height,color);
            String title=getMessage().getString();
            int mid=yy+height/2-4;
            if (accent!=0) {
                if (chosen) g.fill(left+1,yy+2,left+3,yy+height-2,accent);
                if (view==View.LIBRARY) {
                    var value=Component.literal(title).withStyle(chosen?ClientHubTabFonts.heading():ClientHubTabFonts.body());
                    if (font.width(value)>width-12) title=font.substrByWidth(value,width-24).getString()+"…";
                }
                label(g,title,left+7,mid-(subtitle.isEmpty()?0:6),width-12,chosen?accent:TEXT,chosen);
                if (!subtitle.isEmpty()) label(g,subtitle,left+7,mid+5,width-12,MUTED,false);
            } else {
                int len=font.width(getMessage().copy().withStyle(ClientHubTabFonts.body()));
                label(g,title,left+Math.max(4,(width-len)/2),mid,width-8,active?TEXT:MUTED,false);
            }
        }
    }
}
