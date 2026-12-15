package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

public final class ProjectReceiverScreen extends Screen {
    private final Connection connection;
    private final Panel data;
    private final List<ClientHubReactorCatalog.Entry> entries;
    private int x,y,w,h,first,rows,index,confirm,timeout,refreshAfterDebit;
    private boolean returning;
    private int flight;
    private String amount="";
    private EditBox input;
    private Control review;

    private ProjectReceiverScreen(Connection connection,Panel data) {
        super(Component.translatable(data.zenith()?"gui.cointcoregto.zenith":"block.cointcoregto.project_receiver"));
        this.connection=connection;
        this.data=data;
        this.flight=data.flightTicks();
        entries=data.rows().stream().map(r->ClientHubReactorCatalog.entry(r.id())).toList();
        index=0;
        for (int i=0;i<entries.size();i++) if (data.rows().get(i).limit()>0) {index=i;break;}
    }

    public static void receive(Connection source,Panel data) {
        var mc=Minecraft.getInstance();
        if (mc.getConnection()==null || source!=mc.getConnection().getConnection() || mc.player==null
                || !data.pos().closerToCenterThan(mc.player.position(),7)
                || mc.screen!=null && !(mc.screen instanceof ProjectReceiverScreen)) return;
        var screen=new ProjectReceiverScreen(source,data);
        // SQL acceptance and AE2's cached stock both lag the initial reply. Refresh once after either operation.
        if (mc.screen instanceof ProjectReceiverScreen old && old.data.pos().equals(data.pos())
                && old.timeout>0) {
            if (old.confirm>0 && data.flightTicks()>0 && old.data.zenith()) {
                // Clear the view for liftoff. The server confirms actual credit separately.
                mc.setScreen(null);
                mc.player.displayClientMessage(Component.literal("Зенит · "+data.notice()),true);
                return;
            }
            if (old.returning) screen.refreshAfterDebit=20;
            else if (old.confirm>0 && !data.canSend()) screen.refreshAfterDebit=60;
        }
        if (mc.screen instanceof ProjectReceiverScreen old && old.data.pos().equals(data.pos())
                && old.index<data.rows().size() && old.index<old.data.rows().size()
                && old.data.rows().get(old.index).id().equals(data.rows().get(old.index).id())) screen.index=old.index;
        mc.setScreen(screen);
    }

