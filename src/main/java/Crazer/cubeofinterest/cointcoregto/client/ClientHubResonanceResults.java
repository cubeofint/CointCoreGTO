package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceSession.Results;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Read-only debrief. Never interrupt a dimension load, the smithy or another screen. */
@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ClientHubResonanceResults extends Screen {
    private static final int TEXT=0xffedf6ff, MUTED=0xff99b3ce, CYAN=0xff69e5ff,
            GOLD=0xffffc472, LILAC=0xffc7a6ff, LINE=0xff253d5b;
    private static final int W=404,H=234;
    private static Results queued;
    private static long deadline;
    private static Connection source;
    private final Connection origin=ClientHub.connection();
    private final long start=Util.getMillis();
    private final Results data;
    private float scale;
    private int x,y;

    public static void queue(Results result) {
        queued=result;
        deadline=Util.getMillis()+6000;
        source=ClientHub.connection();
    }

    @SubscribeEvent public static void afterTransfer(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || queued==null) return;
        var mc=Minecraft.getInstance();
        long now=Util.getMillis();
        var scene=ClientHubUmbraEvent.current(now);
        boolean wave=scene!=null && scene.kind()==Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.TRANSFER;
        if (source!=ClientHub.connection() || source==null || !source.isConnected() || now>deadline) {
            queued=null;
            source=null;
        } else if (wave && ClientHubUmbraEvent.age(now)<5500) {
            deadline=now+6000;
        } else if (mc.level!=null && mc.level.dimension()==Level.OVERWORLD && mc.player!=null && mc.player.isAlive()
                && mc.screen==null) {
            var result=queued;
            queued=null;
            source=null;
            mc.setScreen(new ClientHubResonanceResults(result));
        }
    }

    private ClientHubResonanceResults(Results data) {
        super(Component.literal(data.ended()?"Резонанс завершён":"Итоги выхода в Умбру"));
        this.data=data;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (origin!=ClientHub.connection() || minecraft.level==null || minecraft.level.dimension()!=Level.OVERWORLD)
            onClose();
    }

    @Override protected void init() {
        scale=Math.min(1,Math.min(width*.91f/W,height*.89f/H));
        x=Math.round((width-W*scale)/2);
        y=Math.round((height-H*scale)/2);
        addRenderableWidget(new AbstractButton(x+Math.round(296*scale),y+Math.round(202*scale),
                Math.round(96*scale),Math.round(22*scale),Component.literal("Закрыть")) {
            @Override public void onPress() { ClientHubResonanceResults.this.onClose(); }
            @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
                box(g,getX(),getY(),getWidth(),getHeight(),isHoveredOrFocused()?0xff4479f0:0xff265ccc);
                text(g,"Закрыть",getX()+getWidth()/2,getY()+getHeight()/2,scale,TEXT,true);
            }
        });
    }

    private void text(GuiGraphics g,String line,int px,int py,float size,int color,boolean center) {
        var label=Component.literal(line).withStyle(size>=1.1f?ClientHubTabFonts.heading():ClientHubTabFonts.body());
        var pose=g.pose();
        pose.pushPose();
        pose.translate(px-(center?font.width(label)*size/2:0),py-4*size,0);
        pose.scale(size,size,1);
        g.drawString(font,label,0,0,color,false);
        pose.popPose();
    }

    private void card(GuiGraphics g,int left,int top,String name,String value,int color) {
        box(g,left,top,123,39,0xff102039);
        g.fill(left+1,top+9,left+3,top+30,color);
        text(g,name,left+10,top+10,1,MUTED,false);
        text(g,value,left+10,top+26,1.35f,color,false);
    }

    private void orbit(GuiGraphics g,float t,boolean front) {
        for(int i=0;i<100;i++) {
            double a=t*1.25+i*.062832;
            double z=Math.sin(a);
            if ((z>0)!=front) continue;
            int dx=(int)Math.round(46*Math.cos(a));
            int dy=(int)Math.round(9*z-dx*.21);
            int size=i%25==0?2:1;
            g.fill(dx-size,dy-size,dx+size,dy+size,i%25==0?GOLD:front?0xb771e3ff:0x575389eb);
        }
    }

    private void crystal(GuiGraphics g,float t) {
        var pose=g.pose();
        pose.pushPose();
        pose.translate(75,117+Math.sin(t*2)*2,0);
        for (int i=0;i<30;i++) {
            int dx=(int)(53*Math.sin(i*17.73)),dy=Math.floorMod((int)(i*13-t*5),60)-30;
            g.fill(dx,dy,dx+1,dy+1,0x765996d0);
        }
        orbit(g,t,false);
        // Five rotating facets, with a second, brighter set along the crown.
        for(int i=0;i<5;i++) {
            double a=t*1.25+i*2*Math.PI/5;
            int l=(int)Math.round(19*Math.sin(a)),r=(int)Math.round(19*Math.sin(a+2*Math.PI/5));
            if (r<=l) continue;
            float f=(float)(.5+.5*Math.sin(a+.3));
            int face=0xff000000|((int)(66+86*f)<<16)|((int)(52+74*f)<<8)|(int)(164+91*f);
            int crown=0xff0000ff|((int)(98+136*f)<<16)|((int)(166+87*f)<<8);
            for(int j=0;j<16;j++) {
                int x0=Math.round(l*(j+1)/16f),x1=Math.round(r*(j+1)/16f);
                g.fill(x0,-30+j,x1,-29+j,crown);
                g.fill(x0,29-j,x1,30-j,face);
            }
            g.fill(l,-14,r,14,face);
            g.fill(l,-14,l+1,14,0xffbbd0ff);
        }
        orbit(g,t,true);
        pose.popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y,0);
        pose.scale(scale,scale,1);
        float t=(Util.getMillis()-start)*.001f;
        float reveal=1-(float)Math.pow(Math.max(0,1-t/.85f),3);
        box(g,0,0,W,H,0xff325075);
        box(g,1,1,W-2,H-2,0xfa071222);
        g.fill(3,0,105,2,LILAC);
        g.fill(W-105,H-2,W-3,H,CYAN);
        text(g,title.getString(),12,17,1.35f,TEXT,false);
        text(g,data.trial()?"Тест · Без зачёта":data.ended()?"Сеанс закрыт":"Сеанс идёт",335,17,1,data.trial()?GOLD:CYAN,true);
        card(g,12,32,"Участники",""+data.participants(),CYAN);
        card(g,141,32,"Кристаллы",""+data.total(),LILAC);
        card(g,270,32,"Сверхрезонансы",""+data.bursts(),GOLD);
        box(g,12,77,125,116,0xff0f1d38);
        crystal(g,t);
        text(g,"Твой вклад",75,161,1,MUTED,true);
        text(g,""+Math.round(data.crystals()*reveal),75,178,1.55f,LILAC,true);
        text(g,"Точность",148,87,1.15f,TEXT,false);
        int n=data.attempts();
        String percent=n==0?"—":String.format(java.util.Locale.ROOT,"%.1f%%",data.hits()*100.0/n).replace('.',',');
        text(g,percent,357,87,1.25f,CYAN,true);
        int right=148+Math.round(244*reveal);
        g.fill(148,100,392,106,LINE);
        if(n>0) {
            g.fill(148,100,Math.min(right,148+244*data.hits()/n),106,CYAN);
            g.fill(148,100,Math.min(right,148+244*data.perfect()/n),106,GOLD);
        }
        text(g,"Идеально  "+data.perfect(),148,116,1,GOLD,false);
        text(g,"Попадания  "+data.hits()+" / "+n,271,116,1,CYAN,false);
        g.fill(148,129,392,130,LINE);
        text(g,"Лучшая серия",148,143,1,MUTED,false);
        text(g,""+data.best(),148,160,1.5f,TEXT,false);
        text(g,"Место",247,143,1,MUTED,false);
        text(g,data.rank()==0?"—":"#"+data.rank(),247,160,1.5f,GOLD,false);
        text(g,"Опыт",326,143,1,MUTED,false);
        text(g,"+"+data.xp(),326,160,1.5f,LILAC,false);
        text(g,"Искры Шва  "+data.spheres(),148,184,1,CYAN,false);
        g.fill(12,197,392,198,LINE);
        text(g,data.trial()?"Тестовая добыча не идёт в реактор":data.ended()?"Станция «Горизонт»  /  Аврора":"Место может измениться до закрытия врат",
                13,213,.96f,MUTED,false);
        pose.popPose();
        super.render(g,mx,my,dt);
    }
}
