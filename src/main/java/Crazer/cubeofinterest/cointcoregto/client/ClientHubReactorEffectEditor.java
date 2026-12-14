package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.Card;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffectNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffectNetwork.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffects;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffects.*;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Local draft. Opening, changing the preview and discarding never write to the server. */
public final class ClientHubReactorEffectEditor extends Screen {
    private static final int TEXT=0xffeff7ff, MUTED=0xffa4bdd9, CYAN=0xff5fe6ff, LINE=0xff294462, DARK=0xff0a1628;
    private static final int[] COLORS={0x4feaff,0x4583ff,0xa983ff,0xff658c,0xff9a42,0xffdf77,0x62ffc4,0xffffff};
    private static final String[] KEYS={"X","Y","Z","Радиус","Скорость","Старт, %","Цвет HEX"};
    private final Screen parent;
    private final Card card;
    private final Connection connection;
    private final ArrayList<Layer> layers=new ArrayList<>();
    private final ArrayList<EditBox> fields=new ArrayList<>();
    private final String[] raw=new String[7];
    private Reply saved;
    private int index,phase=100;
    private long waitUntil;
    private boolean solo,discard,invalid;
    private String message="";
    private float yaw=-.48f,pitch=.26f,zoom=1;
    private int x,y,w,h,l,r,top,footer,split,row,stageTop,stageBottom,drag;
    private Button save,world;

    ClientHubReactorEffectEditor(Screen parent,Card card) {
        super(Component.literal("Эффекты чертежа"));
        this.parent=parent;
        this.card=card;
        this.connection=ClientHub.connection();
    }

    void load() { request(null); }
    private void request(HubReactorEffects draft) {
        if (waitUntil!=0 || minecraft.screen!=this || connection!=ClientHub.connection()) return;
        waitUntil=Util.getMillis()+12000;
        HubReactorEffectNetwork.request(new Edit(card.id(),draft));
        rebuildWidgets();
    }

    void accept(Reply reply) {
        if (!reply.id().equals(card.id()) || waitUntil==0) return;
        waitUntil=0;
        message=reply.message();
        if (reply.site()!=null) {
            saved=reply;
            layers.clear();
            layers.addAll(reply.site().layers());
            index=Math.min(index,Math.max(0,layers.size()-1));
            sync();
        }
        rebuildWidgets();
    }
    private boolean dirty() { return saved!=null && (invalid || !saved.site().layers().equals(layers)); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (connection!=ClientHub.connection() || !connection.isConnected()) { minecraft.setScreen(null);return; }
        if (waitUntil!=0 && Util.getMillis()>waitUntil) {
            waitUntil=0;
            message="Нет ответа. Открой эффекты снова для сверки.";
            rebuildWidgets();
        }
        fields.forEach(EditBox::tick);
    }
    @Override public void onClose() {
        if (waitUntil!=0) return;
        if (discard || dirty()) { discard=!discard; rebuildWidgets();return; }
        minecraft.setScreen(parent);
    }

    private Layer active() { return layers.isEmpty()?null:layers.get(index); }
    private static String num(int n,int unit) {
        return n%unit==0?Integer.toString(n/unit):Float.toString(n/(float)unit);
    }
    private static String hex(int color) { return String.format(Locale.ROOT,"%06X",color); }
    private void sync() {
        invalid=false;
        var a=active();
        if (a==null) return;
        raw[0]=num(a.x2(),2);raw[1]=num(a.y2(),2);raw[2]=num(a.z2(),2);
        raw[3]=num(a.size4(),4);raw[4]=num(a.speed(),10);raw[5]=num(a.start(),1);
        raw[6]=hex(a.color());
    }
    private void switchTo(int next) {
        index=next;message="";sync();rebuildWidgets();
    }
    private void add(Style style) {
        if (layers.size()>=HubReactorEffects.LIMIT || invalid) return;
        var size=saved.site().layout();
        int scale=Math.max(2,Math.min(32,Math.min(size.width(),size.height())*2));
        layers.add(new Layer(style,size.width()-1,size.height()-1,size.depth()-1,scale,10,100,style.color));
        switchTo(layers.size()-1);
    }
    private void set(Layer next) {
        layers.set(index,next);switchTo(index);
    }
    private void style(Style type) {
        var a=active();
        if (a==null) { add(type);return; }
        if (!invalid) set(new Layer(type,a.x2(),a.y2(),a.z2(),a.size4(),a.speed(),a.start(),type.color));
    }