    private Row selected() { return data.rows().get(index); }
    private int value() {
        try { return HubReactorMaterial.quantity(amount); }
        catch (IllegalArgumentException ex) { return 0; }
    }
    private Control button(String text,int l,int top,int width,boolean bright,Runnable press) {
        return addRenderableWidget(new Control(Component.literal(text),l,top,width,bright,()->{
            if (timeout==0) press.run();
        }));
    }
    private void send(int row,int n) {
        if (timeout!=0) return;
        timeout=100;
        ProjectReceiverNetwork.request(data,row,n);
    }
    private void back() { returning=false;confirm=0;rebuildWidgets(); }
    @Override public void onClose() {
        if ((returning || confirm>0) && timeout==0) back();
        else super.onClose();
    }
    @Override public void tick() {
        if (minecraft.getConnection()==null || minecraft.getConnection().getConnection()!=connection ||
                minecraft.player==null || !data.pos().closerToCenterThan(minecraft.player.position(),7)) super.onClose();
        if (minecraft.screen!=this) return;
        if (flight>0 && --flight==0 && timeout==0 && !returning) send(REFRESH,0);
        if (refreshAfterDebit>0 && --refreshAfterDebit==0 && timeout==0 && !returning && confirm==0 && amount.isEmpty())
            send(REFRESH,0);
        if (input!=null) input.tick();
        if (timeout>0 && --timeout==0) super.onClose();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        w=Math.min(width-12,500);
        rows=Math.min(6,Math.max(1,(height-146)/26));
        h=134+26*rows;
        x=(width-w)/2;
        y=(height-h)/2;
        int right=x+w-12,base=y+h-34;
        input=null;review=null;
        button("×",right-22,y+9,22,false,this::onClose);
        if (confirm>0 || returning) {
            button("Назад",x+12,base,87,false,this::back);
            button(returning?"Вернуть в МЭ":data.zenith()?"Запустить рейс":"Подтвердить",right-120,base,120,true,
                    ()->send(returning?RETURN:index,confirm));
            return;
        }
        button("Обновить",right-97,y+9,70,false,()->send(REFRESH,0));
        if (index<first || index>=first+rows) first=index/rows*rows;
        int end=Math.min(entries.size(),first+rows);
        for (int i=first;i<end;i++) addRenderableWidget(new Line(i));
        if (entries.size()>rows) {
            button("‹",x+12,base-26,21,false,()->turn(-1)).active=first>0;
            button("›",x+78,base-26,21,false,()->turn(1)).active=end<entries.size();
        }
        if (!data.refund().isEmpty()) {
            button("Вернуть остаток",right-124,base,124,true,()->{returning=true;rebuildWidgets();});
        } else if (!entries.isEmpty()) {
            input=new EditBox(font,x+12,base+1,w-188,18,Component.literal("Количество"));
            input.setMaxLength(24);
            input.setHint(Component.literal("Число, 1K, 1M"));
            input.setValue(amount);
            input.setResponder(s->{amount=s;updateButton();});
            input.setEditable(data.canSend());
            addRenderableWidget(input);
            button("Макс.",right-144,base,48,false,()->input.setValue(""+selected().limit()))
                    .active=selected().limit()>0 && data.canSend();
            review=button(data.zenith()?"К отправке":"Сдать",right-91,base,91,true,()->{confirm=value();rebuildWidgets();});
            updateButton();
        }
    }

