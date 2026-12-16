package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat;
import Crazer.cubeofinterest.cointcoregto.HubResonanceTool;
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
            if (age-beat.at(sounded)<180 && (beat.notes().isEmpty() || !ClientHubMusic.audible()))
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
                && hit.getBlockPos().equals(target);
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
        g.drawCenteredString(Minecraft.getInstance().font,Component.literal(line).withStyle(ClientHubTabFonts.body()),0,y,tint);
    }
    // Draw independently from the side panel, in the gap between the crosshair and the hotbar.
    static void render(GuiGraphics g,long now) {
        var b=current();
        if (b==null) return;
        var mc=Minecraft.getInstance();
        var pose=g.pose();
        pose.pushPose();
        try {
            float scale=Math.min(1f,Math.min((g.guiWidth()-12)/452f,(g.guiHeight()/2f-87)/48f));
            if (scale<=0) return;
            float panelRight=6+Math.min(184,g.guiWidth()/2f-22);
            float centerX=Math.max(g.guiWidth()/2f,panelRight+5+128*scale);
            pose.translate(centerX,g.guiHeight()/2f+9,460);
            pose.scale(scale,scale,1);
            ClientHubReactor.box(g,-128,0,256,45,0xf8071226);
            if (!holding()) {
                label(g,"Возьми кирку Умбры в основную руку",18,GOLD);
            } else if (b.pattern()==Beat.SAVING) {
                label(g,"Передача кристаллов в реактор",18,SKY);
            } else if (b.pattern()==Beat.IDLE) {
                var delta=b.target().getCenter().subtract(mc.player.position());
                double angle=Math.atan2(-delta.x,delta.z)-Math.toRadians(mc.player.getYRot());
                boolean aimed=aimed(mc,b.target());
                label(g,aimed?"ЛКМ по жиле  ·  Начать серию":"Жила  ·  "+(int)Math.ceil(delta.length())+" м",8,aimed?GOLD:SKY);
                label(g,"Попади в такт хотя бы 3 раза из 5",26,TEXT);
                if (!aimed) {
                    pose.pushPose();
                    pose.translate(-96,14,0);
                    pose.mulPose(Axis.ZP.rotation((float)angle));
                    for (int i=0;i<7;i++) g.fill(-i,i-7,i+1,i-6,SKY);
                    g.fill(-1,0,2,6,SKY);
                    pose.popPose();
                }
            } else {
                long t=now-start;
                label(g,b.notes().isEmpty()?"ЛКМ, когда огни встретятся":"ЛКМ в бит, когда огни встретятся",4,TEXT);
                g.fill(-114,22,115,24,0xff3d527b);
                g.fill(-28,19,29,27,0xff195567);
                g.fill(-13,18,14,28,0xff85633f);
                g.fill(-1,16,2,30,flash(now)>.52?0xffffffff:GOLD);
                for (int i=0;i<NOTES;i++) {
                    int mark=mark(b.marks(),i);
                    int x=(i-2)*18;
                    int tint=mark==EXACT?GOLD:mark==HIT?SKY:mark==MISS?0xffff7787:0xff435778;
                    g.fill(x-6,34,x+7,39,tint);
                    long left=b.at(i)-t;
                    if (left< -WINDOW || left>980 || i>0 && t<b.at(i-1)+WINDOW) continue;
                    int distance=Math.round(Math.abs(left)*.116f);
                    for (int side:new int[]{-1,1}) {
                        int c=side*distance;
                        g.fill(c-4,17,c+5,29,0x68ba96ff);
                        g.fill(c-2,19,c+3,27,Math.abs(left)<=PERFECT?GOLD:Math.abs(left)<=WINDOW?SKY:PURPLE);
                    }
                }
            }
        } finally { pose.popPose(); }
    }
}