    private int parse(int field,int unit) {
        return new java.math.BigDecimal(raw[field].replace(',','.')).multiply(java.math.BigDecimal.valueOf(unit)).intValueExact();
    }
    private void changed(int field,String text) {
        raw[field]=text;
        message="";
        try {
            var a=new Layer(active().style(),parse(0,2),parse(1,2),parse(2,2),parse(3,4),parse(4,10),parse(5,1),
                    Integer.parseInt(raw[6].replace("#",""),16));
            if (a.fits(saved.site().layout()) && raw[6].matches("#?[0-9a-fA-F]{6}")) {
                layers.set(index,a);
                invalid=false;
            } else invalid=true;
        } catch (IllegalArgumentException | ArithmeticException e) { invalid=true; }
        if (save!=null) save.active=dirty() && !invalid;
        if (world!=null) world.active=canPreview();
    }

    private void aim() {
        var site=saved.site();
        if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK && saved.mounted()) {
            try {
                var point=active().at(site.layout(),site.center(),site.turns(),hit.getBlockPos().relative(hit.getDirection()));
                if (point.fits(site.layout())) { set(point);return; }
            } catch (IllegalArgumentException ignored) { }
        }
        message="Наведи прицел на грань блока внутри площадки.";
    }
    private boolean canPreview() {
        return !invalid && saved.mounted() && minecraft.player!=null
                && minecraft.player.blockPosition().distSqr(saved.site().center())<=112*112;
    }
    private void preview() {
        if (!canPreview()) return;
        var site=saved.site();
        ClientHubReactorEffects.preview(this,new Site(site.id(),site.layout(),site.center(),site.turns(),
                layers.stream().filter(layer->layer.visible(phase*100)).toList()));
    }

    private int row(int i) { return top+row*i; }
    @Override protected void init() {
        fields.clear(); save=world=null;
        w=Math.min(606,width-10);h=Math.min(334,height-8);
        x=(width-w)/2;y=(height-h)/2;l=x+9;r=x+w-9;
        top=y+30;footer=y+h-27;row=(footer-top-3)/7;
        split=l+(r-l)*45/100;
        stageTop=top+23; stageBottom=footer-29;
        if (waitUntil!=0) return;
        if (discard) {
            button(l,footer,88,20,"Продолжить",this::onClose);
            button(r-125,footer,125,20,"Не сохранять",()->minecraft.setScreen(parent)).color=0xff93364a;
            return;
        }
        button(l,footer,60,20,"Назад",this::onClose);
        if (saved==null) return;
        save=button(r-84,footer,84,20,"Сохранить",()->{
            if (!invalid && dirty()) request(new HubReactorEffects(saved.revision(),layers));
        });
        save.color=0xff2361de;save.active=dirty() && !invalid;
        int left=split+8, span=r-left;
        int nav=span>=220?24:19;
        button(left,top,nav,20,"‹",()->switchTo((index+layers.size()-1)%layers.size())).active=layers.size()>1;
        button(left+span/2-nav,top,nav,20,"›",()->switchTo((index+1)%layers.size())).active=layers.size()>1;
        var plus=button(left+span/2+4,top,(span-12)/4,20,"+ Слой",()->add(Style.STAR));
        plus.color=0xff215b88;plus.active=layers.size()<HubReactorEffects.LIMIT;
        button(r-(span-12)/4,top,(span-12)/4,20,"Удалить",()->{
            layers.remove(index);switchTo(Math.max(0,index-1));
        }).active=!layers.isEmpty();

        button(l,top,(split-l-4)/2,20,solo?"Все слои":"Крупно",()->{
            solo=!solo;zoom=1;rebuildWidgets();
        }).active=!layers.isEmpty();
        world=button(l+(split-l-4)/2+3,top,split-l-(split-l-4)/2-3,20,"В мире",this::preview);
        world.tip("Личный показ на установленной площадке до 112 блоков. Enter — вернуться.");
        world.active=canPreview();

        for (var type:Style.values()) {
            int i=type.ordinal(), columns=i<3?3:2, col=i<3?i:i-3;
            int dx=(span+3)/columns;
            var b=button(left+dx*col,row(i<3?1:2),dx-3,row-4,type.title,()->style(type));
            if (active()!=null && active().style()==type) { b.color=0xff204572;b.mark=0xff000000|type.color; }
        }
        if (layers.isEmpty()) return;
        int dx=(span+3)/3;
        for(int i=0;i<7;i++) {
            int k=i,xx=left+i%3*dx,yy=row(3+i/3);
            int fh=Math.min(19,row-11);
            var input=new EditBox(font,xx+4,yy+11+(fh-9)/2,dx-11,10,Component.literal(KEYS[i]));
            input.setMaxLength(i==6?7:8);
            input.setBordered(false);
            input.setValue(raw[i]);
            input.setFilter(v->k==6?v.matches("#?[0-9a-fA-F]{0,6}"):v.matches("-?[0-9]*[.,]?[0-9]*"));
            input.setResponder(v->changed(k,v));
            input.setTooltipDelay(550);
            input.setTooltip(Tooltip.create(Component.literal(switch (i) {
                case 3 -> "0.25…16 блоков с шагом 0.25";
                case 4 -> "От −3 до 3 с шагом 0.1. Минус меняет направление, 0 останавливает.";
                case 5 -> "0…100 % общего прогресса этапа";
                case 6 -> "Шесть цифр HEX, например 55DDFF";
                default -> "От нижнего угла исходного чертежа с шагом 0.5. Колесо меняет значение, отступ до 16 блоков.";
            })));
            fields.add(addRenderableWidget(input));
        }
        for (int i=0;i<COLORS.length;i++) {
            int color=COLORS[i],sw=(span-dx)/COLORS.length;
            var b=button(left+dx+i*sw,row(5)+10,sw-2,Math.min(20,row-11),"",()->fields.get(6).setValue(hex(color)));
            b.color=0xff000000|color; b.tip("#"+hex(color));
        }
        button(left,row(6)+1,span/2-2,Math.min(21,row-2),"По центру",()->{
            var a=active();var d=saved.site().layout();
            set(new Layer(a.style(),d.width()-1,d.height()-1,d.depth()-1,a.size4(),a.speed(),a.start(),a.color()));
        });
        var aim=button(left+span/2+2,row(6)+1,span-span/2-2,Math.min(21,row-2),"По прицелу",this::aim);
        aim.tip("Ставится у грани блока на площадке. Наведи прицел в режиме «В мире» и нажми Enter.");
        aim.active=saved.mounted();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,LINE);box(g,x+1,y+1,w-2,h-2,0xff081323);
        label(g,"Эффекты   /   "+card.name(),l,y+10,(r-l)*2/3,TEXT);
        label(g,card.project().title,l+(r-l)*2/3+5,y+10,(r-l)/3-5,card.project().tint);
        g.fill(l,y+24,r,y+25,LINE);
        if (waitUntil!=0 || saved==null || discard) {
            label(g,discard?"Выйти без сохранения изменений?":waitUntil!=0?"Ждём ответ хаба…":message,
                    l+6,y+h/2-5,r-l-12,CYAN);
            super.render(g,mx,my,dt);
            return;
        }
        drawPreview(g);
        int left=split+8,span=r-left,dx=(span+3)/3,nav=span>=220?24:19;
        label(g,(layers.isEmpty()?"0":Integer.toString(index+1))+" / "+layers.size(),left+nav+4,top+6,span/2-2*nav-7,CYAN);
        if (layers.isEmpty()) {
            label(g,"Выберите первый эффект",left,row(4),span,TEXT);
            label(g,"Слои появятся при заданном прогрессе.",left,row(4)+16,span,MUTED);
        }
        for (int i=0;i<fields.size();i++) {
            var field=fields.get(i);
            int xx=left+i%3*dx,yy=row(3+i/3),fh=Math.min(19,row-11);
            label(g,KEYS[i],xx+1,yy,dx-4,MUTED);
            box(g,xx,yy+10,dx-3,fh,field.isFocused()?CYAN:LINE);
            box(g,xx+1,yy+11,dx-5,fh-2,DARK);
        }
        String info=invalid?"Проверь поля. Наведи мышь для подсказки.":!message.isEmpty()?message:
                dirty()?"Черновик · виден только тебе":"Тяни модель для поворота · колесо меняет масштаб";
        label(g,info,l+65,footer+6,r-l-154,invalid?0xffffa368:MUTED);
        super.render(g,mx,my,dt);
    }

    private void drawPreview(GuiGraphics g) {
        var sz=saved.site().layout();
        int sw=split-l, sh=stageBottom-stageTop;
        g.fillGradient(l,stageTop,split,stageBottom,0xff060d1d,0xff102544);
        for (int j=1;j<70;j++)
            g.fill(l+j*103%sw,stageTop+j*j*17%sh,l+j*103%sw+1,stageTop+j*j*17%sh+1,0x88557fa9);
        g.enableScissor(l,stageTop,split,stageBottom);
        g.flush();
        var p=g.pose();
        p.pushPose();
        try {
            var target=active();
            boolean focus=solo && target!=null;
            float cx=focus?target.x2()/2f:(sz.width()-1)*.5f,cy=focus?target.y2()/2f:(sz.height()-1)*.5f,
                    cz=focus?target.z2()/2f:(sz.depth()-1)*.5f;
            float radius=.57f*Math.max(sz.width(),Math.max(sz.height(),sz.depth()));
            for (var layer:layers)
                radius=Math.max(radius,layer.radius()+Math.max(Math.abs(layer.y2()/2f-cy),
                        Math.max(Math.abs(layer.x2()/2f-cx),Math.abs(layer.z2()/2f-cz))));
            float size=zoom*.395f*Math.min(sw,sh)/(focus?target.radius():radius);
            p.translate(l+sw*.5,stageTop+sh*.5,125);
            p.scale(size,-size,Math.min(size,90/(focus?target.radius():radius)));
            p.mulPose(Axis.XP.rotation(pitch));
            p.mulPose(Axis.YP.rotation(yaw));
            p.translate(-cx,-cy,-cz);
            var art=new ClientHubReactorEffectModel(p,g.bufferSource().getBuffer(RenderType.debugQuads()));
            if (!focus) {
                for (int cell:saved.cells()) {
                    int u=cell/sz.depth()%sz.width(),v=cell/sz.depth()/sz.width(),z=cell%sz.depth();
                    art.dot(u,v,z,.33f,0x68567da6);
                }
                art.dot(0,0,0,.24f,0xff78eaff);
            }
            for (var layer:layers) {
                if (!layer.visible(phase*100) || focus && layer!=target) continue;
                p.pushPose();
                p.translate(layer.x2()*.5,layer.y2()*.5,layer.z2()*.5);
                art.effect(layer,ClientHubReactorEffects.time(),layer==target?2:1);
                p.popPose();
            }
        } finally {
            p.popPose();g.flush();g.disableScissor();
        }
        int threshold=active()==null?0:active().start();
        String status=layers.isEmpty()?sz.width()+" × "+sz.height()+" × "+sz.depth():
                (phase<threshold?"Появится с "+threshold+"%":active().style().title);
        label(g,status,l+6,stageTop+5,sw-12,phase<threshold?0xffffb858:TEXT);
        label(g,"Прогресс   "+phase+"%",l,stageBottom+4,sw,CYAN);
        int px=l+3+(sw-6)*phase/100,py=stageBottom+18;
        g.fill(l+2,py,split-2,py+3,LINE);
        g.fill(l+2,py,px,py+3,0xff328cff);
        g.fill(px-2,py-2,px+3,py+5,CYAN);
    }

    private boolean stage(double xx,double yy) { return xx>=l && xx<split && yy>=stageTop && yy<stageBottom; }
    private void seek(double mx) { phase=Mth.clamp((int)Math.round(100*(mx-l-3)/(split-l-6)),0,100); }
    @Override public boolean mouseClicked(double mx,double my,int key) {
        if (key==0 && !discard && waitUntil==0 && saved!=null && mx>=l && mx<split && my>=stageTop && my<footer-1) {
            drag=my<stageBottom?1:2;
            if (drag==2) seek(mx);
            return true;
        }
        return super.mouseClicked(mx,my,key);
    }
    @Override public boolean mouseDragged(double mx,double my,int key,double dx,double dy) {
        if (key==0 && drag!=0) {
            if (drag==1) { yaw+=(float)dx*.016f;pitch=Mth.clamp(pitch+(float)dy*.016f,-1.55f,1.55f); }
            else seek(mx);
            return true;
        }
        return super.mouseDragged(mx,my,key,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int key) {
        drag=0;
        return super.mouseReleased(mx,my,key);
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        for (int i=0;i<Math.min(6,fields.size());i++) {
            var input=fields.get(i);
            if (!input.isMouseOver(mx,my) || invalid || delta==0) continue;
            int step=i<3?2:i==3?4:i==4?10:1;
            int min=i<3?-32:i==3?1:i==4?-30:0;
            var shape=saved.site().layout();
            int max=switch (i) {
                case 0 -> 2*shape.width()+30;
                case 1 -> 2*shape.height()+30;
                case 2 -> 2*shape.depth()+30;
                case 3 -> 64;
                case 4 -> 30;
                default -> 100;
            };
            input.setValue(num(Mth.clamp(parse(i,step)+(delta>0?1:-1),min,max),step));
            return true;
        }
        if (stage(mx,my)) {
            zoom=Mth.clamp(zoom*(delta>0?1.12f:.892857f),.3f,6f);
            return true;
        }
        return super.mouseScrolled(mx,my,delta);
    }

    private void label(GuiGraphics g,String text,int xx,int yy,int width,int color) {
        var s=Component.literal(text).withStyle(ClientHubTabFonts.body());
        float k=Math.min(1f,(float)width/Math.max(1,font.width(s)));
        g.pose().pushPose();g.pose().translate(xx,yy+(1-k)*4,230);g.pose().scale(k,k,1);
        g.drawString(font,s,0,0,color,false);g.pose().popPose();
    }
    private Button button(int xx,int yy,int width,int height,String text,Runnable run) {
        return addRenderableWidget(new Button(xx,yy,width,height,text,run));
    }

    private final class Button extends AbstractButton {
        final Runnable action;
        int color=0xff162e50,mark;
        Button(int x,int y,int w,int h,String text,Runnable action) {
            super(x,y,w,h,Component.literal(text));
            this.action=action;
        }
        void tip(String text) { setTooltip(Tooltip.create(Component.literal(text))); }
        @Override public void onPress() {
            if (active && waitUntil==0 && ClientHubReactorEffectEditor.this.children().contains(this)) action.run();
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput o) { defaultButtonNarrationText(o); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            int xx=getX(),yy=getY(),ww=getWidth(),hh=getHeight();
            box(g,xx,yy,ww,hh,active?color:0xff112138);
            if (active && isHoveredOrFocused()) box(g,xx,yy,ww,hh,0x24ffffff);
            if (mark!=0) g.fill(xx+3,yy+hh-3,xx+ww-3,yy+hh-1,mark);
            int len=font.width(getMessage().copy().withStyle(ClientHubTabFonts.body()));
            label(g,getMessage().getString(),xx+Math.max(2,(ww-len)/2),yy+hh/2-4,ww-4,active?TEXT:0xff7792b0);
        }
    }
}
