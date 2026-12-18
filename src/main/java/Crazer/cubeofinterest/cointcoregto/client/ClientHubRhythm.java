package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat;
import Crazer.cubeofinterest.cointcoregto.HubResonanceTool;
import Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;

@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ClientHubRhythm {
    private static final int SKY=0xff87ecff,PURPLE=0xffc7afff,GOLD=0xffffc875,TEXT=0xffedf5ff;
    private static Connection origin;
    private static Beat beat;
    private static int sounded;
    private static long start;
    private static boolean pressed;

    public static void receive(Beat update) {
        if (beat==null || beat.serial()!=update.serial()) {
            start=Util.getMillis();
            sounded=0;
        }
        origin=ClientHub.connection();
        beat=update;
    }
    private static void clear() { beat=null;origin=null;pressed=false; }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (event.getConnection()==null || event.getConnection()==origin) clear();
    }
    static Beat current() {
        var mc=Minecraft.getInstance();
        return origin!=null && origin==ClientHub.connection() && mc.level!=null &&
                mc.level.dimension()==UmbraTransit.UMBRA ? beat:null;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || beat==null) return;
        var mc=Minecraft.getInstance();
        if (current()==null || mc.player==null) { clear();return; }
        if (!mc.options.keyAttack.isDown()) pressed=false;
        if (beat.pattern()<0 || sounded>=NOTES) return;
        long age=Util.getMillis()-start;
        while (sounded<NOTES && age>=beat.at(sounded)) {
            if (age-beat.at(sounded)<180 && (beat.notes().isEmpty() || !ClientHubMusic.audible() || ClientHubUmbraEvent.heart(Util.getMillis())))
                mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.82f,.86f+.12f*sounded);
            sounded++;
        }
    }

    private static boolean holding() {
        var p=Minecraft.getInstance().player;
        return current()!=null && p!=null && p.getMainHandItem().getItem() instanceof HubResonanceTool;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void press(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || !holding()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        var mc=Minecraft.getInstance();
        if (pressed || mc.screen!=null || beat.pattern()==Beat.SAVING) return;
        pressed=true;
        if (beat.pattern()==Beat.IDLE && !aimed(mc,beat.target())) return;
        mc.player.swing(InteractionHand.MAIN_HAND);
        HubResonanceNetwork.strike(beat.serial());
    }
    private static boolean aimed(Minecraft mc,BlockPos target) {
        return mc.player.pick(5,1,false) instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && (hit.getBlockPos().equals(target) || Beat.VEINS.contains(hit.getBlockPos())
                && (ClientHubResonance.boosted(Util.getMillis())>0 || ClientHubUmbraEvent.other(hit.getBlockPos(),Util.getMillis())));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void drag(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getLevel().isClientSide() && holding()) e.setCanceled(true);
    }

    static float flash(long now) {
        if (current()==null || beat.pattern()<0) return 0;
        float value=0;
        for (int i=0;i<NOTES;i++)
            value=Math.max(value,1-Math.abs(now-start-beat.at(i))/260f);
        return value;
    }
    private static void label(GuiGraphics g,String line,int y,int tint) {
        var font=Minecraft.getInstance().font;
        var text=Component.literal(line).withStyle(ClientHubTabFonts.body());
        float size=Math.min(1f,254f/Math.max(1,font.width(text)));
        var pose=g.pose();
        pose.pushPose();
        pose.translate(0,y+(1-size)*4,0);
        pose.scale(size,size,1);
        g.drawCenteredString(font,text,0,0,tint);
        pose.popPose();
    }

    private static void direction(GuiGraphics g,double angle,int tint) {
        var pose=g.pose();
        pose.pushPose();
        pose.translate(-108,14,0);
        pose.mulPose(Axis.ZP.rotation((float)angle));
        for (int i=0;i<7;i++) g.fill(-i,i-7,i+1,i-6,tint);
        g.fill(-1,0,2,6,tint);
        pose.popPose();
    }
    static int bottom(int height,boolean survival) { return height-(survival || height>=290?76:35); }
    static float scale(int width,int height,boolean survival) {
        int room=ClientHubResonance.sideHud()?Math.max(164,width-216):width-12;
        return Math.max(0,Math.min(1f,Math.min(room/272f,(bottom(height,survival)-height/2f-6)/48f)));
    }

    private static void spark(GuiGraphics g,int x,int side,int tint,long now) {
        for(int i=1;i<=5;i++) {
            int tail=x+side*(4+i*3);
            int y=23+(int)Math.round(Math.sin(now*.022+i*2.7)*i*.67);
            if(Math.abs(tail)<=116) g.fill(tail-1,y-1,tail+1,y+1,(208-i*30)<<24 | tint&0xffffff);
        }
        g.fill(x-6,20,x+7,27,0x45886fff);
        g.fill(x-3,17,x+4,30,0x6570ceff);
        for(int dy=-4;dy<=4;dy++) {
            int r=4-Math.abs(dy);
            g.fill(x-r,23+dy,x+r+1,24+dy,tint);
        }
        g.fill(x-6,23,x+7,24,0xfffcfaff);
        g.fill(x,17,x+1,30,0xfffcfaff);
    }

    static void render(GuiGraphics g,long now) {
        var b=current();
        if (b==null) return;
        var mc=Minecraft.getInstance();
        var pose=g.pose();
        pose.pushPose();
        try {
            boolean survival=mc.gameMode!=null && mc.gameMode.canHurtPlayer();
            float scale=scale(g.guiWidth(),g.guiHeight(),survival);
            if (scale<=0) return;
            pose.translate(g.guiWidth()/2f,bottom(g.guiHeight(),survival)-45*scale,460);
            pose.scale(scale,scale,1);
            ClientHubReactor.box(g,-136,0,272,45,0xeb071226);
            g.fillGradient(-136,1,-134,44,SKY,PURPLE);
            g.fillGradient(134,1,136,44,PURPLE,SKY);
            var event=ClientHubUmbraEvent.current(now);
            int age=ClientHubUmbraEvent.age(now);
            if (event!=null && event.kind()==Kind.EVAC
                    && age>36500 && b.pattern()==Beat.IDLE) {
                var exit=UmbraTransit.exit().getCenter().subtract(mc.player.position());
                boolean close=exit.lengthSqr()<=12.25;
                int seconds=Math.max(0,(event.kind().duration-age+999)/1000);
                if (!close) direction(g,Math.atan2(-exit.x,exit.z)-Math.toRadians(mc.player.getYRot()),SKY);
                label(g,close?"ПКМ по маяку под аркой":"Южная арка  ·  "+(int)Math.ceil(exit.length())+" м",8,SKY);
                label(g,seconds==0?"Возвращение на станцию":"Автовозврат через "+seconds+" с",26,seconds<=10?GOLD:TEXT);
                return;
            }
            if (!holding()) {
                label(g,"Возьми кирку Умбры в основную руку",18,GOLD);
            } else if (b.pattern()==Beat.SAVING) {
                label(g,"Передача кристаллов в реактор",18,SKY);
            } else if (b.pattern()==Beat.SPHERE) {
                label(g,"Искра Шва  ·  ЛКМ по золотой сфере",7,GOLD);
                label(g,"+1 опыта  ·  Можно идти дальше",22,TEXT);
                int left=(int)Math.max(0,Math.min(216,216*(start+Beat.TARGET_MS-now)/Beat.TARGET_MS));
                g.fill(-108,37,108,39,0xff293c55);
                g.fill(-108,37,left-108,39,GOLD);
            } else if (b.pattern()==Beat.IDLE) {
                String wait=ClientHubUmbraEvent.waiting(now);
                if(wait!=null) {
                    label(g,wait,17,GOLD);
                    return;
                }
                boolean gold=event!=null && event.kind()==Kind.GOLD && age>=0;
                var delta=(gold?Beat.VEINS.get(0):b.target()).getCenter().subtract(mc.player.position());
                double angle=Math.atan2(-delta.x,delta.z)-Math.toRadians(mc.player.getYRot());
                boolean aimed=aimed(mc,b.target());
                boolean boosted=ClientHubResonance.boosted(now)>0;
                boolean any=boosted || gold && event.progress()>=1000;
                String goal=gold?"Золотая жила":"Жила";
                label(g,any?"Все жилы  ·  Добыча ×2":aimed?"ЛКМ по жиле  ·  Начать серию":goal+"  ·  "+(int)Math.ceil(delta.length())+" м",8,any || aimed || gold?GOLD:SKY);
                label(g,any?"ЛКМ по любой жиле":"Попади в такт хотя бы 3 раза из 5",26,TEXT);
                if (!aimed && !any) direction(g,angle,gold?GOLD:SKY);
            } else {
                long t=now-start;
                label(g,ClientHubUmbraEvent.heart(now)?"ЛКМ в такт  ·  Бьём вместе из любой точки":"ЛКМ, когда огни встретятся на кристалле",4,TEXT);
                g.fill(-116,20,117,27,0xff112746);
                g.fill(-116,23,117,24,0xff6997c4);
                for(int x=-110;x<=110;x+=5) {
                    int dy=x%20==0?4:2;
                    g.fill(x,23-dy,x+1,24+dy,0xff52799c);
                }
                int active=0;
                while(active<NOTES-1 && t>b.at(active)+WINDOW) active++;
                int interval=b.at(active)-(active==0?0:b.at(active-1));
                int travel=approach(b.serial(),active,interval);
                int hit=Math.min(112,Math.round(112f*WINDOW/travel));
                int exact=Math.min(hit,Math.round(112f*PERFECT/travel));
                g.fill(-hit,20,hit+1,27,0xca185467);
                g.fill(-exact,19,exact+1,28,0xe7835937);
                for(int x:new int[]{-hit,-exact,exact,hit})
                    g.fill(x,18,x+1,29,Math.abs(x)==hit?SKY:GOLD);
                boolean lit=flash(now)>.52f;
                for(int y=-7;y<=7;y++) {
                    int w=(7-Math.abs(y))*2/3;
                    g.fill(-w,23+y,w+1,24+y,lit?0xffffffff:y<0?SKY:PURPLE);
                }
                g.fill(0,17,1,30,0xffffffff);
                for (int i=0;i<NOTES;i++) {
                    int mark=mark(b.marks(),i);
                    int x=(i-2)*18;
                    int tint=mark==EXACT?GOLD:mark==HIT?SKY:mark==MISS?0xffff7787:0xff435778;
                    g.fill(x-6,34,x+7,39,tint);
                    g.fill(x-6,34,x+7,35,0x70ffffff);
                }
                long left=b.at(active)-t;
                if(left>=-WINDOW && left<=travel) {
                    int distance=Math.round(Math.abs(left)*112f/travel);
                    int tint=Math.abs(left)<=PERFECT?GOLD:Math.abs(left)<=WINDOW?SKY:PURPLE;
                    spark(g,-distance,-1,tint,now);
                    spark(g,distance,1,tint,now);
                }
            }
        } finally { pose.popPose(); }
    }
}
