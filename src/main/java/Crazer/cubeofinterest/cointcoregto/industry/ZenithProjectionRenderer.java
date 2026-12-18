package Crazer.cubeofinterest.cointcoregto.industry;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import java.util.OptionalDouble;

/** Both passes test against world depth without hiding the other cells of the guide. */
abstract class ZenithProjectionRenderer extends RenderType {
    private static final ResourceLocation PIXEL = ResourceLocation.tryParse("cointcoregto:textures/block/workshop/pixel.png");
    private static final RenderType OUTLINE = create("cointcoregto_zenith_plan", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 262144, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER)
                    .setLineState(new LineStateShard(OptionalDouble.of(1.6)))
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource FACES = MultiBufferSource.immediate(new BufferBuilder(262144));
    private static final MultiBufferSource.BufferSource EDGES = MultiBufferSource.immediate(new BufferBuilder(524288));

    private ZenithProjectionRenderer() {
        super("cointcoregto_zenith_plan", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES,
                262144, false, false, () -> {}, () -> {});
    }

    static void draw(RenderLevelStageEvent event, ZenithProjectionPlan plan, AABB[] boxes, boolean layered, int focus,
                     ItemStack held, ProjectMaterial[] materials) {
        var eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var faces = FACES.getBuffer(RenderType.entityTranslucentEmissive(PIXEL));
        var lines = EDGES.getBuffer(OUTLINE);
        var scene = new ProjectWorksRenderer.Scene(pose, faces, faces, false, 0, true);
        float pulse = (float) Math.sin((event.getRenderTick() + event.getPartialTick()) * .12);
        for (int i = plan.from(layered), end = plan.to(layered); i < end; i++) {
            if (!plan.visible(i, layered) || !event.getFrustum().isVisible(boxes[i])) continue;
            var cell = plan.cells.get(i);
            var material = materials[cell.code()];
            boolean matching = material != null && !held.isEmpty() && material.matches(held);
            boolean wrong = plan.state(i) == ZenithProjectionPlan.State.WRONG;
            int color = wrong ? 0xff4657 : matching ? 0x4eff99
                    : cell.core() || cell.code() == 'R' ? 0xffb33e : 0x33dfff;
            int alpha = i == focus ? 83 : wrong || matching || cell.core() ? 55 + (int)(pulse * 9) : 26;
            float size = wrong ? 1.012f : .958f;
            float x = (float)(cell.pos().getX() + .5 - eye.x);
            float y = (float)(cell.pos().getY() + .5 - eye.y);
            float z = (float)(cell.pos().getZ() + .5 - eye.z);
            scene.box(x, y, z, size, size, size, color, alpha);
            if (cell.core() && !wrong) {
                float heart = .41f + pulse * .04f;
                scene.box(x, y, z, heart, heart, heart, color, 90);
            }
            int edge = i == focus ? 0xffffff : color;
            float r = size * .5f;
            LevelRenderer.renderLineBox(pose, lines, x-r, y-r, z-r, x+r, y+r, z+r,
                    (edge>>16 & 255)/255f, (edge>>8 & 255)/255f, (edge & 255)/255f,
                    i == focus || wrong || matching ? 1 : .72f);
        }
        FACES.endBatch();
        EDGES.endBatch();
    }
}
