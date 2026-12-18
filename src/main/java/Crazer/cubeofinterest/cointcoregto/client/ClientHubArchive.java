package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchivePage;
import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import java.util.BitSet;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import static Crazer.cubeofinterest.cointcoregto.HubArchivePage.RECORDS;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubArchiveBook.hall;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.Target;
import static java.lang.Math.*;

/** Public orientation records. Reading a record never advances a quest or reveals a locked log. */
public final class ClientHubArchive extends Screen {
    private static final int W=532,H=284, ICE=0xff62e7ff, AMBER=0xffffbd6c, VIOLET=0xffc7a2ff,
            WHITE=0xffeff7ff, MUTED=0xff9cb6cf, MINT=0xff69edbf;
    private static final int X=14,Y=72, ART_W=200, ART_H=126, TEXT_X=231,TEXT_W=285;
    private static final int[] COLORS={MINT,AMBER,ICE,ICE,VIOLET};
    private static final int LAST=RECORDS.size()-1;
    private final long opened=Util.getMillis();
    private final ClientLogisticsReactor preview=new ClientLogisticsReactor();
    private final BitSet blueprint=new BitSet();
    private static final int[] NO_DRONES={};
    private final ClientHubSilhouette[] models=new ClientHubSilhouette[2];
    private int page;
    private Button[] actions=buttons();
    private float scale,left,top;

