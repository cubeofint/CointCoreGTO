package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlockbench;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Frame;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import Crazer.cubeofinterest.cointcoregto.industry.ParallaxMachine;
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
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import static Crazer.cubeofinterest.cointcoregto.industry.ParallaxMachine.*;

/** All gates sample the same embedded Blockbench animation using GT's server timestamp. */
@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ParallaxVisuals {
    private static final Set<ParallaxMachine> GATES=Collections.newSetFromMap(new WeakHashMap<>());
    private static final ResourceLocation SURFACE=new ResourceLocation("cointcoregto","textures/parallax/threshold.png");
    private static final ResourceLocation GLOW=new ResourceLocation("cointcoregto","textures/parallax/glare.png");
    private static final float TAU=(float)(2*Math.PI);
    private static final float H=12.4f;
    private static MultiBufferSource.BufferSource buffers;
    private static HubReactorMotion motion;
    private static ClientHubReactorMotionModel renderer;
    private static boolean failed;

    private ParallaxVisuals() {}
    public static void track(ParallaxMachine gate) { GATES.add(gate); }
    public static void untrack(ParallaxMachine gate) { GATES.remove(gate); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        GATES.clear();
        if(renderer!=null) renderer.close();
        renderer=null;
        motion=null;
        buffers=null;
        failed=false;
    }

    private static boolean prepare() {
        if(failed)return false;
        if(renderer!=null)return true;
        try(var in=ParallaxVisuals.class.getResourceAsStream("/assets/cointcoregto/models/parallax/gate.bbmodel")){
            if(in==null)throw new IOException("Missing gate.bbmodel");
            motion=HubReactorBlockbench.read(new String(in.readAllBytes(),StandardCharsets.UTF_8),
                    "Parallax",HubReactorMotion.ZERO,HubReactorMotion.EMPTY).scene();
            renderer=new ClientHubReactorMotionModel();
            renderer.prepare(motion);
            return true;
        }catch(IOException|RuntimeException ex){
            failed=true;
            org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:Parallax").error("Could not load gate",ex);
            return false;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        boolean umbra=level.dimension()==UmbraTransit.UMBRA;
        if(GATES.isEmpty()&&!umbra)return;
        if(buffers==null)buffers=MultiBufferSource.immediate(new BufferBuilder(262144));
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        float time=((level.getGameTime()%36000)+event.getPartialTick())*.05f;
        var seam=UmbraTransit.seam();
        if(umbra && eye.distanceToSqr(seam.getCenter())<10000 && level.hasChunkAt(seam) && !level.isEmptyBlock(seam)){
            pose.pushPose();
            try {
                pose.translate(seam.getX()+.5-eye.x,seam.getY()+1.04-eye.y,seam.getZ()+.5-eye.z);
                var viewer=Minecraft.getInstance().player;
                float remaining=viewer==null?0:viewer.getCooldowns().getCooldownPercent(UmbraTransit.crystal(),event.getPartialTick());
                float size=remaining>0 ? .08f+.9f*(1-remaining) : 1;
                shards(pose.last().pose(),time,size);
                pose.mulPose(event.getCamera().rotation());
                beacon(pose.last().pose(),time,size);
            }finally{pose.popPose();buffers.endBatch();}
        }
        for(var gate:GATES){
            if(gate.getLevel()!=level || gate.holder.isRemoved() || !gate.isFormed())continue;
            var center=gate.origin();
            if(center.distToCenterSqr(eye)>192*192 ||
                    !event.getFrustum().isVisible(new AABB(center).inflate(19,0,19).expandTowards(0,28,0)))continue;
            if(!prepare())return;
            float age=gate.openedAt()<0?-1:(level.getGameTime()-gate.openedAt())+event.getPartialTick();
            pose.pushPose();
            try {
                pose.translate(center.getX()+.5-eye.x,center.getY()-eye.y,center.getZ()+.5-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-gate.getFrontFacing().toYRot()));
                draw(pose,age,time);
            }finally{pose.popPose();buffers.endBatch();}
        }
    }

    private static void draw(PoseStack pose,float age,float time) {
        int clip=0,ms=0;
        if(age>=0 && age<OPENING) ms=(int)(age*50);
        else if(age>=OPENING && age<OPENING+HOLD) {
            clip=1;ms=(int)((age-OPENING)*50)%motion.clips().get(1).length();
        } else if(age>=OPENING+HOLD && age<DURATION){
            clip=2;ms=(int)((age-OPENING-HOLD)*50);
        }
        var bones=ClientHubReactorMotionModel.matrices(motion,new Frame(0,clip,ms,ms,false,-1,1));
        renderer.draw(pose,buffers,motion,bones,false);
        float state=Math.max(0,Math.min(age,DURATION-age));
        var m=pose.last().pose();
        float open=ease((state-62)/30);
        if(open>0) aperture(m,open,time);
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float mast=ease(state/22);
        for(int s=-1;s<=1;s+=2){
            flare(fx,m,s*(11.53f-1.17f*mast),26.06f-.26f*mast,1.8f,2.1f+.34f*(float)Math.sin(time*5),0x6CEBFF,170);
            flare(fx,m,s*11.5f,12.3f,5.02f,1.92f,0x24CFFF,96);
        }
        for(int i=0;i<8;i++){
            float hit=state-21-6.8f*i;
            if(hit< -7)continue;
            double a=TAU*(.0625+i/8.);
            float pulse=ease((hit+7)/7),r=8.68f-.705f*pulse;
            float x=(float)-Math.sin(a),y=(float)Math.cos(a);
            flare(fx,m,x*r,H+y*r,3.8f,1.4f+2.7f*(float)Math.exp(-.32f*Math.abs(hit)),0x70F9FF,202);
            flare(fx,m,x*(r+1.6f),H+y*(r+1.6f),3.6f,1.9f,0xFFB041,133);
        }
        if(open<=0)return;
        for(int i=0;i<85;i++){
            float a=TAU*i/85+time*.37f;
            float r=7.12f*open;
            float w=.73f+.22f*(float)Math.cos(a*11-time*3);
            float x=(float)Math.sin(a)*r,y=H+(float)Math.cos(a)*r;
            flare(fx,m,x,y,1.68f,w*2.35f,0x32C9FF,129);
            flare(fx,m,x,y,-1.68f,w*2,0x32C9FF,139);
        }
        for(int i=0;i<84;i++){
            float life=(time*.48f+i*.618034f)%1;
            double a=TAU*i/84.+time*.32+life*.59;
            float r=(7.1f-3.85f*life*life)*open;
            float x=(float)Math.sin(a)*r,y=H+(float)Math.cos(a)*r;
            flare(fx,m,x,y,.3f+2.6f*life,.31f,0xCAFDFF,(int)(255*(1-life)));
        }
        flare(fx,m,0,H,.8f,13,0xCBF7FF,(int)(230*Math.sin(Math.PI*open)));
    }

    private static float ease(float v) { float x=Math.max(0,Math.min(1,v));return x*x*(3-2*x); }

    private static void aperture(Matrix4f m,float open,float time) {
        var surface=buffers.getBuffer(RenderType.entityTranslucentEmissive(SURFACE));
        // A radial mesh, so waves refract the rim while the central lens stays sharp.
        for(int j=0;j<8;j++)for(int i=0;i<96;i++){
            wave(surface,m,i,j,open,time);
            wave(surface,m,i+1,j,open,time);
            wave(surface,m,i+1,j+1,open,time);
            wave(surface,m,i,j+1,open,time);
        }
    }
    private static void wave(VertexConsumer b,Matrix4f m,int i,int j,float open,float time){
        float a=TAU*i/96,r=j/8f;
        float ripples=(float)Math.sin(6*a-5*time+7*r)*r*r;
        float bend=.015f*ripples+.07f*(1-open)*(1-r);
        float x=(float)Math.cos(a)*r,y=(float)Math.sin(a)*r;
        float z=.15f*ripples+2.8f*(1-open)*(1-r*r);
        vertex(b,m,7.32f*x*open,H+7.32f*y*open,z,.5f+x*(.48f+bend),.5f-y*(.48f+bend),0xFFFFFF,255);
    }

    private static final ResourceLocation WHITE=new ResourceLocation("cointcoregto","textures/parallax/white.png");
    private static final int[] FACETS={0x77EBFF,0x3B81DB,0x7B58E4,0x5C36AB,0x8B6BFF,0xBEA1FF};
    private static void shards(Matrix4f m,float t,float size){
        var b=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        float y=1+.14f*(float)Math.sin(2*t);
        shard(b,m,0,y,0,t*1.6f,size);
        for(int i=0;i<3;i++){
            float a=TAU*i/3+t*1.35f;
            shard(b,m,.57f*(float)Math.cos(a),y+.24f*(float)Math.sin(a+t),.57f*(float)Math.sin(a),-2*t,.23f*size);
        }
    }

    private static void shard(VertexConsumer b,Matrix4f m,float x,float y,float z,float angle,float size){
        for(int i=0;i<6;i++) {
            double a=angle+i*TAU/6, end=angle+(i+1)*TAU/6;
            float r=.25f*size, h=.37f*size;
            float x0=x+r*(float)Math.cos(a),z0=z+r*(float)Math.sin(a);
            float x1=x+r*(float)Math.cos(end),z1=z+r*(float)Math.sin(end);
            int color=FACETS[i];
            vertex(b,m,x0,y-h,z0,0,0,0x443699,255);
            vertex(b,m,x1,y-h,z1,0,0,0x694DCC,255);
            vertex(b,m,x1,y+h,z1,0,0,color,255);
            vertex(b,m,x0,y+h,z0,0,0,color,255);
            for(int sign=-1;sign<=1;sign+=2){
                int shade=sign<0?0x372066:((i&1)==0?0xACF7FF:0xF5F5FF);
                vertex(b,m,x0,y+sign*h,z0,0,0,shade,255);
                vertex(b,m,x1,y+sign*h,z1,0,0,shade,255);
                for(int j=0;j<2;j++)vertex(b,m,x,y+sign*size*.73f,z,0,0,sign<0?0x9E72F9:0xFFFFFF,255);
            }
        }
    }

    private static void beacon(Matrix4f m,float t,float size){
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float y=1+.14f*(float)Math.sin(2*t);
        flare(fx,m,0,y,0,2.85f*size,0xA95CFF,165);
        flare(fx,m,0,y+.73f*size,0,.8f*size,0x93FFFF,184);
        for(int i=0;i<44;i++) {
            double a=TAU*i/44.+t;
            float x=(float)Math.cos(a)*.64f;
            flare(fx,m,x,y+.21f*(float)Math.sin(a+t),.6f*(float)Math.sin(a),.12f,0x8EF7FF,222);
        }
        for(int i=0;i<32;i++){
            float f=(t*.27f+i*.618034f)%1;
            flare(fx,m,.87f*(float)Math.cos(i+t),f*3.1f,.2f,.17f,0xF5DDFF,(int)(245*(1-f)));
        }
    }

    private static void flare(VertexConsumer b,Matrix4f m,float x,float y,float z,float r,int rgb,int a) {
        vertex(b,m,x-r,y-r,z,0,1,rgb,a);vertex(b,m,x+r,y-r,z,1,1,rgb,a);
        vertex(b,m,x+r,y+r,z,1,0,rgb,a);vertex(b,m,x-r,y+r,z,0,0,rgb,a);
    }
    private static void vertex(VertexConsumer b,Matrix4f m,float x,float y,float z,float u,float v,int rgb,int alpha) {
        b.vertex(m,x,y,z).color(rgb>>16,(rgb>>8)&255,rgb&255,alpha).uv(u,v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
    }
}
