package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlockbench;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Frame;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import Crazer.cubeofinterest.cointcoregto.HubResonanceSession;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat;
import Crazer.cubeofinterest.cointcoregto.industry.ParallaxMachine;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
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

/** The lobby projection and old controllers share a single copy of the animated model. */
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
        long now=Util.getMillis();
        var resonance=ClientHubResonance.current(now);
        boolean lobby=level.dimension()==Level.OVERWORLD && resonance!=null && resonance.center()!=null;
        var scene=ClientHubUmbraEvent.current(now);
        if(GATES.isEmpty()&&!umbra&&!lobby)return;
        if(buffers==null)buffers=MultiBufferSource.immediate(new BufferBuilder(262144));
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        float time=((level.getGameTime()%36000)+event.getPartialTick())*.05f;
        if(lobby) {
            var center=resonance.center();
            if(scene!=null && scene.kind()==Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.TRANSFER) {
                float t=ClientHubUmbraEvent.age(now)*.001f;
                var target=ClientHubUmbraEvent.destination;
                if(target!=null)for(int lane=0;lane<3;lane++){
                    if(t>lane*.34f)transfer(event,center,target,t-lane*.34f);
                }
                ClientUmbraScene.station(event,buffers,center,t);
            }
            int shared=ClientHubResonance.shared(now);
            if (shared>0 && resonance.open() && ClientHubResonance.destination()!=null)
                transfer(event,center,ClientHubResonance.destination(),(HubResonanceSession.SURGE_MS-shared)*.001f);
            if(center.distToCenterSqr(eye)<=192*192 && level.hasChunkAt(center)
                    && event.getFrustum().isVisible(new AABB(center).inflate(19,0,19).expandTowards(0,28,0))
                    && prepare()) {
                pose.pushPose();
                try {
                    pose.translate(center.getX()+.5-eye.x,center.getY()-eye.y,center.getZ()+.5-eye.z);
                    pose.mulPose(Axis.YP.rotationDegrees(-resonance.facing().toYRot()));
                    float age=ClientHubResonance.gateAge(now,motion.clips().get(1).length());
                    draw(pose,age,time);
                    float charge=ClientHubResonance.charge(now);
                    if(charge>0 && age<OPENING) prime(pose.last().pose(),time,charge,age);
                }finally{pose.popPose();buffers.endBatch();}
            }
        }
        var exit=UmbraTransit.exit();
        if(umbra && resonance!=null && exit.distToCenterSqr(eye)<64*64 && level.hasChunkAt(exit) && !level.isEmptyBlock(exit)){
            pose.pushPose();
            try {
                pose.translate(exit.getX()+.5-eye.x,exit.getY()+1.03-eye.y,exit.getZ()+.5-eye.z);
                pose.mulPose(event.getCamera().rotation());
                guide(pose.last().pose(),time);
            }finally{pose.popPose();buffers.endBatch();}
        }
        var beat=umbra?ClientHubRhythm.current():null;
        if(beat!=null && scene!=null)ClientUmbraScene.island(event,buffers,scene,now);
        var seam=beat==null?UmbraTransit.seam():beat.target();
        boolean surge=beat!=null && ClientHubResonance.boosted(now)>0;
        if (beat!=null) island(event,now,time,seam,surge);
        float fade=ClientUmbraScene.veinScale(scene,now);
        if (seam.equals(UmbraTransit.seam()) && ClientUmbraScene.goldVisible(scene,now)
                && beat!=null && beat.pattern()!=Beat.SPHERE)fade=0;
        if(umbra && fade>.02f && (resonance==null || beat!=null) && eye.distanceToSqr(seam.getCenter())<10000 && level.hasChunkAt(seam) && !level.isEmptyBlock(seam)){
            pose.pushPose();
            try {
                pose.translate(seam.getX()+.5-eye.x,seam.getY()+1.04-eye.y,seam.getZ()+.5-eye.z);
                if(beat!=null && beat.pattern()==Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat.SPHERE) {
                    var orb=Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat.sphere(seam,beat.serial());
                    pose.pushPose();
                    pose.translate(orb.x-seam.getX()-.5,orb.y-seam.getY()-1.04,orb.z-seam.getZ()-.5);
                    pose.mulPose(event.getCamera().rotation());
                    sparkTarget(pose.last().pose(),time);
                    pose.popPose();
                }
                float energy=surge?1:resonance==null?0:ease((resonance.factor()-10)/30f);
                float pulse=ClientHubRhythm.flash(now);
                float size=(1+.22f*energy+.2f*pulse)*fade;
                shards(pose.last().pose(),time,size);
                if(energy>0) satellites(pose.last().pose(),time,energy*fade);
                pose.mulPose(event.getCamera().rotation());
                beacon(pose.last().pose(),time,size);
                if(pulse>0) ripple(pose.last().pose(),pulse);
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

    // Each wave travels from the real portal to the bound construction site, without spawning entities.
    private static void transfer(RenderLevelStageEvent event,net.minecraft.core.BlockPos gate,
                                 net.minecraft.core.BlockPos target,float age) {
        var a=gate.getCenter().add(0,H,0);
        var b=target.getCenter();
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        float u=age%6/4.8f;
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        for(int i=0;i<42;i++) {
            double f=u-i*.005;
            if (f<0 || f>1) continue;
            double rise=Math.sin(f*Math.PI);
            var pos=a.lerp(b,f).add(0,rise*24,0).subtract(eye);
            if (pos.lengthSqr()>256*256) continue;
            pose.pushPose();
            pose.translate(pos.x,pos.y,pos.z);
            pose.mulPose(event.getCamera().rotation());
            float strength=1-i/42f;
            var m=pose.last().pose();
            flare(fx,m,0,0,0,1.35f*strength,0x84edff,(int)(215*strength));
            for(int s=-1;s<=1;s+=2) {
                double spin=f*44-age*5;
                flare(fx,m,(float)(s*rise*Math.cos(spin)*1.6),(float)(s*rise*Math.sin(spin)*1.6),0,
                        .75f*strength,0xcb99ff,(int)(186*strength));
            }
            if (i==0) flare(fx,m,0,0,0,4.7f,0x9861ff,175);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static void island(RenderLevelStageEvent event,long now,float time,net.minecraft.core.BlockPos target,boolean surge) {
        var meter=ClientHubResonance.meter(now);
        if (meter==null) return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if (player==null) return;
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        var pos=player.getPosition(event.getPartialTick()).subtract(eye);
        if (surge && ClientUmbraScene.veinScale(ClientHubUmbraEvent.current(now),now)>.95f) {
            for(var ore:Beat.VEINS) {
                if(ore.equals(UmbraTransit.seam()) && ClientUmbraScene.goldVisible(ClientHubUmbraEvent.current(now),now))continue;
                if (ore.equals(target) || !mc.level.hasChunkAt(ore) || mc.level.isEmptyBlock(ore)) continue;
                pose.pushPose();
                pose.translate(ore.getX()+.5-eye.x,ore.getY()+1.04-eye.y,ore.getZ()+.5-eye.z);
                shards(pose.last().pose(),time,.76f);
                pose.mulPose(event.getCamera().rotation());
                flare(buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW)),pose.last().pose(),0,1,0,2,0xffac55,145);
                pose.popPose();
            }
        }
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float shock=ClientHubResonance.shockAge(now)/1850f;
        if (shock<1) {
            for(int i=0;i<144;i++) {
                double a=i*TAU/144;
                float r=1+21*shock;
                pose.pushPose();
                pose.translate(pos.x+r*Math.cos(a),pos.y+.55+Math.sin(8*a+time)*.18,pos.z+r*Math.sin(a));
                pose.mulPose(event.getCamera().rotation());
                flare(fx,pose.last().pose(),0,0,0,1.2f,i%3==0?0xffbf62:0xa6ffff,(int)(225*(1-shock)));
                pose.popPose();
            }
        }
        if (meter.combo()>=HubResonanceSession.SPARKS) {
            for(int i=0;i<20;i++) {
                double a=i*2.4+time*1.6;
                double h=(i*.618+time*.53)%1;
                pose.pushPose();
                pose.translate(pos.x+Math.cos(a)*1.05,pos.y+.13+h*1.33,pos.z+Math.sin(a)*1.05);
                pose.mulPose(event.getCamera().rotation());
                flare(fx,pose.last().pose(),0,0,0,.115f,surge?0xffbd63:0x9fe5ff,(int)(210*Math.sin(h*Math.PI)));
                pose.popPose();
            }
        }
        int shared=ClientHubResonance.shared(now);
        if(shared>0) {
            // Lens in cosmos.png sits above the northern horizon. Follow the camera translation only.
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(25));
            var m=pose.last().pose();
            float phase=(HubResonanceSession.SURGE_MS-shared)%5000/5000f;
            for(int layer=0;layer<2;layer++) {
                float f=(phase+layer*.5f)%1;
                float r=7.6f+36*f;
                for(int i=0;i<176;i++) {
                    float a=TAU*i/176f;
                    flare(fx,m,r*(float)Math.cos(a),r*(float)Math.sin(a),-34,
                            1.3f+f*2,layer==0?0x9ef5ff:0xb484ff,(int)(155*(1-f)*(1-f)));
                }
            }
            pose.popPose();
        }
        buffers.endBatch();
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

    // Two counter-running arcs feed the locks from the outer rim during the five-minute warmup.
    private static void prime(Matrix4f m,float t,float charge,float age) {
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float fade=1-ease(age/OPENING);
        for(int side=-1;side<=1;side+=2) {
            for(int i=0;i<48;i++) {
                float k=1-i/48f;
                double a=side*(t*.8-i*.05)+Math.PI*.5*(1+side);
                float r=7.95f+.24f*side;
                float x=r*(float)Math.sin(a),y=H+r*(float)Math.cos(a);
                flare(fx,m,x,y,3.54f,.24f+k*(.31f+charge*.55f),side<0?0xBE8EFF:0x50F2FF,
                        (int)(fade*k*(68+charge*152)));
            }
        }
        for(int i=0;i<8;i++){
            float f=ease(charge*8-i)*fade;
            double a=TAU*(.0625+i/8.);
            flare(fx,m,-8.68f*(float)Math.sin(a),H+8.68f*(float)Math.cos(a),3.8f,
                    1.5f+.31f*(float)Math.sin(t*4+i),0x6EFAFF,(int)(f*190));
        }
    }

    /** Inclined paths in world space keep the shards orbiting the seam as players walk around it. */
    private static void satellites(Matrix4f m,float t,float energy) {
        var b=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for(int i=0;i<12;i++){
            float strength=ease(energy*12-i);
            if(strength<=0) break;
            float sign=i%2==0?1:-1;
            double a=i*TAU/12+sign*t*.58;
            float r=1.28f+.47f*energy;
            float x=r*(float)Math.cos(a), z=r*(float)Math.sin(a);
            shard(b,m,x,1.35f+.5f*z*sign,z*.87f,t*sign,.28f*strength);
        }
    }

    private static void ripple(Matrix4f m,float pulse) {
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float r=.25f+2.55f*(1-pulse*pulse);
        for(int i=0;i<56;i++){
            float a=TAU*i/56f;
            flare(fx,m,r*(float)Math.cos(a),1+r*(float)Math.sin(a),0,.19f,0xC0F9FF,(int)(pulse*213));
        }
    }

    private static void guide(Matrix4f m,float time) {
        var fx=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        float t=time*.68f%1;
        flare(fx,m,0,.25f,0,.77f,0xFFBB65,120);
        for(int row=0;row<3;row++){
            float y=.29f+row*.36f+.17f*(1-t);
            int alpha=(int)(225*(.66+.34*Math.cos(3.2*time+row)));
            for(int i=-5;i<=5;i++)
                flare(fx,m,.062f*i,y+.051f*Math.abs(i),0,.105f,0xFFE7AA,alpha);
        }
    }

    private static void aperture(Matrix4f m,float open,float time) {
        // The entire lens texture is opaque. Write depth on both faces before the glow,
        // otherwise later world renderers (notably the train) draw over the gate.
        var surface=buffers.getBuffer(RenderType.entityCutoutNoCull(SURFACE));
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

    private static void sparkTarget(Matrix4f m,float time) {
        var b=buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for(int i=0;i<32;i++) {
            double a=TAU*i/32, end=TAU*(i+1)/32;
            float c=(float)Math.cos(a),s=(float)Math.sin(a),d=(float)Math.cos(end),t=(float)Math.sin(end);
            vertex(b,m,0,0,.2f,0,0,0xffffed,255);
            vertex(b,m,c*.205f,s*.205f,0,0,0,0xff8826,255);
            vertex(b,m,d*.205f,t*.205f,0,0,0,0xffbd36,255);
            vertex(b,m,0,0,.2f,0,0,0xffffed,255);
        }
        var glow=buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        flare(glow,m,0,0,.21f,.66f,0xffaa26,212);
        for(int i=0;i<32;i++) {
            float a=TAU*i/32+time*2;
            flare(glow,m,.29f*(float)Math.cos(a),.29f*(float)Math.sin(a),0,.06f,0xffed86,235);
        }
    }

    private static void shard(VertexConsumer b,Matrix4f m,float x,float y,float z,float angle,float size){
        for(int i=0;i<6;i++) {
            double a=angle+i*TAU/6, end=angle+(i+1)*TAU/6;
            float r=.25f*size, h=.37f*size;
            float x0=x+r*(float)Math.cos(a),z0=z+r*(float)Math.sin(a);
            float x1=x+r*(float)Math.cos(end),z1=z+r*(float)Math.sin(end);
            int color=FACETS[i];
            // Split each face into a narrow polished edge and two offset facets.
            float ex=x0+.07f*(x1-x0),ez=z0+.07f*(z1-z0);
            float low=y-h+size*(.14f+.05f*(i%3)), high=y+size*(.03f+.06f*(i%3));
            vertex(b,m,x0,y-h,z0,0,0,0x734ccc,255);
            vertex(b,m,ex,y-h,ez,0,0,0xbd79ff,255);
            vertex(b,m,ex,y+h,ez,0,0,0xeaffff,255);
            vertex(b,m,x0,y+h,z0,0,0,color,255);
            vertex(b,m,ex,y-h,ez,0,0,0x352466,255);
            vertex(b,m,x1,y-h,z1,0,0,0x29185a,255);
            vertex(b,m,x1,high,z1,0,0,color,255);
            vertex(b,m,ex,low,ez,0,0,0xd990ff,255);
            vertex(b,m,ex,low,ez,0,0,0x683dde,255);
            vertex(b,m,x1,high,z1,0,0,0x432586,255);
            vertex(b,m,x1,y+h,z1,0,0,color,255);
            vertex(b,m,ex,y+h,ez,0,0,(i&1)==0?0xabfcff:0x9589ff,255);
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

    static void flare(VertexConsumer b,Matrix4f m,float x,float y,float z,float r,int rgb,int a) {
        vertex(b,m,x-r,y-r,z,0,1,rgb,a);vertex(b,m,x+r,y-r,z,1,1,rgb,a);
        vertex(b,m,x+r,y+r,z,1,0,rgb,a);vertex(b,m,x-r,y+r,z,0,0,rgb,a);
    }
    static void vertex(VertexConsumer b,Matrix4f m,float x,float y,float z,float u,float v,int rgb,int alpha) {
        b.vertex(m,x,y,z).color(rgb>>16,(rgb>>8)&255,rgb&255,alpha).uv(u,v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
    }
}
