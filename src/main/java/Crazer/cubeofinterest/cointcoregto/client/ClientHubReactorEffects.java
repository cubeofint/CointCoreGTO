package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffectNetwork.*;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.Connection;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** A preview temporarily replaces only the selected site on this client. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientHubReactorEffects {
    private static ClientLevel level;
    private static Connection connection;
    private static long received,previewEnd;
    private static List<Site> sites=List.of();
    private static ClientHubReactorEffectEditor editor;
    private static Site preview;
    private static MultiBufferSource.BufferSource buffers;
    private static final long EPOCH=Util.getMillis();

    static float time() { return (Util.getMillis()-EPOCH)*.001f; }

    public static void receive(Connection source,Object packet) {
        var mc=Minecraft.getInstance();
        if (source!=ClientHub.connection() || !source.isConnected() || mc.level==null || mc.level.dimension()!=Level.OVERWORLD) return;
        if (packet instanceof Reply reply) {
            if (mc.screen instanceof ClientHubReactorEffectEditor screen) screen.accept(reply);
        } else if (packet instanceof Snapshot snapshot) {
            level=mc.level;
            connection=source;
            sites=snapshot.sites();
            received=Util.getMillis();
        }
    }

    static void preview(ClientHubReactorEffectEditor screen,Site draft) {
        var mc=Minecraft.getInstance();
        level=mc.level;
        connection=ClientHub.connection();
        preview=draft;
        editor=screen;
        previewEnd=Util.getMillis()+120000;
        mc.setScreen(null);
    }

    static void back() {
        var mc=Minecraft.getInstance();
        var screen=editor;
        editor=null;
        preview=null;
        if (screen!=null && connection==ClientHub.connection() && level==mc.level) mc.setScreen(screen);
    }

    private static void clear() {
        connection=null;level=null;sites=List.of();preview=null;editor=null;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (event.getConnection()==null || event.getConnection()==connection) clear();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel()==level) clear();
    }

    @SubscribeEvent public static void key(InputEvent.Key event) {
        if (editor!=null && Minecraft.getInstance().screen==null && event.getAction()==GLFW.GLFW_PRESS
                && (event.getKey()==GLFW.GLFW_KEY_ENTER || event.getKey()==GLFW.GLFW_KEY_KP_ENTER)) back();
    }
    @SubscribeEvent public static void overlay(RenderGuiEvent.Post event) {
        if (editor==null || Minecraft.getInstance().screen!=null) return;
        var mc=Minecraft.getInstance();
        var g=event.getGuiGraphics();
        String text="Пробный показ  ·  Только вы  ·  Enter — к настройкам";
        int x=(g.guiWidth()-mc.font.width(text))/2;
        int y=g.guiHeight()-80;
        g.fill(x-6,y-5,g.guiWidth()-x+6,y+14,0xee071326);
        g.drawString(mc.font,text,x,y,0xff78f4ff,false);
    }

    static boolean previewing() { return editor!=null; }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || level==null) return;
        var mc=Minecraft.getInstance();
        if (level!=mc.level || connection!=ClientHub.connection() || connection==null || !connection.isConnected()) {
            clear();return;
        }
        long now=Util.getMillis();
        if (editor!=null && mc.screen==null && now>=previewEnd) { back();return; }
        if (now-received>10000) sites=List.of();
        if (preview==null && sites.isEmpty()) return;
        if (buffers==null) buffers=MultiBufferSource.immediate(new BufferBuilder(131072));
        var art=new ClientHubReactorEffectModel(event.getPoseStack(),buffers.getBuffer(RenderType.debugQuads()));
        int detailBudget=8;
        if (preview!=null) draw(event,preview,art,detailBudget);
        for (var site:sites) {
            if (preview!=null && site.id().equals(preview.id())) continue;
            detailBudget=draw(event,site,art,detailBudget);
        }
        buffers.endBatch();
    }

    private static int draw(RenderLevelStageEvent event,Site site,ClientHubReactorEffectModel art,int budget) {
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        for (var layer:site.layers()) {
            var p=layer.world(site.layout(),site.center(),site.turns());
            double d=eye.distanceToSqr(p);
            if (d>144*144 || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(p))) continue;
            if (!event.getFrustum().isVisible(new AABB(p,p).inflate(layer.radius()*1.25))) continue;
            pose.pushPose();
            try {
                pose.translate(p.x-eye.x,p.y-eye.y,p.z-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-90*site.turns()));
                int detail=d<48*48 && budget>0?2:d<84*84?1:0;
                if (detail==2) budget--;
                art.effect(layer,time(),detail);
            } finally { pose.popPose(); }
        }
        return budget;
    }
}
