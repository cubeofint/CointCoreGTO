package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Render inside the hollow pattern. GT already synchronizes formation, facing and working status. */
@Mod.EventBusSubscriber(modid = "cointcoregto", value = Dist.CLIENT)
public final class ProjectWorksRenderer extends WorkableCasingMachineRenderer {
    private static final ResourceLocation PIXEL = new ResourceLocation("cointcoregto", "textures/block/workshop/pixel.png");
    private static final ResourceLocation FREIGHT = new ResourceLocation("cointcoregto", "textures/block/workshop/zenith_freight.png");
    private static final Set<ProjectWorks.Controller> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static MultiBufferSource.BufferSource solids, effects, panels;

    public ProjectWorksRenderer(ProjectWorks works) {
        super(new ResourceLocation("cointcoregto", "block/workshop/" + works.id),
                new ResourceLocation("cointcoregto", "block/machines/" + works.id), false);
    }

    static void track(ProjectWorks.Controller machine) { LOADED.add(machine); }
    static void untrack(ProjectWorks.Controller machine) { LOADED.remove(machine); }

    // The animation occupies the entire chamber, often outside the controller's visible block.
    @SubscribeEvent
    public static void renderChambers(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || LOADED.isEmpty() && ZenithVisuals.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var eye = event.getCamera().getPosition();
        if (solids == null) {
            solids = MultiBufferSource.immediate(new BufferBuilder(524288));
            effects = MultiBufferSource.immediate(new BufferBuilder(262144));
        }
        float time = ((level.getGameTime() % 144000L) + event.getPartialTick()) / 20f;
        for (var machine : LOADED) {
            if (machine.getLevel() != level || machine.holder.isRemoved() || !machine.isFormed()) continue;
            var layout = machine.works.layout;
            var design=machine.displayForm();
            var pos = machine.displayCenter();
            if (!pos.closerToCenterThan(eye, 120)) continue;
            boolean acrossX = machine.getFrontFacing().getStepX() == 0;
            int width=design==null?layout.width():design.width(), depth=design==null?layout.depth():design.depth();
            int dx = (acrossX ? width : depth) / 2;
            int dz = (acrossX ? depth : width) / 2;
            var bounds = new AABB(pos).inflate(dx, 0, dz).expandTowards(0, (design==null?layout.height():design.height())-1, 0);
            if (!event.getFrustum().isVisible(bounds)) continue;
            drawChamber(machine, event.getPoseStack(), time, pos.getX()+.5-eye.x, pos.getY()-eye.y, pos.getZ()+.5-eye.z);
        }
        if (!ZenithVisuals.isEmpty()) {
            if (panels == null) panels = MultiBufferSource.immediate(new BufferBuilder(32768));
            ZenithVisuals.render(event, time, solids.getBuffer(RenderType.entityCutout(PIXEL)),
                    effects.getBuffer(RenderType.entityTranslucentEmissive(PIXEL)),
                    panels.getBuffer(RenderType.entityCutout(FREIGHT)));
        }
        // The large conveyor, pistons and trim need a depth pass. Sorting their faces by
        // distance like translucent particles hides parts of the belt and warning stripes.
        solids.endBatch();
        if (panels != null) panels.endBatch();
        effects.endBatch();
        if (!ZenithVisuals.isEmpty()) ZenithLightLayer.finish();
    }

    private static void drawChamber(ProjectWorks.Controller machine, PoseStack pose, float time,
                                    double x, double y, double z) {
        var front = machine.getFrontFacing();
        boolean running = machine.getRecipeLogic().isWorking();
        float t = running ? time : 0f;
        pose.pushPose();
        try {
            pose.translate(x,y,z);
            pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
            var design=machine.displayForm();
            if (design!=null) {
                var stock=machine.works.layout;
                pose.translate(design.width()%2==0?-.5:0,0,design.depth()%2==0?-.5:0);
                pose.scale((float)design.width()/stock.width(),(float)design.height()/stock.height(),
                        (float)design.depth()/stock.depth());
            }
            var draw = new Scene(pose, solids.getBuffer(RenderType.entityCutout(PIXEL)),
                    effects.getBuffer(RenderType.entityTranslucentEmissive(PIXEL)),
                    running, t, x*x + z*z + y*y < 55*55);
            switch (machine.works) {
                case PRESS -> WorkshopMechanisms.press(draw);
                case LASER -> WorkshopMechanisms.laser(draw);
                case FIELD -> SingularityAnimation.render(draw);
                case LOOM -> WeavingAnimation.loom(draw);
                case FORGE -> WeavingAnimation.forge(draw);
                case CENTRIFUGE -> OrbitalAnimation.centrifuge(draw);
                case COLLIDER -> OrbitalAnimation.collider(draw);
                case HELIOSPHERE -> HorizonAnimation.heliosphere(draw);
                case ARCHITECT -> HorizonAnimation.architect(draw);
                case COMPACTOR -> CompactorAnimation.render(draw);
            }
        } finally {
            pose.popPose();
        }
    }

