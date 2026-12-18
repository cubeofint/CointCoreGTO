package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubOrbitLift.Guide;

/** Inspecting a planet never selects a server remotely. Boarding still requires standing on its pad. */
final class ClientHubLiftGuide extends Screen {
    private final Connection origin;
    private final ClientHubDestination route;
    private List<FormattedCharSequence> description, path;
    private float textScale;
    private int left, right, top, bottom, column;
    private Button close, depart;
    private boolean boarding;

    ClientHubLiftGuide(Connection origin, ClientHubDestination route) {
        super(Component.literal(route.contour + " (" + route.pad.title + ")"));
        this.origin = origin;
        this.route = route;
    }

    private static Component body(String text) {
        return Component.literal(text).withStyle(ClientHubTabFonts.body());
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean inside() {
        var p = minecraft.player;
        return p != null && route.pad.inside(p.getX(),p.getY(),p.getZ());
    }

    static float fitText(int lines,int panelHeight) {
        return Math.min(1f, Math.max(1,panelHeight-132)/(12f*Math.max(1,lines)));
    }

    @Override protected void init() {
        int w = Math.min(442,width-16);
        left = (width-w)/2;
        right = left+w;
        column = left+(w>=385 ? 160 : 106);
        int limit = right-column-16;
        description = font.split(body(route.description),limit);
        path = font.split(body(route.path),limit);
        int lines = description.size()+path.size();
        int h = Math.min(height-16, Math.max(202,132+lines*12));
        // Wrap again as we shrink, so longer translations still use the full column.
        textScale = 1;
        while (textScale>fitText(lines,h)) {
            textScale = Math.max(textScale-.05f,fitText(lines,h));
            int wrap = Math.max(1,(int)(limit/textScale));
            description = font.split(body(route.description),wrap);
            path = font.split(body(route.path),wrap);
            lines = description.size()+path.size();
        }
        top = (height-h)/2;
        bottom = top+h;
        close = action("Закрыть",right-107,false);
        depart = action("Начать рейс",right-107,true);
        refreshButtons();
    }

    private Button action(String text, int x, boolean launch) {
        return addRenderableWidget(new Button(x,bottom-34,95,23,body(text),b -> {
            boarding = launch && inside();
            onClose();
        },narration -> narration.get()) {
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
                int x = getX(), y = getY();
                boolean primary = launch || !depart.visible;
                int fill = primary ? (isHoveredOrFocused()?route.light:route.accent)
                        : isHoveredOrFocused()?0xff324963:0xff1a2e47;
                g.fill(x,y,x+getWidth(),y+getHeight(),fill);
                var label = getMessage();
                g.drawString(font,label,x+(getWidth()-font.width(label))/2,y+7,primary?0xff071322:0xffe6f4ff,false);
            }
        });
    }

    private void refreshButtons() {
        boolean onPad = inside();
        depart.visible = onPad;
        close.setX(right-(onPad?208:107));
        close.setMessage(body(onPad?"Остаться":"Закрыть"));
    }

    @Override public void tick() {
        var p = minecraft.player;
        if (p==null || !p.isAlive() || p.isSpectator() || p.isPassenger() || origin!=ClientHub.connection()
                || !HubOrbitLift.station(minecraft.level) || !route.pad.nearby(p.getEyePosition())
                || !route.pad.installed(minecraft.level)) {
            onClose();
            return;
        }
        if (inside()!=depart.visible) refreshButtons();
    }

    @Override public void removed() {
        if (origin==ClientHub.connection()) {
            HubNetwork.guide(origin,route.pad,boarding ? Guide.BOARD : Guide.STAY);
        }
        super.removed();
    }

    private void heading(GuiGraphics g,String value,int x,int y,int limit,float scale,int color,boolean center) {
        var label = Component.literal(value).withStyle(ClientHubTabFonts.heading());
        int pixels = font.width(label);
        float size = Math.min(scale,limit/(float)Math.max(1,pixels));
        g.pose().pushPose();
        g.pose().translate(x+(center?(limit-pixels*size)*.5f:0),y,0);
        g.pose().scale(size,size,1);
        g.drawString(font,label,0,0,color,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);
        g.fill(left-1,top-1,right+1,bottom+1,0xff344964);
        g.fill(left,top,right,bottom,0xff081321);
        g.fill(left,top,left+3,top+30,route.accent);
        g.drawString(font,body("Горизонт   /   Орбитальный лифт"),left+13,top+11,0xffc7dbef,false);
        g.fill(left,top+30,right,top+31,0xff233951);
        g.fill(left,bottom-45,right,bottom-44,0xff233951);
        int skyWidth = column-left-14, skyHeight = bottom-top-76;
        g.flush();
        ClientLogisticsAtlas.sky(g,left,top+31,skyWidth,skyHeight);
        g.flush();
        // Reuse the cabin's rotating globe, terrain, atmosphere and rings. Keep the sphere round on small windows.
        boolean expert = route == ClientHubDestination.DEEP;
        float radius = Math.min(skyWidth/(expert?4.6f:3.1f),(skyHeight-35)*.38f);
        float time = (minecraft.level.getGameTime()%72000 + partial)/20f;
        g.pose().pushPose();
        try {
            g.pose().translate(left+skyWidth*.5f,top+31+(skyHeight-21)*.5f,90);
            g.pose().scale(radius,-radius,radius);
            ClientHubLiftPlanet.draw(g.pose(),expert,time,0,0,0,0,0,12);
        } finally { g.pose().popPose(); }
        heading(g,route.name,left+4,bottom-68,skyWidth-8,1.42f,route.accent,true);
        heading(g,route.contour,column,top+45,right-column-12,1.62f,route.light,false);
        g.pose().pushPose();
        g.pose().translate(column,top+70,0);
        g.pose().scale(textScale,textScale,1);
        int y = 0;
        for (var line : description) {
            g.drawString(font,line,0,y,0xffe0ecfc,false);
            y += 12;
        }
        y += 6;
        for (var line : path) {
            g.drawString(font,line,0,y,route.light,false);
            y += 12;
        }
        g.pose().popPose();
        int room = close.getX()-left-20;
        String tip = depart.visible ? "Отправление на паузе" : "Для рейса встаньте в световой круг";
        if (font.width(body(tip))>room) tip = depart.visible ? "Пауза" : "Войдите в круг";
        if (font.width(body(tip))<=room) g.drawString(font,body(tip),left+11,bottom-27,route.light,false);
        super.render(g,mx,my,partial);
    }
}