    public ClientHubArchive() { super(Component.literal("Архив станции")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { preview.close(); }
    @Override protected void init() {
        scale=min(1.16f,min(width*.87f/W,height*.84f/H));
        left=(width-W*scale)/2;
        top=(height-H*scale)/2;
    }

    private String text(Field key) {
        var entry=RECORDS.get(page);
        return entry.text(ClientHubArchiveBook.page(entry),key);
    }

    private void label(GuiGraphics g,String value,int x,int y,int w,float size,int color,boolean center) {
        var text=Component.literal(value).withStyle(size>1 ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int length=font.width(text);
        float s=min(size,(float)w/max(1,length));
        var p=g.pose();
        p.pushPose();
        p.translate(x+(center?(w-length*s)/2:0),y-4*s,0);
        p.scale(s,s,1);
        g.drawString(font,text,0,0,color,false);
        p.popPose();
    }

    private void paragraphs(GuiGraphics g,HubArchivePage entry) {
        var a=font.split(Component.literal(text(Field.FIRST)).withStyle(ClientHubTabFonts.body()),TEXT_W);
        var b=font.split(Component.literal(text(entry.second(ClientHubGuide.progress()))).withStyle(ClientHubTabFonts.body()),TEXT_W);
        float s=min(1f,108f/((a.size()+b.size())*11));
        var p=g.pose();
        p.pushPose();
        p.translate(TEXT_X,116,0);
        p.scale(s,s,1);
        int y=0;
        for (var line:a) { g.drawString(font,line,0,y,WHITE,false); y+=11; }
        y+=9;
        for (var line:b) { g.drawString(font,line,0,y,0xffbbd0e7,false); y+=11; }
        p.popPose();
    }

    private void station(GuiGraphics g,float t) {
        boolean echo=page==1;
        if (models[page]==null) models[page]=new ClientHubSilhouette(
                echo?ClientHubSilhouette.Shape.ECHO:ClientHubSilhouette.Shape.HORIZON);
        ClientLogisticsAtlas.sky(g,X,Y,ART_W,ART_H);
        g.flush();
        var plane=new Matrix4f(g.pose().last().pose()).translate(X+ART_W/2f,Y+ART_H/2f,250);
        ClientHubBoard.panel(plane,new ClientHubPanel() {
            @Override public void glass(ClientHubHorizonArt.Canvas c) {
                models[page].draw(c,0,0,68,580,.5+t*.12,.51,9,1,echo,t);
                if (echo) {
                    for (int i=-60;i<62;i+=4) c.quad(-99,i,99,i,99,i+1,-99,i+1,0x38202045);
                    float v=(t*29)%120-60;
                    c.quad(-99,v,99,v,99,v+2,-99,v+2,0x61ffb579);
                }
            }
            @Override public void ink(ClientHubHorizonArt.Canvas c) {}
        });
    }

    private void illustration(GuiGraphics g,long ms) {
        float t=ms*.001f;
        switch(page) {
            case 0,1 -> station(g,t);
            case 2 -> {
                // GuiGraphics scissors in 1.20.1 use screen coordinates, not the current pose.
                g.pose().popPose();
                preview.draw(g,round(left+X*scale),round(top+Y*scale),round(ART_W*scale),round(ART_H*scale),
                        HubReactorAurora.preview(),blueprint,NO_DRONES,(float)(-32*cos(t*.27)),15,1.08f,ms,false);
                begin(g);
            }
            case 3 -> {
                float flight=(ms%5800)/5800f;
                ClientLogisticsMap.draw(g,X,Y,ART_W,ART_H,ms,flight,(flight+.42f)%1,-1);
                label(g,"NORMAL",X+3,Y+101,59,.84f,ICE,true);
                label(g,"EXPERT",X+138,Y+101,59,.84f,AMBER,true);
            }
            case 4 -> {
                g.fill(X,Y,X+ART_W,Y+ART_H,0xff0a162c);
                ClientHubReactorAtlas.scene(g,HubReactorChain.GATE,X,Y,ART_W,ART_H,10000,10000,t,1);
            }
        }
        for (int dx:new int[]{0,1}) for (int dy:new int[]{0,1}) {
            int x=X+dx*(ART_W-1),y=Y+dy*(ART_H-1);
            g.fill(x-10*dx,y,x+11-10*dx,y+1,COLORS[page]);
            g.fill(x,y-10*dy,x+1,y+11-10*dy,COLORS[page]);
        }
        g.fill(X,Y+ART_H,X+ART_W,231,0xff10263d);
        if (page==0 && minecraft.player!=null) {
            PlayerFaceRenderer.draw(g,minecraft.player.getSkinTextureLocation(),X+6,203,22);
            label(g,minecraft.player.getGameProfile().getName(),X+36,209,155,1.05f,WHITE,false);
            label(g,text(Field.CAPTION),X+36,222,155,.85f,COLORS[page],false);
        } else label(g,text(Field.CAPTION),X+6,215,ART_W-12,.92f,COLORS[page],true);
    }

    private void begin(GuiGraphics g) {
        g.pose().pushPose();
        g.pose().translate(left,top,0);
        g.pose().scale(scale,scale,1);
    }

    private record Button(int x,int y,int w,int h,String text,int color,Runnable click) {
        boolean hit(double u,double v) { return u>=x && u<x+w && v>=y && v<y+h; }
    }
    private final Button[] editButtons={
        new Button(203,7,82,22,"Изменить",MINT,()->edit(RECORDS.get(page))),
        new Button(290,7,65,22,"Стойка",MINT,()->edit(HubArchivePage.HALL))
    };
    private void edit(HubArchivePage record) {
        minecraft.setScreen(new ClientHubArchiveEditor(this,record));
    }

    private Button[] buttons() {
        return new Button[]{
            new Button(492,7,26,22,"×",WHITE,this::onClose),
            new Button(14,246,85,25,page==0?"Закрыть":"Назад",WHITE,()->{if(page==0) onClose(); else turn(page-1);}),
            new Button(382,246,136,25,page==LAST?"Бортовой журнал":"Далее  ›",COLORS[page],this::next),
            page==1?route(154,174,"К чёрному ящику",VIOLET,Target.HELIOS):
            page==2?route(154,174,"К реактору",ICE,Target.REACTOR):
            page>=3?route(110,125,"К лифту Normal",ICE,Target.NORMAL):null,
            page>=3?route(244,127,"К лифту Expert",AMBER,Target.EXPERT):null
        };
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        var entry=RECORDS.get(page);
        double u=(mx-left)/scale,v=(my-top)/scale;
        g.fill(0,0,width,height,0x83020a14);
        begin(g);
        g.fill(-1,-1,W+1,H+1,0xff355171);
        g.fill(0,0,W,H,0xff06101f);
        g.fillGradient(0,0,W,36,0xff122b44,0xff0b1c31);
        g.fill(0,0,82,2,COLORS[page]);
        label(g,hall(Field.HEADER),14,18,183,1.66f,WHITE,false);
        if (ClientHubArchiveBook.editable()) {
            for (var b:editButtons) {
                g.fill(b.x,b.y,b.x+b.w,b.y+b.h,b.hit(u,v)?0xff31536b:0xff173749);
                label(g,b.text,b.x+3,18,b.w-6,.98f,MINT,true);
            }
        }
        label(g,hall(Field.STATION)+"    /    0"+(page+1)+"   из   0"+RECORDS.size(),360,18,126,.94f,MUTED,true);
        for (int i=0;i<RECORDS.size();i++) {
            int x=14+101*i;
            boolean selected=page==i;
            g.fill(x,39,x+100,62,selected?0xff1a364f:tab(u,v)==i?0xff15283e:0xff0e1e33);
            if (selected) g.fill(x,61,x+100,63,COLORS[page]);
            var record=RECORDS.get(i);
            label(g,record.text(ClientHubArchiveBook.page(record),Field.TAB),x+4,51,92,1,selected?COLORS[page]:0xffb5cbe4,true);
        }
        illustration(g,Util.getMillis()-opened);
        label(g,text(Field.SOURCE),TEXT_X,78,TEXT_W,.93f,COLORS[page],false);
        label(g,text(Field.TITLE),TEXT_X,99,TEXT_W,1.52f,WHITE,false);
        paragraphs(g,entry);
        g.fill(14,238,518,239,0xff213955);
        for (int i=0;i<actions.length;i++) {
            var b=actions[i];
            if (b==null) continue;
            boolean hot=b.hit(u,v);
            g.fill(b.x,b.y,b.x+b.w,b.y+b.h,hot?b.color:i==2?0xff23435e:0xff132941);
            if (i==2) g.fill(b.x,b.y,b.x+2,b.y+b.h,b.color);
            label(g,b.text,b.x+4,b.y+b.h/2,b.w-8,i==0?1.36f:.98f,hot?0xff05111e:b.color,true);
        }
        if (page==0) label(g,hall(Field.HINT),110,258,261,.9f,MUTED,true);
        g.pose().popPose();
    }

    private Button route(int x,int w,String text,int color,Target target) {
        return new Button(x,246,w,25,text,color,()->ClientHubNavigation.start(target));
    }
    private int tab(double u,double v) {
        if (v<39 || v>=63 || u<14 || u>=518) return -1;
        return (int)((u-14)/101);
    }
    private void turn(int index) {
        if (index==page || index<0 || index>LAST) return;
        page=index;
        actions=buttons();
        if (minecraft.player!=null) minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(),.25f,1.25f);
    }
    private void next() {
        if (page==LAST) minecraft.setScreen(new ClientHubGuide(this));
        else turn(page+1);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button!=0) return super.mouseClicked(x,y,button);
        double u=(x-left)/scale,v=(y-top)/scale;
        if (ClientHubArchiveBook.editable())
            for (var b:editButtons) if (b.hit(u,v)) { b.click.run(); return true; }
        int index=tab(u,v);
        if (index>=0) { turn(index); return true; }
        for (var b:actions) if (b!=null && b.hit(u,v)) { b.click.run(); return true; }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if (delta==0) return false;
        turn(page+(delta>0?-1:1));
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        switch(key) {
            case GLFW.GLFW_KEY_LEFT -> turn(page-1);
            case GLFW.GLFW_KEY_RIGHT -> turn(page+1);
            case GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER -> next();
            default -> { return super.keyPressed(key,scan,mods); }
        }
        return true;
    }
}