    record Scene(PoseStack pose, VertexConsumer solid, VertexConsumer buffer, boolean active, float t, boolean detail,
                 float opacity, boolean exteriorOnly) {
        Scene(PoseStack pose, VertexConsumer solid, VertexConsumer buffer, boolean active, float t, boolean detail) {
            this(pose, solid, buffer, active, t, detail, 1, false);
        }
        Scene exterior() {
            // Edited lifts may scale the shaft and cabin independently. In that case
            // transposing the rotation no longer gives a local camera position.
            if ((pose.last().pose().properties() & Matrix4fc.PROPERTY_ORTHONORMAL) == 0) return this;
            return new Scene(pose, solid, buffer, active, t, detail, opacity, true);
        }
        Scene faded(float opacity) { return new Scene(pose, solid, buffer, active, t, detail, opacity, exteriorOnly); }
        Scene distant() { return detail ? new Scene(pose, solid, buffer, active, t, false, opacity, exteriorOnly) : this; }
        // Bounding distance to a point on the unrotated lift axis, in camera space.
        // A close-up of the deck need not also draw the machinery 65 blocks above it.
        boolean nearHeight(float y, float range) {
            if (!detail) return false;
            Matrix4f m = pose.last().pose();
            float dx = m.m30()+y*m.m10(), dy = m.m31()+y*m.m11(), dz = m.m32()+y*m.m12();
            return dx*dx+dy*dy+dz*dz < range*range;
        }
        static final int STEEL=0x7894b0, DARK=0x273b58, EDGE=0xb6d5e8, INK=0x0d182d;
        static final float TAU=(float)(2*Math.PI);

        static final int[] SIDES={-1,1};
        static float sin(float v) { return (float)Math.sin(v); }
        static float cos(float v) { return (float)Math.cos(v); }

        void ring(float r,float w,float y,float phase,int tint,int cap) {
            for(int i=0;i<24;i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotation(i*TAU/24+phase));
                box(r,y,0,w*1.6f,w*1.7f,r*.249f,i%6==0?cap:i%3==0?STEEL:tint);
                pose.popPose();
            }
        }

        static final int[] FACES={0,1,5,4, 2,6,7,3, 0,4,6,2, 1,3,7,5, 0,2,3,1, 4,5,7,6};
        static final int[] SHADE={130,255,164,203,174,225};
        void box(float x,float y,float z,float w,float h,float d,int color) {
            box(x,y,z,w,h,d,color,255);
        }
        void box(float x,float y,float z,float w,float h,float d,int color,int alpha) {
            if (opacity < 1) alpha = (int) (alpha * opacity);
            VertexConsumer target = alpha == 255 ? solid : buffer;
            Matrix4f matrix=pose.last().pose();
            // Zenith uses rigid transforms and a camera-relative origin. Project the
            // camera onto each local axis once and submit only the facing box sides.
            int mask = 63;
            if (exteriorOnly && alpha == 255) {
                float a = matrix.m30(), b = matrix.m31(), c = matrix.m32();
                float eyeX = -a * matrix.m00() - b * matrix.m01() - c * matrix.m02();
                float eyeY = -a * matrix.m10() - b * matrix.m11() - c * matrix.m12();
                float eyeZ = -a * matrix.m20() - b * matrix.m21() - c * matrix.m22();
                // Between two parallel planes both outer faces point away from the eye.
                mask = (eyeY < y-h*.5f ? 1 : eyeY > y+h*.5f ? 2 : 0)
                        | (eyeX < x-w*.5f ? 4 : eyeX > x+w*.5f ? 8 : 0)
                        | (eyeZ < z-d*.5f ? 16 : eyeZ > z+d*.5f ? 32 : 0);
            }
            for(int face=0;face<6;face++) {
                if ((mask & (1 << face)) == 0) continue;
                int shade=SHADE[face];
                int red=(color>>16&255)*shade/255, green=(color>>8&255)*shade/255, blue=(color&255)*shade/255;
                for(int j=0;j<4;j++) {
                    int p=FACES[face*4+j];
                    target.vertex(matrix,x+((p&1)==0?-w:w)*.5f,y+((p&2)==0?-h:h)*.5f,z+((p&4)==0?-d:d)*.5f)
                            .color(red,green,blue,alpha).uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                            .uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
                }
            }
        }
    }
}
