package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorArchitect;
import Crazer.cubeofinterest.cointcoregto.HubReactorTemplate;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientHubReactorSelection {
    private static BlockPos first,second;
    private static Connection owner;
    private static MultiBufferSource.BufferSource lines;

    public static void receive(Connection connection,Object data) {
        if (connection!=ClientHub.connection() || !connection.isConnected()) return;
        owner=connection;
        if (data instanceof Panel panel) {
            first=panel.first();
            second=panel.second();
            ClientHubReactorArchitect.display(panel);
        } else if (data instanceof Selection selection) {
            first=selection.first();
            second=selection.second();
            if (selection.close() && Minecraft.getInstance().screen instanceof ClientHubReactorArchitect)
                Minecraft.getInstance().setScreen(null);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (owner==event.getConnection() || event.getConnection()==null) {
            owner=null;first=second=null;
        }
    }

    private static boolean equipped(Minecraft mc) {
        return mc.player!=null && HubReactorArchitect.tool(mc.player.getMainHandItem()) && supported(ClientHub.connection());
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.getHand()!=InteractionHand.MAIN_HAND || !event.isAttack() && !event.isUseItem()) return;
        var mc=Minecraft.getInstance();
        if (mc.screen!=null || !equipped(mc)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (ClientHubReactorEffects.previewing()) return;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK) {
            var action=event.isAttack()?Action.FIRST:mc.player.isShiftKeyDown()?Action.TARGET:Action.SECOND;
            request(Request.simple(action,hit.getBlockPos()));
        } else if (event.isUseItem()) request(Request.simple(Action.OPEN,BlockPos.ZERO));
    }

    // Holding down the mouse can otherwise continue mining after the initial key event.
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void drag(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide() && equipped(Minecraft.getInstance())) event.setCanceled(true);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (first==null || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || owner!=ClientHub.connection() || !equipped(Minecraft.getInstance())) return;
        var eye=event.getCamera().getPosition();
        if (eye.distanceToSqr(first.getX(),first.getY(),first.getZ())>180*180) return;
        BlockPos b=second;
        if (b==null && Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK)
            b=hit.getBlockPos();
        if (lines==null) lines=MultiBufferSource.immediate(new BufferBuilder(4096));
        var pose=event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-eye.x,-eye.y,-eye.z);
            var buffer=lines.getBuffer(RenderType.lines());
            var aBox=new AABB(first);
            LevelRenderer.renderLineBox(pose,buffer,aBox.inflate(.014),.2f,.9f,1,1);
            if (b!=null) {
                var bBox=new AABB(b);
                long x=1+Math.abs((long)b.getX()-first.getX()), y=1+Math.abs((long)b.getY()-first.getY()),
                        z=1+Math.abs((long)b.getZ()-first.getZ());
                boolean valid=Math.max(x,Math.max(y,z))<=HubReactorTemplate.MAX_AXIS && x*y*z<=HubReactorTemplate.MAX_VOLUME;
                LevelRenderer.renderLineBox(pose,buffer,bBox.inflate(.014),1,.65f,.2f,1);
                LevelRenderer.renderLineBox(pose,buffer,aBox.minmax(bBox).inflate(.006),valid?.19f:1,valid?.83f:.2f,valid?1:.25f,.9f);
            }
            lines.endBatch();
        } finally { pose.popPose(); }
    }
}
