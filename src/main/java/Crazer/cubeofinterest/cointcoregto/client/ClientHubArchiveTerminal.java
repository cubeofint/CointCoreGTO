package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubArchiveTerminal.*;

/** The arrival hall reader is independent of the locked Helios flight recorder. */
@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ClientHubArchiveTerminal implements ClientHubPanel {
    private static final HubStationBoard.Pose FACING=new HubStationBoard.Pose(0,0,0,100,YAW);
    private static final ClientHubDisplay SCREEN=new ClientHubDisplay(
            new AABB(X-1.375,Y+.9,Z-.135,X+1.375,Y+2.4,Z+.135),1/96f,FACING);
    private static final ClientHubDisplay DESK=new ClientHubDisplay(
            new AABB(X-1.4,Y,Z-.45,X+1.4,Y+.9,Z+.45),1/96f,FACING);
    private static final ClientHubArchiveTerminal IDLE=new ClientHubArchiveTerminal(false), ACTIVE=new ClientHubArchiveTerminal(true);
    private final boolean hover;
    private ClientHubArchiveTerminal(boolean hover) { this.hover=hover; }

    static double distance(Vec3 eye,Vec3 look) {
        return Math.min(SCREEN.hit(eye,look,8),DESK.hit(eye,look,8));
    }

    private static boolean aimed(Minecraft mc) {
        if (mc.screen!=null || mc.player==null) return false;
        var eye=mc.player.getEyePosition();
        double distance=distance(eye,mc.player.getLookAngle());
        if (!Double.isFinite(distance) || mc.player.pick(distance,1,false).getType()!=HitResult.Type.MISS) return false;
        return mc.hitResult==null || mc.hitResult.getType()!=HitResult.Type.ENTITY
                || mc.hitResult.getLocation().distanceTo(eye)>=distance;
    }

    @SubscribeEvent public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        var mc=Minecraft.getInstance();
        if (!event.isUseItem() || !present(mc.level) || !aimed(mc)) return;
        event.setSwingHand(false);
        event.setCanceled(true);
        mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.28f,1.14f);
        ClientHubArchiveBook.refresh();
        mc.setScreen(new ClientHubArchive());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || BOUNDS.distanceToSqr(event.getCamera().getPosition())>40*40
                || !event.getFrustum().isVisible(BOUNDS)) return;
        var mc=Minecraft.getInstance();
        if (!present(mc.level)) return;
        boolean hover=aimed(mc);
        ClientHubArchiveStand.draw(event,hover);
        ClientHubBoard.worldPanel(event,SCREEN,hover?ACTIVE:IDLE);
    }

    private static void rect(ClientHubHorizonArt.Canvas c,float x,float y,float w,float h,int color) {
        c.quad(x,y,x+w,y,x+w,y+h,x,y+h,color);
    }

    @Override public void glass(ClientHubHorizonArt.Canvas c) {
        rect(c,0,0,264,144,0xff071528);
        rect(c,0,0,264,3,hover?0xffffc269:0xff56e5ff);
        rect(c,0,3,264,22,0xff12304a);
        rect(c,0,110,264,34,hover?0xff94ffeb:0xff125469);
        rect(c,0,110,6,34,0xffffbf64);
        for (int i=0;i<5;i++) rect(c,205+i*10,12,6,5,i<3?0xff63ecff:0xff317192);
        float t=(Util.getMillis()%6000)*.0010472f;
        for (int i=0;i<3;i++) {
            float y=81-i*16+3*(float)Math.sin(t+i*.56);
            int top=i==2?0xff8dfdff:0xff3598bf;
            c.quad(179,y,214,y-15,249,y,214,y+15,top);
            c.quad(179,y,214,y+15,214,y+20,179,y+5,0xff1e6a87);
            c.quad(249,y,214,y+15,214,y+20,249,y+5,0xff124165);
            c.quad(185,y,214,y-12,243,y,214,y+12,0xff16435f);
            c.quad(196,y,214,y-7,232,y,214,y+7,i==2?0xffffc464:0xff45e9ff);
        }
    }

    private static void line(ClientHubHorizonArt.Canvas c,Field key,int x,int y,int w,float size,int color) {
        var value=ClientHubArchiveBook.hall(key);
        int width=Minecraft.getInstance().font.width(Component.literal(value).withStyle(ClientHubTabFonts.heading()));
        float s=Math.min(size,(w-1f)/Math.max(1,width));
        c.label(value,x,y+Math.round(4*(size-s)),w,s,color,true,key==Field.PROMPT?1:0);
    }

    @Override public void ink(ClientHubHorizonArt.Canvas c) {
        line(c,Field.STATION,12,8,175,1.52f,0xff9aebff);
        line(c,Field.SIGN_FIRST,11,32,158,4.2f,0xffeffaff);
        line(c,Field.SIGN_SECOND,12,74,160,2.77f,0xff61edff);
        line(c,Field.PROMPT,6,118,258,2.05f,hover?0xff07273c:0xffebffff);
    }
}
