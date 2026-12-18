package Crazer.cubeofinterest.cointcoregto.industry;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The two saved corners belong to the server. A moving crosshair only previews the missing corner. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class StructureSelectionRenderer {
    private record Selection(ClientLevel level, AABB first, AABB second) {}
    private static Selection selected;
    private static MultiBufferSource.BufferSource lines;

    static void update(String dimension, BlockPos first, BlockPos second) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().toString().equals(dimension)
                || (first == null && second == null)) {
            selected = null;
            return;
        }
        selected = new Selection(level, first == null ? null : new AABB(first), second == null ? null : new AABB(second));
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { selected = null; }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && selected != null && selected.level == level) selected = null;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (selected == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level != selected.level || mc.player == null || !StructureWand.isWand(mc.player.getMainHandItem())) return;
        var eye = event.getCamera().getPosition();
        var a = selected.first;
        var b = selected.second;
        boolean preview = a == null || b == null;
        if (preview && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var target = new AABB(hit.getBlockPos());
            if (a == null && !target.equals(b)) a = target;
            else if (b == null && !target.equals(a)) b = target;
        }
        // Union of two unit boxes includes the last block even for a reversed or single-layer selection.
        var bounds = a == null ? b : b == null ? a : a.minmax(b);
        if (bounds.distanceToSqr(eye) > 192 * 192 || !event.getFrustum().isVisible(bounds.inflate(.03))) return;
        if (lines == null) lines = MultiBufferSource.immediate(new BufferBuilder(8192));
        var pose = event.getPoseStack();
        var out = lines.getBuffer(RenderType.lines());
        if (a != null && b != null && !a.equals(b)) {
            double x = bounds.getXsize(), y = bounds.getYsize(), z = bounds.getZsize();
            boolean valid = Math.max(x, Math.max(y, z)) <= StructureForm.MAX_EDGE && x*y*z <= StructureForm.MAX_VOLUME;
            var box = bounds.move(-eye.x, -eye.y, -eye.z).inflate(.009);
            LevelRenderer.renderLineBox(pose, out, box, valid ? .15f : 1f, valid ? .84f : .19f,
                    valid ? 1f : .22f, preview ? .46f : .84f);
            corners(pose.last(), out, box, valid ? 0xffc7f7ff : 0xffff7869);
        }
        if (a != null) LevelRenderer.renderLineBox(pose, out, a.move(-eye.x, -eye.y, -eye.z).inflate(.023),
                .17f, .94f, 1f, selected.first == null ? .56f : 1f);
        if (b != null && !b.equals(a)) LevelRenderer.renderLineBox(pose, out, b.move(-eye.x, -eye.y, -eye.z).inflate(.023),
                1f, .64f, .16f, selected.second == null ? .56f : 1f);
        lines.endBatch();
    }

    private static void corners(PoseStack.Pose pose, VertexConsumer out, AABB box, int color) {
        for (int i = 0; i < 8; i++) {
            float x = (float) ((i & 1) == 0 ? box.minX : box.maxX);
            float y = (float) ((i & 2) == 0 ? box.minY : box.maxY);
            float z = (float) ((i & 4) == 0 ? box.minZ : box.maxZ);
            for (int axis = 1; axis <= 4; axis <<= 1) {
                int sign = (i & axis) == 0 ? 1 : -1;
                int dx = axis == 1 ? sign : 0, dy = axis == 2 ? sign : 0, dz = axis == 4 ? sign : 0;
                out.vertex(pose.pose(), x, y, z).color(color).normal(pose.normal(), dx, dy, dz).endVertex();
                out.vertex(pose.pose(), x+.36f*dx, y+.36f*dy, z+.36f*dz).color(color)
                        .normal(pose.normal(), dx, dy, dz).endVertex();
            }
        }
    }
}
