package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.*;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.Connection;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientHubReactorMotion {
    private record Scene(long revision,Asset asset,HubReactorMotion motion,ClientHubReactorMotionModel renderer,ClientHubReactorEvents events){}
    private static final Map<UUID,Scene> models=new HashMap<>();
    private static List<Live> live=List.of();
    private static ClientLevel level;
    private static Connection connection;
    private static MultiBufferSource.BufferSource buffers;

    public static void receive(Connection sender,Object packet){
        var mc=Minecraft.getInstance();
        if(sender!=ClientHub.connection() || !sender.isConnected() || mc.level==null || mc.level.dimension()!=Level.OVERWORLD)return;
        if(level!=mc.level || connection!=sender)clear();
        level=mc.level;connection=sender;
        if(packet instanceof Asset a){
            if(a.editing()){
                if(mc.screen instanceof ClientHubReactorStudio studio)studio.accept(a);
                return;
            }
            ClientHubReactorMotionModel model=new ClientHubReactorMotionModel(a);
            try {
                var motion=HubReactorMotionCodec.decode(a.bytes());
                model.prepare(motion);
                var old=models.put(a.id(),new Scene(a.revision(),a,motion,model,
                        motion.clips().stream().anyMatch(c->!c.events().isEmpty())?new ClientHubReactorEvents():null));
                if(old!=null)old.renderer.close();
            } catch(IllegalArgumentException ex){
                model.close();
                org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:Motion").warn("Invalid scene {}",a.id(),ex);
            }
        }else if(packet instanceof Nearby nearby){
            live=nearby.sites();
            models.entrySet().removeIf(e->{
                if(live.stream().anyMatch(s->s.id().equals(e.getKey()) && s.revision()==e.getValue().revision))return false;
                e.getValue().renderer.close();return true;
            });
        }
    }
    private static void clear(){
        live=List.of();level=null;connection=null;
        models.values().forEach(s->s.renderer.close());models.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        if(event.getConnection()==null || event.getConnection()==connection)clear();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel()==level)clear();}

    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END || live.isEmpty())return;
        var mc=Minecraft.getInstance();
        if(level==null || level!=mc.level || connection!=ClientHub.connection() || mc.isPaused())return;
        for(var site:live){
            var s=models.get(site.id());
            if(s==null || s.revision!=site.revision() || s.events==null)continue;
            s.events.tick(level,site,s.asset,s.motion,!(mc.screen instanceof ClientHubReactorStudio) && level.hasChunkAt(site.center()));
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || live.isEmpty())return;
        if(level!=Minecraft.getInstance().level || connection!=ClientHub.connection() || !connection.isConnected()){clear();return;}
        var eye=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        for(var site:live){
            var s=models.get(site.id());
            if(s==null || s.revision!=site.revision() || eye.distanceToSqr(site.center().getCenter())>144*144
                    || !level.hasChunkAt(site.center()) || !event.getFrustum().isVisible(new net.minecraft.world.phys.AABB(site.center()).inflate(96)))continue;
            if(buffers==null)buffers=MultiBufferSource.immediate(new BufferBuilder(131072));
            var sz=s.asset.layout();int turns=site.turns();
            int w=turns%2==0?sz.width():sz.depth(),d=turns%2==0?sz.depth():sz.width();
            var center=site.center();
            if(!HubReactorSequence.first(s.motion,site.phase()))continue;
            long elapsed=(level.getGameTime()-site.epoch())*50+(long)(event.getPartialTick()*50);
            var frame=HubReactorSequence.sample(s.motion,site.phase(),elapsed);
            pose.pushPose();
            try {
                pose.translate(center.getX()+(w%2)*.5-eye.x,center.getY()+.5-eye.y,center.getZ()+(d%2)*.5-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-90*turns));
                pose.translate(-(sz.width()-1)*.5,0,-(sz.depth()-1)*.5);
                var transforms=ClientHubReactorMotionModel.matrices(s.motion,frame);
                s.renderer.draw(pose,buffers,s.motion,transforms,false);
                if(s.events!=null)ClientHubReactorEvents.draw(pose.last().pose(),buffers,s.motion,transforms,site.phase(),elapsed);
            }finally{pose.popPose();buffers.endBatch();}
        }
    }
}
