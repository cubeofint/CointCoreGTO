package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubObservatory;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Flight;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Job;
import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Port;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.ASSEMBLY;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.DURATION;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.FINALE;

/** Hub scenery only. A container here never contains real items or interacts with a world. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubFreight {
    private static final int CYAN=0xffabe0db, AMBER=0xffead5a9;
    private static MultiBufferSource.BufferSource buffers;
    private static Scene scene;
    private record Scene(Connection connection,ClientLevel level,long received,Pad normal,Pad expert,long finale) {}

    private static final class Assembly {
        final long start;
        final Job job;
        final BlockPos joint;
        final AABB bounds;
        int previous;

        Assembly(Port port,Job job,long now) {
            this.job=job;
            start=now-job.elapsed();
            previous=job.elapsed();
            var forward=Direction.from2DDataValue(port.turns());
            joint=job.stand()?port.center().relative(forward,-14).above(4):
                    port.center().relative(forward,job.z()).relative(forward.getCounterClockWise(),job.x()).above(job.y());
            bounds=new AABB(port.center(),joint).inflate(4,7,4);
        }

        void sound(ClientLevel level,long now) {
            int at=(int)(now-start), from=previous;
            previous=at;
            if (at-from>500 || !level.hasChunkAt(joint)) return;
            var effect=from<6240 && at>=6240 ? SoundEvents.FIRE_EXTINGUISH :
                    from<7970 && at>=7970 ? SoundEvents.IRON_TRAPDOOR_CLOSE : null;
            if (effect!=null) level.playLocalSound(joint.getX()+.5,joint.getY()+.5,joint.getZ()+.5,
                    effect,SoundSource.BLOCKS,.24f,at<7900?1.64f:1.04f,false);
        }
    }

    private static final class Pad {
        final Port port;
        final long start;
        final String heading, sender, payload;
        final ClientHubBoardData.Cargo cargo;
        Assembly assembly;
        int previous;
        Pad(Port port,long now) {
            this.port=port;
            Flight f=port.flight();
            previous=f==null ? -1 : f.elapsed();
            start=now-previous;
            if (f==null) {
                heading=sender=payload="";
                cargo=ClientHubBoardData.Cargo.IDLE;
            } else {
                heading=switch (f.mode()) {
                    case LIVE -> "ГРУЗОВОЙ РЕЙС №"+f.id();
                    case PREVIEW -> "ПРОБНЫЙ РЕЙС";
                    case REPLAY -> "ПОВТОР РЕЙСА №"+f.id();
                };
                sender=(f.player().isBlank()?"Участник проекта":f.player())+(f.more()==0?"":"  ·  ещё "+f.more());
                String quantity=String.format(Locale.ROOT,"%,d",f.amount()).replace(',', ' ');
                payload=quantity+" × "+ClientHubReactorCatalog.entry(f.resource()).name();
                cargo=new ClientHubBoardData.Cargo(payload,start,f.mode());
            }
        }

        static Pad sync(Pad old,Port port,Job job,long now) {
            Pad pad=crane(old,port,now);
            if (pad==null) return null;
            var last=old==null?null:old.assembly;
            if (job==null) pad.assembly=null;
            else if (last!=null && old.port.center().equals(port.center()) && old.port.turns()==port.turns()
                    && last.job.x()==job.x() && last.job.y()==job.y() && last.job.z()==job.z()
                    && Math.abs(now-last.start-job.elapsed())<450) pad.assembly=last;
            else pad.assembly=new Assembly(port,job,now);
            return pad;
        }

        private static Pad crane(Pad old,Port port,long now) {
            if (port==null) return null;
            if (old!=null) {
                Port p=old.port;
                if (p.equals(port) && port.flight()==null) return old;
                var a=p.flight();
                var b=port.flight();
                if (a!=null && b!=null && a.id()==b.id() && a.mode()==b.mode() && p.center().equals(port.center())
                        && p.turns()==port.turns() && p.project().equals(port.project())
                        && Math.abs(now-old.start-b.elapsed())<450) return old;
            }
            return new Pad(port,now);
        }

        void sound(ClientLevel level,long now) {
            if (assembly!=null && now-assembly.start<ASSEMBLY) assembly.sound(level,now);
            if (port.flight()==null || previous>=DURATION) return;
            int at=(int)(now-start), from=previous;
            previous=at;
            if (at-from>500) return;
            var pos=port.center();
            if (!level.hasChunkAt(pos)) return;
            from-=HubReactorDispatch.LAND;
            at-=HubReactorDispatch.LAND;
            var sound=from< -70 && at>= -70 ? SoundEvents.PISTON_EXTEND :
                    from<3970 && at>=3970 ? SoundEvents.IRON_TRAPDOOR_OPEN :
                    from<5450 && at>=5450 ? SoundEvents.PISTON_CONTRACT :
                    from<10950 && at>=10950 ? SoundEvents.ANVIL_PLACE : null;
            if (sound!=null) {
                var point=at<10000 ? pos : pos.relative(net.minecraft.core.Direction.from2DDataValue(port.turns()+2),14);
                level.playLocalSound(point.getX()+.5,point.getY()+2,point.getZ()+.5,sound,
                        SoundSource.BLOCKS,.38f,at<10000?.75f:1.28f,false);
            }
        }

    }

    // Same live arrival path as the outside sky, from the optical axis of the observatory.
    static Vector3f sighting(int side,long now) {
        if (scene==null || scene.connection!=ClientHub.connection() || scene.level!=Minecraft.getInstance().level
                || now-scene.received>12_000) return null;
        Pad pad=side==0?scene.normal:scene.expert;
        if (pad==null || pad.port.flight()==null) return null;
        float age=(now-pad.start)*.001f;
        if (age<0 || age>=ClientHubApproach.LAND) return null;
        var pos=pad.port.center();
        var delta=new Vector3f((float)(pos.getX()+.5-HubObservatory.X),(float)(pos.getY()-HubObservatory.PIVOT),
                (float)(pos.getZ()+.5-HubObservatory.Z));
        return new ClientHubApproach(side,pad.port.turns(),delta,512).point(age,new Vector3f());
    }

    static ClientHubBoardData.Cargo cargo(boolean expert,long now) {
        if (scene==null || scene.connection!=ClientHub.connection() || scene.level!=Minecraft.getInstance().level
                || now-scene.received>12_000) return ClientHubBoardData.Cargo.NONE;
        Pad pad=expert?scene.expert:scene.normal;
        return pad==null?ClientHubBoardData.Cargo.NONE:pad.cargo;
    }

    private static void clear() {
        scene=null;
        Crazer.cubeofinterest.cointcoregto.HubDockCollision.receive(null,null);
    }

    public static void receive(Connection connection,Frame frame) {
        if (connection==null || connection!=ClientHub.connection()) return;
        var level=Minecraft.getInstance().level;
        if (level==null || level.dimension()!=Level.OVERWORLD || frame.normal()==null && frame.expert()==null) {
            clear();
            return;
        }
        Crazer.cubeofinterest.cointcoregto.HubDockCollision.receive(level,frame);
        long now=Util.getMillis();
        boolean same=scene!=null && scene.connection==connection && scene.level==level;
        long start=frame.finale()<0?-1:now-frame.finale();
        if (start>=0 && same && scene.finale>=0 && Math.abs(start-scene.finale)<450) start=scene.finale;
        else if (frame.finale()>=0 && frame.finale()<500) {
            var port=frame.normal()!=null?frame.normal():frame.expert();
            var pos=port.center();
            if (level.hasChunkAt(pos)) level.playLocalSound(pos.getX()+.5,pos.getY()+3,pos.getZ()+.5,
                    SoundEvents.BEACON_ACTIVATE,SoundSource.BLOCKS,.58f,1.24f,false);
        }
        scene=new Scene(connection,level,now,Pad.sync(same?scene.normal:null,frame.normal(),frame.normalJob(),now),
                Pad.sync(same?scene.expert:null,frame.expert(),frame.expertJob(),now),start);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (scene!=null && (event.getConnection()==null || scene.connection==event.getConnection())) clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (scene!=null && scene.level==event.getLevel()) clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || scene==null) return;
        long now=Util.getMillis();
        if (scene.level!=Minecraft.getInstance().level || scene.connection!=ClientHub.connection()
                || !scene.connection.isConnected() || now-scene.received>12_000) {
            clear();
            return;
        }
        if (scene.normal!=null) scene.normal.sound(scene.level,now);
        if (scene.expert!=null) scene.expert.sound(scene.level,now);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (scene==null || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || scene.level!=Minecraft.getInstance().level) return;
        long now=Util.getMillis();
        var normal=draw(event,scene.normal,0,now);
        var expert=draw(event,scene.expert,1,now);
        if (normal!=null && expert!=null && normal.overlaps(expert)) {
            if (normal.depth()<=expert.depth()) expert=null;
            else normal=null;
        }
        if (normal!=null) label(event.getPoseStack(),normal);
        if (expert!=null) label(event.getPoseStack(),expert);
    }

    // Camera-facing signs share a projection. Compare their extents after dividing
    // by depth so changing GUI scale, aspect ratio or FOV requires no special case.
    private record Label(Matrix4f matrix,Pad pad,int side,float age,float scale) {
        float depth() { return -matrix.m32(); }

        boolean overlaps(Label other) {
            float a=1/depth(), b=1/other.depth();
            float size=scale*a+other.scale*b;
            return Math.abs(matrix.m30()*a-other.matrix.m30()*b)<118*size
                    && Math.abs(matrix.m31()*a-other.matrix.m31()*b)<27*size;
        }
    }

    private static Label draw(RenderLevelStageEvent event,Pad pad,int side,long now) {
        if (pad==null) return null;
        var p=pad.port;
        var pos=p.center();
        var camera=event.getCamera();
        var eye=camera.getPosition();
        double x=pos.getX()+.5,y=pos.getY(),z=pos.getZ()+.5;
        double distance=eye.distanceToSqr(x,y+5,z);
        var worker=pad.assembly;
        boolean active=worker!=null && now-worker.start<ASSEMBLY;
        boolean dock=distance<=144*144 && event.getFrustum().isVisible(new AABB(x-18,y-1,z-18,x+18,y+50,z+18));
        boolean work=active && worker.bounds.distanceToSqr(eye)<=112*112 && event.getFrustum().isVisible(worker.bounds);
        float elapsed=pad.port.flight()==null || now-pad.start>=DURATION ? -1 : (now-pad.start)/1000f;
        float age=ClientHubFreightModel.craneTime(elapsed);
        boolean incoming=elapsed>=0 && elapsed<ClientHubApproach.LAND && HubOrbitLift.station(scene.level);
        // The planet or capsule can be in view even with the pad outside the frustum or chunk range.
        if (incoming) {
            var delta=new Vector3f((float)(x-eye.x),(float)(y-eye.y),(float)(z-eye.z));
            approach(event,new ClientHubApproach(side,p.turns(),delta,range(event)),elapsed);
        }
        if ((!dock && !work) || !scene.level.hasChunkAt(pos)) return null;
        if (buffers==null) buffers=MultiBufferSource.immediate(new BufferBuilder(262144));
        var pose=event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(x-eye.x,y-eye.y,z-eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(-90*p.turns()));
            var mesh=buffers.getBuffer(ClientHubFreightAtlas.steel());
            if (dock) new ClientHubFreightModel(pose,mesh,side,age,(now%600_000)*.001f,distance<66*66).draw(incoming);
            if (work) {
                var job=worker.job;
                ClientHubBuilder.draw(pose,mesh,side,(now-worker.start)*.001f,job.x(),
                        job.stand()?ClientHubBuilder.TEST_HEIGHT:job.y()+.5f,
                        job.stand()?ClientHubBuilder.BENCH:job.z()+.5f,worker.bounds.distanceToSqr(eye)<64*64);
            } else if (dock) ClientHubBuilder.draw(pose,mesh,side,-1,0,0,0,false);
            if (dock && scene.finale>=0 && now-scene.finale<FINALE)
                ClientHubBuilder.finale(pose,mesh,side,(now-scene.finale)*.001f);
            buffers.endBatch();
            if (dock && age>=0 && age<19 && distance<84*84 && (!incoming || elapsed>=ClientHubApproach.VERTICAL)) {
                float cargoZ=ClientHubFreightModel.freightZ(age);
                float lift=incoming?ClientHubApproach.lift(elapsed):ClientHubFreightModel.altitude(age);
                float labelY=Math.max(12.65f,8.35f+lift);
                pose.translate(0,labelY,cargoZ+1.82);
                pose.mulPose(Axis.YP.rotationDegrees(90*p.turns()));
                pose.mulPose(camera.rotation());
                float scale=(float)Math.min(.041,Math.max(.019,Math.sqrt(distance)*.0024));
                pose.scale(-scale,-scale,scale);
                var matrix=pose.last().pose();
                if (matrix.m32()<-.1f) return new Label(new Matrix4f(matrix),pad,side,age,scale);
            }
            return null;
        } finally {
            pose.popPose();
        }
    }

    private static float range(RenderLevelStageEvent event) {
        float far=event.getProjectionMatrix().perspectiveFar();
        return far>0?Math.min(640,far*.8f):384;
    }

    private static void approach(RenderLevelStageEvent event,ClientHubApproach path,float age) {
        if (buffers==null) buffers=MultiBufferSource.immediate(new BufferBuilder(262144));
        var pose=event.getPoseStack();
        float start=RenderSystem.getShaderFogStart(), end=RenderSystem.getShaderFogEnd();
        // Keep depth testing against the station. Only the distant part is beyond terrain fog.
        float space=1-ClientHubFreightModel.ease(age,ClientHubApproach.VERTICAL,ClientHubApproach.LAND);
        try {
            RenderSystem.setShaderFogStart(start+space*720);
            RenderSystem.setShaderFogEnd(end+space*720);
            path.vessel(pose,buffers.getBuffer(ClientHubFreightAtlas.steel()),age);
            buffers.endBatch();
        } finally {
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
        }
        if (age>=ClientHubApproach.ENGINES_OFF) return;
        var shader=RenderSystem.getShader();
        try {
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var out=Tesselator.getInstance().getBuilder();
            out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            path.wake(out,pose.last().pose(),age);
            BufferUploader.drawWithShader(out.end());
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.setShader(()->shader);
        }
    }

    private static void label(PoseStack pose,Label label) {
        pose.pushPose();
        try {
            pose.last().pose().set(label.matrix);
            var pad=label.pad;
            int side=label.side;
            float age=label.age;
            int color=side==0?CYAN:AMBER;
            String phase=age<5?"Прибытие":age<7.8?"Отстыковка":age<10.5?"Подъём":age<14.5?"Перевозка":"Приём груза";
            var font=Minecraft.getInstance().font;
            var board=buffers.getBuffer(RenderType.debugQuads());
            panel(pose,board,-116,-25,116,24,0xd8151819);
            panel(pose,board,-116,-25,116,-24,color);
            buffers.endBatch();
            line(pose,font,pad.heading,-21,color);
            line(pose,font,(side==0?"Normal":"Expert")+" · "+pad.sender,-10,0xffffffff);
            line(pose,font,pad.payload,1,0xfff0eee7);
            line(pose,font,phase+"  /  "+pad.port.project(),12,color);
            buffers.endBatch();
        } finally {
            pose.popPose();
        }
    }

    private static void panel(PoseStack pose,VertexConsumer mesh,int x,int y,int r,int b,int color) {
        var m=pose.last().pose();
        mesh.vertex(m,x,y,0).color(color).endVertex();
        mesh.vertex(m,x,b,0).color(color).endVertex();
        mesh.vertex(m,r,b,0).color(color).endVertex();
        mesh.vertex(m,r,y,0).color(color).endVertex();
    }

    private static void line(PoseStack pose,Font font,String text,int y,int color) {
        if (font.width(text)>218) text=font.plainSubstrByWidth(text,207)+"…";
        pose.pushPose();
        pose.translate(0,0,-.08);
        font.drawInBatch(text,-font.width(text)/2f,y,color,false,pose.last().pose(),buffers,
                Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
