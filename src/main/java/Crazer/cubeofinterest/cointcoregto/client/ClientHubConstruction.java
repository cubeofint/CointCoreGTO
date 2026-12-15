package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorConstructionNetwork.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorConstructionNetwork.Pass;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.ease;
import static java.lang.Math.*;

/** Render the next server pass. No local block writes, entities or tickets. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubConstruction {
    private static final Map<BlockPos,Scene> sites=new HashMap<>();
    private static MultiBufferSource.BufferSource buffers;
    private record Scene(ClientLevel level,long start,Frame frame,Drone[] drones) {}
    private record Drone(Pass pass,BlockState cargo,Vec3 from,Vec3 to,AABB bounds) {}

    public static void receive(Connection connection,Frame frame) {
        var level=Minecraft.getInstance().level;
        if (connection==null || connection!=ClientHub.connection() || level==null || level.dimension()!=Level.OVERWORLD) return;
        long now=Util.getMillis();
        var previous=sites.get(frame.center());
        var drones=new Drone[4];
        for (var pass:frame.passes()) {
            var old=previous!=null && previous.level==level && now-previous.start<1500?previous.drones[pass.lane()]:null;
            Vec3 to=hover(frame,pass);
            Vec3 from=old==null?to.add(0,4,0):old.to;
            var cargo=BuiltInRegistries.BLOCK.get(pass.material()).defaultBlockState();
            // A pass can span several welds, including across a gap in the hull.
            AABB bounds=new AABB(from,to).inflate(5,6,5);
            for (var point:pass.targets()) bounds=bounds.minmax(new AABB(point).inflate(1));
            drones[pass.lane()]=new Drone(pass,cargo,from,to,bounds);
        }
        sites.put(frame.center(),new Scene(level,now,frame,drones));
    }

    private static Vec3 hover(Frame frame,Pass pass) {
        var p=Vec3.atCenterOf(pass.targets().get(0));
        var delta=p.subtract(Vec3.atCenterOf(frame.center()));
        // Keep the four rotors apart when working on the centre seam.
        int sx=(pass.lane()&1)==0?-1:1,sz=pass.lane()<2?-1:1;
        for (int i=0;i<frame.turns();i++) { int tmp=sx;sx=-sz;sz=tmp; }
        return p.add(sx*max(0,1.94-abs(delta.x)),3.56+(pass.lane()%2)*.34,sz*max(0,1.86-abs(delta.z)));
    }

    static int progress(BlockPos center) {
        var scene=sites.get(center);
        return scene==null || scene.frame.total()==0 ? -1 : scene.frame.built()*10000/scene.frame.total();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { sites.clear(); }
    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) { sites.values().removeIf(s->s.level==event.getLevel()); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (sites.isEmpty() || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        long now=Util.getMillis();
        var mc=Minecraft.getInstance();
        var eye=event.getCamera().getPosition();
        var it=sites.values().iterator();
        while (it.hasNext()) {
            var scene=it.next();
            long age=now-scene.start;
            if (mc.level!=scene.level || age>6000) { it.remove(); continue; }
            if (age>scene.frame.ticks()*50L+300) continue;
            float phase=min(1,age/(scene.frame.ticks()*50f));
            for (var drone:scene.drones) {
                if (drone==null || !scene.level.hasChunkAt(drone.pass.targets().get(0))) continue;
                double distance=drone.bounds.distanceToSqr(eye);
                if (distance>112*112 || !event.getFrustum().isVisible(drone.bounds)) continue;
                draw(event.getPoseStack(),drone,eye,phase,(now%60_000)*.001f,scene.frame.turns(),distance<64*64);
            }
        }
    }

    private static void draw(PoseStack pose,Drone drone,Vec3 eye,float phase,float clock,int turns,boolean detail) {
        if (buffers==null) buffers=MultiBufferSource.immediate(new BufferBuilder(131072));
        var points=drone.pass.targets();
        int side=drone.pass.lane()&1;
        float travel=ease(phase,0,.81f);
        var pos=drone.from.lerp(drone.to,travel).add(0,.42*sin(PI*travel)+.078*sin(clock*4.2+drone.pass.lane()),0);
        float lower=ease(phase,.37f,.91f),release=ease(phase,.86f,1);
        var block=pos.add(0,-1.03,0).lerp(Vec3.atCenterOf(points.get(0)),lower);
        var offset=block.subtract(pos).lerp(new Vec3(0,-.8,0),release);
        float size=.62f+.37f*lower;
        pose.pushPose();
        try {
            pose.translate(pos.x-eye.x,pos.y-eye.y,pos.z-eye.z);
            var mesh=buffers.getBuffer(ClientHubFreightAtlas.steel());
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-90*turns));
            var local=offset.yRot((float)(PI*.5*turns));
            ClientHubBuilder.carrier(pose,mesh,side,clock,detail,(float)local.x,(float)local.y,(float)local.z,size,release);
            pose.popPose();
            var model=new ClientHubFreightModel(pose,mesh,side,-1,clock,detail);
            for (int i=0;i<points.size();i++) {
                var d=Vec3.atCenterOf(points.get(i)).subtract(pos);
                float sweep=(phase-.48f)*2*points.size()-i;
                ClientHubBuilder.guide(model,(float)d.x,(float)d.y,(float)d.z,clock,sweep,side,detail);
            }
            if (!drone.cargo.isAir() && !drone.cargo.hasBlockEntity() && phase<1) {
                pose.translate(block.x-pos.x-size*.5,block.y-pos.y-size*.5,block.z-pos.z-size*.5);
                pose.scale(size,size,size);
                Minecraft.getInstance().getBlockRenderer().renderSingleBlock(drone.cargo,pose,buffers,
                        LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            }
            buffers.endBatch();
        } finally { pose.popPose(); }
    }
}
