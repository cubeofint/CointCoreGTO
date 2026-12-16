package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.Profile;
import Crazer.cubeofinterest.cointcoregto.HubResonanceTool;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** Preview only. The hub owns both the tool and the shard balance. */
public final class ClientHubSmithy extends Screen {
    private static final int TEXT=0xffeef5ff, MUTED=0xffa4bad5, CYAN=0xff73e7ff, LILAC=0xffc7adff,
            BORDER=0xff294566, GOLD=0xffffc875, PANEL=0xff101f36;
    private final Connection origin=ClientHub.connection();
    private final UUID run;
    private Profile profile, preview;
    private ItemStack equipped, tool;
    private int x,y,w,h,pad,top,art,high;
    private long waitingUntil, forgedAt;
    private String error="";

    public static void open(UUID run, Profile profile) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || mc.level.dimension()!=Level.OVERWORLD
                || ClientHub.connection()==null) return;
        if (mc.screen instanceof ClientHubSmithy page && page.run.equals(run) && page.connected()) {
            if (page.waitingUntil==0 || profile.forged()) page.refresh(profile);
        } else mc.setScreen(new ClientHubSmithy(run,profile));
    }

    /** A delayed response must not reopen a closed screen or replace a different project. */
    public static void reply(UUID run, Profile profile) {
        if (Minecraft.getInstance().screen instanceof ClientHubSmithy page && page.run.equals(run)
                && page.connected() && !page.profile.forged()) page.refresh(profile);
    }

    private ClientHubSmithy(UUID run, Profile profile) {
        super(Component.literal("Кузница Умбры"));
        this.run=run;
        load(profile);
    }

    private void load(Profile next) {
        profile=next;
        preview=next.forged()?next:new Profile(next.xp(),0,true);
        equipped=HubResonanceTool.stack(profile);
        tool=HubResonanceTool.stack(preview);
    }

    private void refresh(Profile next) {
        if (next.forged() && !profile.forged()) forgedAt=Util.getMillis();
        error=waitingUntil!=0 && !next.forged()?"Ковка не подтверждена. Проверь осколки.":"";
        waitingUntil=0;
        load(next);
        rebuildWidgets();
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean connected() {
        return origin!=null && origin==ClientHub.connection() && origin.isConnected()
                && minecraft.player!=null && minecraft.level!=null && minecraft.level.dimension()==Level.OVERWORLD;
    }

    @Override public void tick() {
        if (!connected()) {
            onClose();
        } else if (waitingUntil!=0 && Util.getMillis()>=waitingUntil) {
            waitingUntil=0;
            error="Нет ответа от хаба. Попробуй ещё раз.";
            rebuildWidgets();
        }
    }

    private void forge() {
        if (waitingUntil!=0 || !connected() || !profile.canForge()) return;
        waitingUntil=Util.getMillis()+10_000;
        error="";
        rebuildWidgets();
        HubResonanceNetwork.forge(run);
    }

    @Override protected void init() {
        w=Math.min(428,width-10);
        h=Math.min(246,height-10);
        x=(width-w)/2;
        y=(height-h)/2;
        pad=w<370 || h<220?8:12;
        top=y+pad+23;
        art=(w-3*pad)*37/100;
        high=y+h-top-2*pad-36;
        int right=x+w-pad;
        if (!profile.forged()) {
            int costWidth=Math.min(157,(w-2*pad)/2);
            button(right-costWidth,costWidth,waitingUntil==0?"Сковать за "+COST+" осколков":"Ковка…",true,this::forge)
                    .active=waitingUntil==0 && profile.canForge();
        }
        button(profile.forged()?right-88:x+pad,88,"Закрыть",false,this::onClose);
    }

    private AbstractButton button(int left,int wide,String name,boolean primary,Runnable action) {
        return addRenderableWidget(new AbstractButton(left,y+h-pad-21,wide,21,Component.literal(name)) {
            @Override public void onPress() { if (active) action.run(); }
            @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
                boolean hover=isHoveredOrFocused();
                box(g,getX(),getY(),getWidth(),getHeight(),!active?0xff15263e
                        :primary?(hover?0xff447fff:0xff2460db):(hover?0xff26466d:0xff182f50));
                label(g,name,getX()+4,getY()+6,getWidth()-8,active?TEXT:MUTED,.5f,primary);
            }
        });
    }

    private void label(GuiGraphics g,String text,int left,int line,int area,int tint,float align,boolean bold) {
        var value=Component.literal(text).withStyle(bold?ClientHubTabFonts.heading():ClientHubTabFonts.body());
        int len=font.width(value);
        float scale=Math.min(1f,(float)area/Math.max(1,len));
        g.pose().pushPose();
        g.pose().translate(left+(area-len*scale)*align,line+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,value,0,0,tint,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,BORDER);
        box(g,x+1,y+1,w-2,h-2,0xff081323);
        int left=x+pad,right=x+w-pad,split=left+art+pad;
        label(g,title.getString(),left,y+pad,w/2-pad,TEXT,0,true);
        label(g,profile.forged()?"Личная кирка":"Учебная кирка",x+w/2,y+pad,w/2-pad-21,MUTED,1,false);
        g.renderItem(equipped,right-16,y+pad-4);
        g.fill(left,top-8,right,top-7,BORDER);
        preview(g,left);
        if (profile.forged()) levels(g,split,right-split);
        else shards(g,split,right-split);
        String hint=error.isEmpty()?(profile.forged()
                ?"Камертон выдаётся при входе в Умбру до конца проекта."
                :"Каждый кристалл даёт 1 ед. опыта. При ковке опыт сохранится."):error;
        label(g,hint,left,top+high+pad-2,right-left,error.isEmpty()?MUTED:GOLD,0,false);
        if (profile.forged()) {
            int next=profile.nextXp();
            label(g,next<0?"Максимальный уровень":"До следующего уровня · "+(next-profile.xp())+" ед. опыта",
                    left,y+h-pad-15,right-left-96,CYAN,0,true);
        }
        super.render(g,mx,my,dt);
    }

    private void preview(GuiGraphics g,int left) {
        long now=Util.getMillis();
        float t=now%60_000/1000f;
        float glow=forgedAt==0?0:Math.max(0,1-(now-forgedAt)/1300f);
        box(g,left,top,art,high,glow>0?CYAN:BORDER);
        g.fillGradient(left+1,top+1,left+art-1,top+high-1,0xff142b48,0xff241b42);
        int cx=left+art/2,cy=top+high/2,rad=Math.min(art/2-9,high/2-18);
        for (int i=0;i<48;i++) {
            double a=i*Math.PI/24+t*Math.PI/15;
            double r=rad*(1+glow*.1);
            int sx=cx+(int)Math.round(Math.cos(a)*r),sy=cy+(int)Math.round(Math.sin(a)*r);
            int n=i%8==0?2:1;
            g.fill(sx,sy,sx+n,sy+n,n==2?(glow>0?GOLD:LILAC):0xff536494);
        }
        var pose=g.pose();
        pose.pushPose();
        pose.translate(cx,cy+Math.sin(t*Math.PI)*1.5,0);
        pose.mulPose(Axis.ZP.rotationDegrees((float)Math.sin(t*Math.PI/2)*3f));
        float scale=rad/9f;
        pose.scale(scale,scale,1);
        g.renderItem(tool,-8,-8);
        pose.popPose();
        label(g,glow>0?"Кирка готова":"Камертон",left+3,top+7,art-6,glow>0?GOLD:TEXT,.5f,true);
        label(g,"Ур. "+preview.level()+"  ·  +"+preview.bonus()+"% к добыче",left+4,top+high-15,art-8,CYAN,.5f,true);
    }

    private void shards(GuiGraphics g,int l,int width) {
        int u=(high-13)/6;
        label(g,"Осколки Умбры",l,top+2,width-43,TEXT,0,true);
        label(g,profile.shards()+" / "+COST,l,top+2,width,CYAN,1,true);
        for (int i=0;i<COST;i++) {
            int a=l+i*(width+3)/COST,b=l+(i+1)*(width+3)/COST-3;
            boolean lit=i<profile.shards();
            box(g,a,top+u,b-a,u-2,lit?0xff3f4978:PANEL);
            int cx=(a+b)/2,cy=top+u+(u-2)/2;
            for (int k=-4;k<=4;k++) {
                int span=4-Math.abs(k);
                g.fill(cx-span,cy+k,cx+1,cy+k+1,lit?CYAN:0xff38506c);
                g.fill(cx+1,cy+k,cx+span+1,cy+k+1,lit?LILAC:BORDER);
            }
        }
        label(g,"За серию · до 3 осколков",l,top+2*u+3,width,LILAC,0,true);
        String[] rows={"От "+REQUIRED+" попаданий из "+NOTES,"Все "+NOTES+" попаданий","От 3 идеальных ударов"};
        for (int i=0;i<rows.length;i++) {
            int line=top+(3+i)*u+1;
            label(g,rows[i],l,line,width-25,TEXT,0,false);
            label(g,"+1",l,line,width,CYAN,1,true);
        }
        g.fill(l,top+6*u-4,l+width,top+6*u-3,BORDER);
        label(g,"Опыт кирки",l,top+6*u+2,width-60,MUTED,0,false);
        label(g,""+profile.xp(),l+width-60,top+6*u+2,60,GOLD,1,true);
    }

    private void levels(GuiGraphics g,int l,int width) {
        int next=profile.nextXp(),prev=LEVELS.get(profile.level()-1);
        label(g,"Опыт кирки",l,top+2,width-74,TEXT,0,true);
        label(g,""+profile.xp()+(next<0?"":" / "+next),l+width-72,top+2,72,GOLD,1,true);
        g.fill(l,top+16,l+width,top+20,BORDER);
        int fill=next<0?width:width*(profile.xp()-prev)/(next-prev);
        if (fill>0) g.fillGradient(l,top+16,l+fill,top+20,CYAN,LILAC);
        int row=(high-40)/LEVELS.size();
        for (int i=0;i<=LEVELS.size();i++) {
            boolean current=i==profile.level();
            int line=i==0?top+26:top+40+(i-1)*row+(row-9)/2;
            int color=current?CYAN:i==0 || i>profile.level()?MUTED:TEXT;
            if (current) box(g,l,top+40+(i-1)*row,width,row,0xff153754);
            label(g,i==0?"Уровень":""+i,l+4,line,width/3-4,color,0,current);
            label(g,i==0?"Опыт":""+LEVELS.get(i-1),l+width/3,line,width/3,color,.5f,current);
            label(g,i==0?"Добыча":"+"+new Profile(LEVELS.get(i-1),0,true).bonus()+"%",
                    l+width*2/3,line,width/3-4,color,1,current);
        }
    }
}