    private void updateButton() {
        if (review!=null) review.active=data.canSend() && value()>0 && value()<=selected().limit();
    }
    private void turn(int by) {
        int n=first+by*rows;
        if (n>=0 && n<entries.size() && timeout==0) {first=index=n;amount="";rebuildWidgets();}
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (confirm==0 && !returning && delta!=0) {turn(delta>0?-1:1);return true;}
        return false;
    }
    private static String num(long n) { return String.format(Locale.ROOT,"%,d",n).replace(',',' '); }
    private void text(GuiGraphics g,String value,int x,int y,int width,int color) {
        shortened(g,font,Component.literal(value),x,y,width,color);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        renderBackground(g);
        panel(g,x,y,w,h);
        int right=x+w-12,base=y+h-34;
        text(g,title.getString(),x+13,y+11,w-126,TEXT);
        text(g,(data.side()==0?"Normal":data.side()==1?"Expert":"GTO")+"  /  "+data.title(),x+13,y+24,w-126,BLUE);
        g.fill(x+12,y+39,right,y+40,0xff26466b);
        if (data.zenith()) {
            int length=right-x-12;
            g.fill(x+12,y+38,x+12+length*(FLIGHT_TICKS-flight)/FLIGHT_TICKS,y+40,flight>0?GOLD:BLUE);
        }
        if (confirm>0 || returning) {
            String id=returning?data.refund():selected().id();
            var e=ClientHubReactorCatalog.entry(id);
            int l=x+19,mid=y+h/2;
            text(g,returning?"Возврат остатка в подключённую сеть":data.zenith()
                    ?"Списание из МЭ-сети  ·  Рейс 30 с":"Списание из подключённой МЭ-сети",l,mid-41,w-38,GOLD);
            card(g,x+12,mid-24,w-24,46,true,false);
            ClientHubReactorCatalog.draw(g,id,e.stack(),l+2,mid-9);
            text(g,e.name(),l+26,mid-15,w-70,TEXT);
            text(g,HubReactorMaterial.registryId(id),l+26,mid+1,w-70,MUTED);
            int count=returning?data.units():confirm;
            text(g,num(count)+(HubReactorMaterial.liquid(id)?" мБ":" шт.")+"   ·   "+
                    (returning?"МЭ-сеть":selected().cargo()?"Экспедиция":data.title()),l,mid+32,w-36,GREEN);
            if (timeout>0) text(g,"Ожидание ответа…",l,base-17,w-40,MUTED);
        } else {
            int col=Math.min(110,(w-32)/3);
            text(g,"Ресурс",x+18,y+47,w-2*col-30,MUTED);
            text(g,"В МЭ-сети",right-2*col,y+47,col,BLUE);
            text(g,"Осталось",right-col,y+47,col,GOLD);
            if (entries.isEmpty()) text(g,"Сейчас нет открытых поставок.",x+18,y+69,w-36,MUTED);
            int margin=entries.size()>rows?108:13;
            if (margin==108) text(g,(first/rows+1)+" / "+((entries.size()+rows-1)/rows),x+38,base-20,39,TEXT);
            String tip=data.notice();
            if (timeout>0) tip="Ожидание ответа…";
            else if (!data.refund().isEmpty()) tip="К возврату  ·  "+num(data.units())+(HubReactorMaterial.liquid(data.refund())?" мБ":" шт.");
            else if (flight>0) {
                int age=FLIGHT_TICKS-flight;
                String phase=age<60?"Подготовка":age<200?"Погрузка":age<280?"Зарядка колец":
                        age<460?"Подъём":age<540?"На орбите":"Возврат платформы";
                tip=phase+"  ·  до нового рейса "+((flight+19)/20)+" с";
            }
            else if (data.canSend() && !entries.isEmpty() && (tip.isEmpty() || !amount.isEmpty())) {
                if (selected().left()==0) tip="Эта квота закрыта.";
                else if (selected().stock()==0) tip="Ресурса нет в МЭ-сети.";
                else if (!amount.isEmpty() && (value()==0 || value()>selected().limit())) tip="Укажи от 1 до "+num(selected().limit())+selected().unit();
                else tip=(selected().cargo()?"Экспедиция":"Проект")+"  ·  до "+num(selected().limit())+selected().unit();
            }
            text(g,tip,x+margin,base-20,w-margin-12,data.canSend()?BLUE:GOLD);
            if (!data.refund().isEmpty()) text(g,ClientHubReactorCatalog.entry(data.refund()).name(),x+12,base+6,w-159,TEXT);
        }
        super.render(g,mx,my,delta);
    }

    private final class Line extends AbstractButton {
        final int i;
        Line(int i) {
            super(ProjectReceiverScreen.this.x+12,ProjectReceiverScreen.this.y+61+(i-first)*26,w-24,24,
                    Component.literal(entries.get(i).name()));
            this.i=i;
            var r=data.rows().get(i);
            setTooltip(Tooltip.create(Component.literal((r.cargo()?"Экспедиция":data.title())+" · "+getMessage().getString()
                    +"\n"+HubReactorMaterial.registryId(r.id())+"\nВ МЭ-сети  "+num(r.stock())+r.unit())));
        }
        @Override public void onPress() {
            if (timeout==0 && index!=i) {index=i;amount="";rebuildWidgets();}
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            int l=getX(),top=getY(),right=l+getWidth(),col=Math.min(110,(w-32)/3);
            var row=data.rows().get(i);
            var e=entries.get(i);
            card(g,l,top,getWidth(),24,i==index,isHoveredOrFocused());
            ClientHubReactorCatalog.draw(g,e.id(),e.stack(),l+5,top+4);
            text(g,(row.cargo()?"↗ ":"")+e.name(),l+26,top+8,getWidth()-2*col-30,i==index?TEXT:MUTED);
            text(g,num(row.stock()),right-2*col,top+8,col-6,BLUE);
            text(g,row.left()==0?"Собрано":num(row.left())+(HubReactorMaterial.liquid(row.id())?" мБ":""),right-col,top+8,col-4,row.left()==0?GREEN:GOLD);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
