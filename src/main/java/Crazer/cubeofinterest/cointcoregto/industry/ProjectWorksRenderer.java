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

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Render inside the hollow pattern. GT already synchronizes formation, facing and working status. */
@Mod.EventBusSubscriber(modid = "cointcoregto", value = Dist.CLIENT)
public final class ProjectWorksRenderer extends WorkableCasingMachineRenderer {
    private static final ResourceLocation PIXEL = new ResourceLocation("cointcoregto", "textures/block/workshop/pixel.png");
    private static final Set<ProjectWorks.Controller> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static MultiBufferSource.BufferSource buffers;

    public ProjectWorksRenderer(ProjectWorks works) {
        super(new ResourceLocation("cointcoregto", "block/workshop/" + works.id),
                new ResourceLocation("cointcoregto", "block/machines/" + works.id), false);
    }

    static void track(ProjectWorks.Controller machine) { LOADED.add(machine); }
    static void untrack(ProjectWorks.Controller machine) { LOADED.remove(machine); }

    // The animation occupies the entire chamber, often outside the controller's visible block.
    @SubscribeEvent
    public static void renderChambers(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || LOADED.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var eye = event.getCamera().getPosition();
        if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(131072));
        float time = ((level.getGameTime() % 144000L) + event.getPartialTick()) / 20f;
        for (var machine : LOADED) {
            if (machine.getLevel() != level || machine.holder.isRemoved() || !machine.isFormed()) continue;
            var pos = machine.getPos().relative(machine.getFrontFacing().getOpposite(), 2).above(2);
            if (!pos.closerToCenterThan(eye, 64) || !event.getFrustum().isVisible(new AABB(pos).inflate(2))) continue;
            drawChamber(machine, event.getPoseStack(), time, pos.getX()+.5-eye.x, pos.getY()-1-eye.y, pos.getZ()+.5-eye.z);
        }
        buffers.endBatch();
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
            var draw = new Scene(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(PIXEL)), running, t);
            switch (machine.works) {
                case PRESS -> draw.press();
                case LASER -> draw.laser();
                case FIELD -> draw.field();
            }
        } finally {
            pose.popPose();
        }
    }

    private record Scene(PoseStack pose, VertexConsumer buffer, boolean active, float t) {
        static final int STEEL=0x7894b0, DARK=0x273b58, EDGE=0xb6d5e8, INK=0x0d182d;
        static final float TAU=(float)(2*Math.PI);

        void press() {
            int color=active?0xff9928:0x99512c;
            for (int side : SIDES) {
                box(side*1.12f,1.5f,0,.32f,3,.74f,DARK);
                for (int z : SIDES) {
                    box(side*1.12f,1.5f,z*.39f,.17f,2.96f,.06f,STEEL);
                    for (int i=0;i<5;i++)
                        box(side*1.12f,.4f+i*.54f,z*.43f,.12f,.23f,.025f,color);
                }
            }
            box(0,.15f,0,1.92f,.3f,1.83f,DARK);
            box(0,.36f,0,1.55f,.13f,1.55f,STEEL);
            box(0,.44f,0,1.45f,.04f,1.45f,color);
            box(0,2.84f,0,1.94f,.32f,1.82f,DARK);
            float cycle=t*.65f%1f;
            float compression=(float)Math.pow(Math.max(0, Math.sin((cycle-.19f)*TAU)),3);
            float head=2.14f-1.42f*compression;
            box(0,(head+2.8f)*.5f,0,.74f,2.8f-head,.74f,EDGE);
            box(0,head+.23f,0,1.82f,.40f,1.62f,DARK);
            box(0,head+.30f,0,1.86f,.08f,1.67f,color);
            box(0,head+.02f,0,1.46f,.16f,1.45f,STEEL);
            if (!active) return;
            float x=cycle<.23f?(cycle/.23f-1)*1.48f:cycle>.70f?(cycle-.70f)/.30f*1.48f:0;
            box(x,.55f,0,.75f+compression*.22f,.19f-.05f*compression,.85f,0xffcb69);
            if (cycle>.425f && cycle<.66f) {
                float f=(cycle-.425f)/.235f;
                for(int i=0;i<18;i++) {
                    float a=TAU*i/18;
                    box(cos(a)*(.6f+f),.58f+(float)Math.sin(f*Math.PI)*(.25f+i%4*.19f),sin(a)*(.6f+f),
                            .05f,.11f,.05f,i%2==0?0xfffca8:0xff7c18);
                }
            }
        }

        void laser() {
            int cyan=active?0x38faff:0x27607c;
            box(0,.13f,0,2.22f,.26f,2.22f,INK);
            ring(.95f,.13f,.32f,0,DARK,STEEL);
            ring(.72f,.06f,.34f,t,cyan,EDGE);
            float x=.51f*sin(t*2.7f), z=.49f*cos(t*3.4f);
            for (int i=0;i<4;i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotation(i*TAU/4));
                box(1.05f,2.82f,0,.55f,.36f,1.15f,DARK);
                box(1.05f,2.56f,0,.30f,.29f,.30f,EDGE);
                box(1.05f,2.32f,0,.47f,.31f,.47f,STEEL);
                box(1.05f,2.13f,0,.32f,.11f,.32f,cyan);
                pose.popPose();
                if (active) beam(1.05f*cos(i*TAU/4),2.1f,-1.05f*sin(i*TAU/4),x,1.04f,z,cyan);
            }
            if (!active) return;
            for (int i=0;i<6;i++) {
                float y=.43f+i*.1f;
                box(0,y,0,1.16f,.085f,1.16f,i%2==0?STEEL:0x087da6);
            }
            for (int i=0;i<7;i++) {
                float d=(t+i*.13f)%1f;
                box(x+d*.24f*cos(i),1.08f+d*.42f,z+d*.24f*sin(i),.04f,.04f,.04f,0xe3ffff);
            }
            box(x,1.05f,z,.13f,.10f,.13f,0xffffff);
        }

        void field() {
            int purple=active?0xcc79ff:0x5b4982, blue=active?0x49eaff:0x30698d;
            for (int i=0;i<3;i++) {
                pose.pushPose();
                pose.translate(0,1.5,0);
                pose.mulPose(Axis.YP.rotation(i*TAU/3+t*(i==1?-.7f:.6f)));
                pose.mulPose(Axis.XP.rotation(.42f+i*.76f+.25f*sin(t*1.5f)));
                ring(1.33f-.22f*i,.075f,0,t*(i+1),i==1?blue:purple,EDGE);
                pose.popPose();
            }
            pose.pushPose();
            pose.translate(0,1.5,0);
            pose.mulPose(Axis.YP.rotation(t*1.4f));
            pose.mulPose(Axis.ZP.rotation(.78f));
            float r=.54f+sin(t*3)*.06f;
            box(0,0,0,r,r,r,active?0xffedff:INK);
            if (active) {
                for(int i=1;i<=3;i++) {
                    pose.mulPose(Axis.XP.rotation(.7f));
                    float side=r+.13f*i;
                    box(0,0,0,side,side,side,purple,46);
                }
                for(int i=0;i<22;i++) {
                    float a=i*2.4f+t*1.7f;
                    float dist=1.36f-((t*.38f+i*.31f)%1f);
                    box(cos(a)*dist,sin(a*1.4f)*.62f,sin(a)*dist,.05f,.05f,.05f,i%2==0?blue:0xffc7ff);
                }
            }
            pose.popPose();
        }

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

        void beam(float ax,float ay,float az,float x,float y,float z,int color) {
            float dx=x-ax,dy=y-ay,dz=z-az;
            float length=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            pose.pushPose();
            pose.translate(ax,ay,az);
            pose.mulPose(Axis.YP.rotation((float)Math.atan2(dx,dz)));
            pose.mulPose(Axis.XP.rotation((float)Math.acos(dy/length)));
            box(0,length/2,0,.024f,length,.024f,0xffffff);
            box(0,length/2,0,.087f,length,.087f,color,74);
            pose.popPose();
        }

        static final int[] FACES={0,1,5,4, 2,6,7,3, 0,4,6,2, 1,3,7,5, 0,2,3,1, 4,5,7,6};
        static final int[] SHADE={130,255,164,203,174,225};
        void box(float x,float y,float z,float w,float h,float d,int color) {
            box(x,y,z,w,h,d,color,255);
        }
        void box(float x,float y,float z,float w,float h,float d,int color,int alpha) {
            Matrix4f matrix=pose.last().pose();
            for(int face=0;face<6;face++) {
                int shade=SHADE[face];
                int red=(color>>16&255)*shade/255, green=(color>>8&255)*shade/255, blue=(color&255)*shade/255;
                for(int j=0;j<4;j++) {
                    int p=FACES[face*4+j];
                    buffer.vertex(matrix,x+((p&1)==0?-w:w)*.5f,y+((p&2)==0?-h:h)*.5f,z+((p&4)==0?-d:d)*.5f)
                            .color(red,green,blue,alpha).uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                            .uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
                }
            }
        }
    }
}
