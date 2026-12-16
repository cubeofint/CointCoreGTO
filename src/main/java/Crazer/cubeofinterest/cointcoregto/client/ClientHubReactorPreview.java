package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.Reply;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.BiConsumer;

import static org.lwjgl.glfw.GLFW.*;

/** Private 1:1 fitting mode. No placement packets, fake blocks or changes to the player's flight state. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubReactorPreview {
    private static ClientHubReactorPreview current;
    private static MultiBufferSource.BufferSource buffers;
    private final Connection owner=ClientHub.connection();
    private final ClientLevel world=Minecraft.getInstance().level;
    private final long started=Util.getMillis();
    private final BiConsumer<BlockPos,Integer> back;
    private final Reply layout;
    private ClientHubReactorPlacement site;
    private ClientHubReactorPlacement.Inspection inspection;
    private ClientHubReactorPreviewMesh mesh;
    private boolean boundsOnly,failed;
    private long nextScan;
    private String warning="";

    private ClientHubReactorPreview(Reply layout,BlockPos center,int turns,BiConsumer<BlockPos,Integer> back) {
        this.layout=layout;
        this.back=back;
        site=new ClientHubReactorPlacement(center,turns,layout.radius(),layout.height());
    }

    static void start(Reply layout,BlockPos center,int turns,BiConsumer<BlockPos,Integer> back) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.level.dimension()!=Level.OVERWORLD || mc.player==null || layout.bound()) return;
        clear();
        current=new ClientHubReactorPreview(layout,center,turns,back);
        mc.setScreen(null);
    }

    static String facing(int turns) {
        return switch (turns) { case 1 -> "запад"; case 2 -> "север"; case 3 -> "восток"; default -> "юг"; };
    }

    static void clear() {
        var old=current;
        current=null;
        if (old!=null && old.mesh!=null) old.mesh.close();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (current!=null && (event.getConnection()==null || event.getConnection()==current.owner)) clear();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (current!=null && event.getLevel()==current.world) clear();
    }

    private static boolean visible() {
        if (current==null) return false;
        var mc=Minecraft.getInstance();
        if (current.world!=mc.level || mc.player==null || current.owner!=ClientHub.connection()
                || !ClientHubReactorAdmin.available()) {
            clear();
            return false;
        }
        return mc.screen==null;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || !visible()) return;
        long now=Util.getMillis();
        if (now>=current.nextScan) {
            current.nextScan=now+1000;
            current.inspect();
        }
    }

    private void inspect() {
        var lo=site.min();
        var hi=site.max();
        if (lo.getY()<world.getMinBuildHeight() || hi.getY()>=world.getMaxBuildHeight()) {
            warning="За пределами высоты мира";
        } else if (!world.getWorldBorder().isWithinBounds(lo) || !world.getWorldBorder().isWithinBounds(hi)) {
            warning="За границей мира";
        } else {
            warning="";
            inspection=site.inspect((x,z)->{
                var chunk=world.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
                return chunk==null?null:pos->!chunk.getBlockState(pos).isAir();
            });
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (visible() && (event.isUseItem() || event.isAttack())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void key(InputEvent.Key event) {
        if (event.getAction()==GLFW_RELEASE || !visible()) return;
        var p=current;
        // The key which activated the screen button can arrive again after setScreen(null).
        if (Util.getMillis()-p.started<150) return;
        var front=Minecraft.getInstance().player.getDirection();
        var direction=switch (event.getKey()) {
            case GLFW_KEY_UP -> front;
            case GLFW_KEY_DOWN -> front.getOpposite();
            case GLFW_KEY_LEFT -> front.getCounterClockWise();
            case GLFW_KEY_RIGHT -> front.getClockWise();
            case GLFW_KEY_PAGE_UP -> Direction.UP;
            case GLFW_KEY_PAGE_DOWN -> Direction.DOWN;
            default -> null;
        };
        if (direction!=null) {
            var moved=p.site.shift(direction,Screen.hasControlDown()?5:1);
            if (Math.abs((long)moved.center().getX())>99999999 || Math.abs((long)moved.center().getZ())>99999999
                    || Math.abs((long)moved.center().getY())>99999999) return;
            p.site=moved;
            p.inspection=null;
            p.warning="";
            p.nextScan=Math.min(p.nextScan,Util.getMillis()+100);
        } else if (event.getAction()==GLFW_PRESS) {
            switch (event.getKey()) {
                case GLFW_KEY_R -> p.site=p.site.rotate();
                case GLFW_KEY_END -> p.boundsOnly=!p.boundsOnly;
                case GLFW_KEY_ENTER,GLFW_KEY_KP_ENTER,GLFW_KEY_BACKSPACE -> {
                    clear();
                    p.back.accept(event.getKey()==GLFW_KEY_BACKSPACE?null:p.site.center(),p.site.turns());
                }
            }
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || !visible()) return;
        current.draw(event);
    }

    private void draw(RenderLevelStageEvent event) {
        var eye=event.getCamera().getPosition();
        var box=new AABB(site.min(),site.max().offset(1,1,1));
        double distance=eye.distanceToSqr(box.getCenter());
        if (distance>256*256 || !event.getFrustum().isVisible(box.inflate(3))) return;
        if (buffers==null) buffers=MultiBufferSource.immediate(new BufferBuilder(65536));
        var pose=event.getPoseStack();
        var p=site.center();
        pose.pushPose();
        try {
            pose.translate(p.getX()+.5-eye.x,p.getY()-eye.y,p.getZ()+.5-eye.z);
            if (!Minecraft.getInstance().options.hideGui && inspection!=null && inspection.count()>0) {
                var hits=buffers.getBuffer(RenderType.lines());
                for (var hit:inspection.markers()) {
                    var boxAtHit=new AABB(hit).move(-p.getX()-.5,-p.getY(),-p.getZ()-.5);
                    LevelRenderer.renderLineBox(pose,hits,boxAtHit.inflate(.045),1,.13f,.23f,1);
                }
                buffers.endBatch();
            }
            pose.mulPose(Axis.YP.rotationDegrees(-90*site.turns()));
            if (!boundsOnly && !failed) {
                try {
                    if (mesh!=null && mesh.stale()) { mesh.close(); mesh=null; }
                    if (mesh==null) mesh=new ClientHubReactorPreviewMesh(layout);
                    mesh.draw(pose.last().pose(),event.getProjectionMatrix());
                } catch (RuntimeException error) {
                    failed=true;
                    com.mojang.logging.LogUtils.getLogger().warn("Cannot render reactor site preview",error);
                }
                if (!failed) {
                    pose.pushPose();
                    try {
                        pose.translate(0,layout.coreY()+.5,0);
                        ClientHubReactorWorld.previewCore(pose,buffers.getBuffer(RenderType.debugQuads()),
                                layout.height(),layout.coreY(),layout.radius(),Util.getMillis()-started,distance<4900);
                        buffers.endBatch();
                    } finally { pose.popPose(); }
                }
            }
            if (Minecraft.getInstance().options.hideGui) return;
            var lines=buffers.getBuffer(RenderType.lines());
            guides(pose,lines);
            buffers.endBatch();
        } finally { pose.popPose(); }
    }

    private void guides(PoseStack pose,VertexConsumer lines) {
        double r=site.radius()+.5;
        float red=blocked()?1:.24f,green=blocked()?.28f:.86f,blue=blocked()?.34f:1;
        LevelRenderer.renderLineBox(pose,lines,-r,.02,-r,r,site.height(),r,red,green,blue,.86f);
        // Amber direction marker sits just beyond the front edge, even when the hull is hidden.
        LevelRenderer.renderLineBox(pose,lines,-4,.04,r,4,.28,r+.65,1,.68f,.19f,1);
        for (int i=0;i<3;i++) {
            double w=2.7-i*.82;
            LevelRenderer.renderLineBox(pose,lines,-w,.05,r+.8+i*.77,w,.24,r+1.4+i*.77,1,.77f,.24f,1);
        }
    }

    private boolean blocked() {
        return !warning.isEmpty() || inspection!=null && inspection.count()>0;
    }

    private String status() {
        if (failed) return "Не удалось показать блоки. Доступны границы площадки";
        if (!warning.isEmpty()) return warning;
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(
                site.center().getX()+.5,site.center().getY()+site.height()/2.,site.center().getZ()+.5)>256*256)
            return "Для просмотра подлетите к центру площадки на 256 блоков";
        if (inspection==null) return "Осмотр площадки…";
        if (inspection.count()>0) return "Занято · "+inspection.count()+" бл.   /   Первый блок "+inspection.markers().get(0).toShortString();
        if (inspection.missing()) return "Часть площадки не загружена. Подлетите ближе";
        return "Видимых препятствий нет · проверьте место в редакторе";
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        if (!visible() || Minecraft.getInstance().options.hideGui) return;
        var mc=Minecraft.getInstance();
        var p=current;
        var g=event.getGuiGraphics();
        var font=mc.font;
        int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        String[] rows={
                "ПРИМЕРКА   /   "+p.site.center().toShortString()+"   /   Фасад · "+facing(p.site.turns()),
                p.status(),
                "Стрелки · сдвиг    PgUp/PgDn · высота    Ctrl · ×5    R · поворот",
                "End · "+(p.boundsOnly?"корпус":"границы")+"    Enter · в редактор    Backspace · отмена"
        };
        int width=0;
        for (var row:rows) width=Math.max(width,font.width(row));
        width+=20;
        float scale=Math.min(1f,(w-12f)/width);
        int color=p.blocked()?0xffff747d:p.inspection==null || p.inspection.missing() || p.failed?0xffffca75:0xff7befbb;
        g.pose().pushPose();
        g.pose().translate((w-width*scale)*.5f,Math.max(3,h-55-54*scale),0);
        g.pose().scale(scale,scale,1);
        g.fill(0,0,width,54,0xe5081323);
        g.fill(0,0,2,54,color);
        for (int i=0;i<rows.length;i++)
            g.drawString(font,rows[i],9,5+12*i,i==0?0xff72eaff:i==1?color:0xffd0e0ef,false);
        g.pose().popPose();
    }
}
