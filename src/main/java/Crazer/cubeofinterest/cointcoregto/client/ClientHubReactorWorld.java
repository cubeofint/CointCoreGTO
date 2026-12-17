package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorLaunch;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.State;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import static java.lang.Math.*;

/** The moving parts occupy the open chamber of the hub structure. No entities or block entities. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientHubReactorWorld {
    private static final int CYAN = 0xff54e5ff, AMBER = 0xffffb85d, ICE = 0xffe6f6ff;
    private static final int N = 48;
    private static final float[] X = new float[N+1], Y = new float[N+1];
    static {
        for (int i = 0; i <= N; i++) {
            X[i] = (float)cos(i*2*PI/N);
            Y[i] = (float)sin(i*2*PI/N);
        }
    }

    private record Scene(Connection connection, ClientLevel level, State state, long received, long ignition) {}
    private static Scene scene;
    private static MultiBufferSource.BufferSource buffers;

    public static void receive(Connection connection, State state) {
        if (connection != ClientHub.connection()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (!state.active() || level == null || level.dimension() != Level.OVERWORLD) {
            scene = null;
            return;
        }
        long now = Util.getMillis(), start = now - state.launch();
        // Keep turning smoothly after the server clock saturates at the end of the show.
        if (state.launch() >= 0 && scene != null && scene.connection == connection && scene.level == level
                && scene.state.center().equals(state.center()) && scene.state.layout()==state.layout() && scene.state.launch() >= 0
                && (abs(start-scene.ignition) < 200 || state.launch() >= HubReactorLaunch.DURATION
                    && now-scene.ignition >= HubReactorLaunch.DURATION-200)) start = scene.ignition;
        scene = new Scene(connection, level, state, now, start);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (scene != null && (event.getConnection() == null || event.getConnection() == scene.connection)) scene = null;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel && scene != null && event.getLevel() == scene.level) scene = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || scene == null) return;
        long now = Util.getMillis();
        var mc = Minecraft.getInstance();
        if (scene.level != mc.level || scene.connection != ClientHub.connection() || !scene.connection.isConnected()
                || now-scene.received > 12_000) {
            scene = null;
            return;
        }
        State s = scene.state;
        var center = s.center();
        var eye = event.getCamera().getPosition();
        double x = center.getX()+.5, y = center.getY()+s.coreY()+.5, z = center.getZ()+.5;
        double distance=eye.distanceToSqr(x,y,z);
        boolean ceremony=s.built() && s.launch()>=0 && now-scene.ignition<HubReactorLaunch.DURATION;
        int reach=ceremony?max(36,s.radius()+3):s.radius()+2;
        double roof=center.getY()+s.height();
        if (distance > 160*160 || !mc.level.hasChunkAt(center)) return;
        var offset=ClientHubBoards.pose(HubStationBoard.REACTOR);
        boolean visible=event.getFrustum().isVisible(new AABB(x-reach,center.getY()-1,z-reach,
                    x+reach,roof+(ceremony?66:1),z+reach));
        if (!visible && (offset.equals(HubStationBoard.Pose.DEFAULT) || distance>=96*96)) return;

        if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(65536));
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(x-eye.x, y-eye.y, z-eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(-90*s.turns()));
            float seconds = !s.built() || s.launch() < 0 ? 0 : (now-scene.ignition)/1000f;
            float clock = (now % 60000) * (float)(PI/30000);
            var model = new ClientHubReactorWorld(pose, buffers.getBuffer(RenderType.debugQuads()),s);
            if (visible && !s.built() && !ClientHubHorizon.project(s,pose.last().pose(),event.getProjectionMatrix(),now))
                model.blueprint(s,clock);
            int total = s.normal()+s.expert();
            if (visible && s.built() && total >= 18000) model.core(seconds,clock,.53f+.47f*smooth((total-18000)/2000f),distance < 70*70);
            if (visible && ceremony) model.ignition(seconds);
            double front = switch (s.turns()) {
                case 1 -> x-eye.x;
                case 2 -> z-eye.z;
                case 3 -> eye.x-x;
                default -> eye.z-z;
            };
            if (distance < 96*96 && (abs(front)>s.radius()+1.65 || !offset.equals(HubStationBoard.Pose.DEFAULT))) {
                int turns=s.turns()+(front<0?2:0);
                pose.mulPose(Axis.YP.rotationDegrees(90*s.turns()));
                pose.translate(offset.x()/10d,offset.y()/10d,offset.z()/10d);
                pose.mulPose(Axis.YP.rotationDegrees(-90*turns));
                pose.translate(0,model.foot+(model.aurora?8:6),model.outer+1.58);
                pose.mulPose(Axis.YP.rotationDegrees(offset.yaw()));
                double bearing=offset.angle()-turns*PI/2;
                double side=(eye.x-x-offset.x()/10d)*sin(bearing)+(eye.z-z-offset.z()/10d)*cos(bearing)
                        -(model.outer+1.58)*cos(offset.angle());
                if (side<0) pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.scale(offset.factor(),offset.factor(),offset.factor());
                model.plate(s,seconds,mc.font);
            }
            buffers.endBatch();
        } finally {
            pose.popPose();
        }
    }

    private final PoseStack pose;
    private final VertexConsumer mesh;
    private final boolean aurora;
    private final float top,foot,outer;

    private ClientHubReactorWorld(PoseStack pose, VertexConsumer mesh,State state) {
        this(pose, mesh, state.height(), state.coreY(), state.radius());
    }

    private ClientHubReactorWorld(PoseStack pose, VertexConsumer mesh, int height, int coreY, int radius) {
        this.pose = pose;
        this.mesh = mesh;
        aurora=height==HubReactorAurora.HEIGHT;
        top=height-coreY-.5f;
        foot=-coreY;
        outer=radius;
    }

    static void previewCore(PoseStack pose, VertexConsumer mesh, int height, int coreY, int radius, long elapsed, boolean near) {
        var renderer = new ClientHubReactorWorld(pose, mesh, height, coreY, radius);
        renderer.core(24+elapsed/1000f, (elapsed%60000)*(float)(PI/30000), 1f, near);
    }

    private static float smooth(float k) {
        k = min(1,max(0,k));
        return k*k*(3-2*k);
    }

    private static int alpha(int color, float a) {
        return color & 0x00ffffff | (int)(255*min(1,max(0,a))) << 24;
    }

    private static final Vector3f POSITION = new Vector3f();

    private void vertex(float x, float y, float z, int color) {
        pose.last().pose().transformPosition(x,y,z,POSITION);
        mesh.vertex(POSITION.x,POSITION.y,POSITION.z).color(color).endVertex();
    }

    // Center at the bearing axis. Each half of the blueprint fades with its own server's progress.
    private void blueprint(State state, float clock) {
        float scan = -18+37*(clock*6/(float)(2*PI)%1);
        for (int side = -1; side <= 1; side += 2) {
            float k = (side < 0 ? state.normal() : state.expert())/10000f;
            int color = side < 0 ? CYAN : AMBER;
            int outline = alpha(color,(.77f+.08f*(float)sin(26*clock))*(1-smooth(k)));
            if ((outline >>> 24) == 0) continue;
            pose.pushPose();
            pose.scale(side,1,1);
            if (aurora) {
                auroraOutline(clock,outline,alpha(color,.78f*(1-k)));
                pose.popPose();
                continue;
            }
            frame(-19,15.55f,outline);
            frame(-17,13.55f,outline);
            frame(-15,14.55f,outline);
            frame(-9,12.55f,outline);
            frame(9,12.55f,outline);
            frame(15,14.55f,outline);
            frame(20,2,outline);
            for (int dir = -1; dir <= 1; dir += 2) {
                line(11,-18,dir*9,11,15,dir*9,outline);
                line(11,15,dir*9,1,20,dir*2,outline);
            }
            line(14,-18,0,14,15,0,outline);
            frame(scan,min(14,2+(20-scan)*2.4f),alpha(color,.78f*(1-k)));
            pose.popPose();
        }
    }

    // Trace the two independent solenoids and four swept load paths. Leave
    // the north/south gallery clear so spectators can see the assembly drones.
    private void auroraOutline(float clock,int outline,int beam) {
        frame(foot,outer+.55f,outline);
        frame(foot+2,22.55f,outline);
        frame(-21,19.5f,outline);
        frame(-14,18.55f,outline);
        frame(13,18.55f,outline);
        frame(19,19.5f,outline);
        frame(27,12.5f,outline);
        frame(top-.5f,1.3f,outline);
        for (int dir=-1;dir<=1;dir+=2) {
            for (int y=-16;y<16;y+=4) {
                float a=y*y/32f,b=(y+4)*(y+4)/32f;
                line(22.5f-a,y,dir*(11+a/3),22.5f-b,y+4,dir*(11+b/3),outline);
            }
            line(14,19,dir*6,10,27,dir*4,outline);
            line(10,27,dir*4,1,top-.5f,dir,outline);
        }
        for (int i=0;i<N;i+=2) {
            for (int x=16;x<=22;x+=6)
                line(x,9.5f*X[i],9.5f*Y[i],x,9.5f*X[i+2],9.5f*Y[i+2],outline);
            if (i%6==0) line(16,9.5f*X[i],9.5f*Y[i],22,9.5f*X[i],9.5f*Y[i],outline);
        }
        float scan=foot+(top-.5f-foot)*(clock*6/(float)(2*PI)%1);
        frame(scan,scan<=19?min(outer,19.5f+max(0,5-abs(scan)*.42f)):max(1.3f,19.5f-(scan-19)*1.71f),beam);
    }

    private void frame(float y, float r, int color) {
        float l = r*.4f;
        line(r,y,-l,r,y,l,color);
        for (int dir = -1; dir <= 1; dir += 2) {
            line(0,y,r*dir,l,y,r*dir,color);
            line(l,y,r*dir,r,y,l*dir,color);
        }
    }

    // Two crossed strips keep a fine, readable line from all viewing angles.
    private void line(float x, float y, float z, float u, float v, float w, int c) {
        for (int axis = 0; axis < 2; axis++) {
            boolean alongX = y == v && abs(x-u) > abs(z-w);
            float dx = axis == 0 && !alongX ? .093f : 0;
            float dy = axis == 1 && y == v ? .093f : 0;
            float dz = (axis == 1 && y != v || axis == 0 && alongX) ? .093f : 0;
            vertex(x-dx,y-dy,z-dz,c); vertex(u-dx,v-dy,w-dz,c);
            vertex(u+dx,v+dy,w+dz,c); vertex(x+dx,y+dy,z+dz,c);
        }
    }

    // Phase is absolute so spectators who arrive late see the same wave and beam.
    // Rotate the winding plane once. Positive local Z now follows the tower axis.
    private void ignition(float t) {
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        float rise=smooth(t/9.6f), power=smooth(t/1.5f)*smooth((12-t)/2.8f);
        float y=foot+1+(top-foot-.5f)*rise;
        if (power>0) {
            halo(outer+1.6f,y,.23f,power,0xffb3fff4);
            halo(outer+1.6f,y-1.25f,.095f,.58f*power,ICE);
            // Travelling charge along the eight external bus bars.
            for (int i=0;i<N;i+=6) {
                float a=(outer+1.78f)*X[i], b=(outer+1.78f)*Y[i];
                float tail=max(foot+1,y-8);
                for(int sign=-1;sign<=1;sign+=2) {
                    float dx=-Y[i]*.48f*sign,dy=X[i]*.48f*sign;
                    vertex(a,b,y,alpha(ICE,power)); vertex(a+dx,b+dy,y,0x009bfff2);
                    vertex(a+dx,b+dy,tail,0x009bfff2); vertex(a,b,tail,0x009bfff2);
                }
            }
        }
        float gather=smooth((t-8)/4.85f), flare=smooth((t-12.65f)/.55f);
        float charge=smooth((t-7.5f)/2.5f)*smooth((14.7f-t)/1.65f);
        if (charge>0) {
            for(int j=0;j<3;j++) {
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotation((j==1?-1:1)*(.18f*t+gather*1.7f)));
                float r=2.3f+(outer-1-j*2.7f)*(1-gather), h=top+.5f+j*1.2f;
                halo(r,h,.12f,charge*.7f,ICE);
                for(int i=0;i<N;i+=4)
                    band(i,2,r+.15f,h,r+.84f,h,alpha(0xff9af5ed,charge));
                pose.popPose();
            }
        }
        float beam=flare*smooth((23-t)/4);
        if (beam>0) {
            float peak=1-smooth((t-13.25f)/1.8f);
            float radius=(.59f+.86f*peak+.07f*Mth.sin(t*5))*beam;
            float peakY=top+65*smooth((t-12.88f)/1.2f);
            for (int i=0;i<N;i+=3) {
                band(i,3,radius,top-.06f,radius*.48f,peakY,alpha(ICE,.96f*beam));
                for (int j=1;j<=4;j++) {
                    float r=radius*(1+j*.68f);
                    band(i,3,r,top-.06f,r*.54f,peakY,alpha(0xff82f8ff,beam*.32f/j));
                }
            }
            for (int j=0;j<3;j++) {
                float p=(t-12.95f-j*1.08f)/4.1f;
                if (p>0 && p<1) {
                    halo(2+29*p,top+.6f+7*p,.26f,beam*(1-p*p),j==1?ICE:0xff9efff7);
                    halo(3+6*p,top+.5f+45*p,.18f,beam*(1-p),ICE);
                }
            }
            // A fan of bright fragments follows ballistic arcs and fades above the roof.
            for (int i=0;i<N;i++) {
                float age=t-13.1f-(i%4)*1.13f;
                if (age<=0 || age>=4.2f) continue;
                float v=10.4f+(i*7%11)*.72f, speed=2.5f+(i*5%7)*.53f;
                float r=age*speed, h=top+.5f+age*(v-2.55f*age);
                float tail=max(0,age-.16f), back=tail*speed, low=top+.5f+tail*(v-2.55f*tail);
                float w=.095f;
                int c=alpha(i%3==0?0xffffeabe:ICE,beam*smooth((4.2f-age)/2));
                vertex(r*X[i]-w*Y[i],r*Y[i]+w*X[i],h,c);
                vertex(r*X[i]+w*Y[i],r*Y[i]-w*X[i],h,c);
                vertex(back*X[i]+w*Y[i],back*Y[i]-w*X[i],low,alpha(c,0));
                vertex(back*X[i]-w*Y[i],back*Y[i]+w*X[i],low,alpha(c,0));
            }
        }
        pose.popPose();
    }

    private void halo(float r,float h,float w,float strength,int tint) {
        for (int i=0;i<N;i++) {
            band(i,1,r-w,h,r+w,h,alpha(tint,strength));
            band(i,1,r,h-w,r,h+w,alpha(ICE,strength));
            for(int side=-1;side<=1;side+=2) {
                float height=h+side*w*5;
                int c=alpha(tint,strength*.46f);
                vertex(r*X[i],r*Y[i],h,c); vertex(r*X[i+1],r*Y[i+1],h,c);
                vertex(r*X[i+1],r*Y[i+1],height,alpha(tint,0)); vertex(r*X[i],r*Y[i],height,alpha(tint,0));
            }
        }
    }

    // Same milestones as the GUI broadcast: power, acceleration, charge, ignition and steady state.
    private void core(float t, float clock, float size, boolean near) {
        float power = smooth(t/4), charge = smooth((t-8)/5), burn = smooth((t-12.65f)/.55f);
        float flare = burn*(1-smooth((t-13.2f)/1.8f));
        float surge = flare + .46f*smooth((t-16)/2)*smooth((Mth.sin(clock*9)-.77f)/.23f);
        float spin = max(0,t-4);
        // Integral of a ramp to constant speed, so a late join needs no animation simulation.
        float angle = spin < 4 ? .19f*spin*spin : 1.52f*(spin-2);
        float radius = .88f+.42f*power+.77f*charge+.32f*surge+.045f*Mth.sin(clock*18);
        // The largest clamp and its luminous wake terminate just inside R=10.
        float scale=aurora?1.46f:1f;
        if (aurora && power>0) transverse(clock,power,charge,surge,near);
        pose.pushPose();
        pose.scale(size*scale,size*scale,size*scale);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(.23f*angle+clock));
        star(radius,clock,charge,surge,near);
        pose.popPose();

        for (int tier = 0; tier < 3; tier++) {
            pose.pushPose();
            float speed = tier == 1 ? -.78f : tier == 0 ? 1 : .53f;
            pose.mulPose(Axis.YP.rotation(.57f*(tier-1)+angle*speed*.27f));
            pose.mulPose(Axis.XP.rotation((tier-1)*.92f+.35f+.25f*(float)sin(clock*5+tier)));
            pose.mulPose(Axis.ZP.rotation(tier*.72f+angle*speed));
            float orbit = 3.42f+tier*1.51f;
            winding(orbit,power,charge,clock*22+tier*2,near);
            if (charge > 0) {
                for (int side = 0; side < 2; side++) {
                    float phase = clock*(13+tier)+tier*2.7f+side*(float)PI;
                    float arc = charge*min(1,surge+smooth((Mth.sin(phase)-.42f)/.58f));
                    if (arc < .03f) continue;
                    pose.pushPose();
                    pose.mulPose(Axis.ZP.rotationDegrees((tier-1)*45+side*180));
                    discharge(radius,orbit-.32f,side == 0 ? AMBER : CYAN,phase,arc,near);
                    pose.popPose();
                }
            }
            pose.popPose();
        }
        if (power > 0) {
            pose.mulPose(Axis.XP.rotationDegrees(90));
            // After the quarter turn local +Z points down. Aurora's top and
            // bottom injector faces are one block asymmetric about the core.
            float down=(aurora?11.5f/scale:8.48f)*power;
            float up=(aurora?12.5f/scale:8.48f)*power;
            for (int i = 0; i < N; i += 3) {
                int paint = X[i]+X[i+3] < 0 ? CYAN : AMBER;
                float r = .11f+.17f*burn+.42f*surge;
                band(i,3,r,-up,r,down,alpha(ICE,.88f*power));
                band(i,3,r*2,-up,r*2,down,alpha(paint,.21f*power));
                if (t > 13 && t < 15) {
                    float wave = 2+5*(t-13)/2;
                    band(i,3,wave,0,wave+.3f,0,alpha(paint,flare));
                }
            }
            for (int dir = -1; dir <= 1; dir += 2) {
                float length=dir>0?down:-up;
                helix(length,clock*12,power,CYAN,near);
                helix(length,clock*12+(float)PI,power,AMBER,near);
            }
        }
        pose.popPose();
    }

    // Both side solenoids inject toward the star, each in its server's colour.
    // The pulses follow the same absolute phase even when drawn at a lower LOD.
    private void transverse(float clock,float power,float charge,float surge,boolean near) {
        float nozzle=11.5f;
        float end=nozzle-(nozzle-1.6f)*power;
        float radius=.10f+.12f*charge+.19f*surge;
        int step=near?3:6;
        for (int dir=-1;dir<=1;dir+=2) {
            int tint=dir<0?CYAN:AMBER;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90*dir));
            pose.mulPose(Axis.ZP.rotation(clock*dir*13));
            for (int i=0;i<N;i+=step) {
                band(i,step,radius,nozzle,radius*.45f,end,alpha(ICE,power*.85f));
                band(i,step,radius*2.7f,nozzle,radius*1.6f,end,alpha(tint,power*.4f));
                if (i%12<6) band(i,step,1.58f,nozzle-.14f,1.8f,nozzle-.14f,alpha(tint,power));
            }
            if (near) {
                for (int lane=0;lane<3;lane++) {
                    float phase=clock*17+lane*(float)(2*PI/3);
                    for (int i=0;i<16;i++) {
                        float a=i/16f,b=(i+1)/16f;
                        float z=nozzle+(end-nozzle)*a,w=nozzle+(end-nozzle)*b;
                        float u=phase+dir*6*a,v=phase+dir*6*b;
                        float r=1.55f-.99f*a,p=1.55f-.99f*b;
                        float light=.48f+.5f*Mth.cos(clock*29-9*a);
                        int hot=alpha(FastColor.ARGB32.lerp(light,tint,ICE),power*(.35f+.55f*light));
                        vertex(r*Mth.cos(u),r*Mth.sin(u),z,hot);
                        vertex(p*Mth.cos(v),p*Mth.sin(v),w,hot);
                        vertex((p+.28f)*Mth.cos(v),(p+.28f)*Mth.sin(v),w,alpha(tint,0));
                        vertex((r+.28f)*Mth.cos(u),(r+.28f)*Mth.sin(u),z,alpha(tint,0));
                    }
                }
            }
            pose.popPose();
        }
    }

    // Render-thread scratch space for two consecutive latitude rows. Both poles share one
    // colour and position across all longitudes. No texture seams or per-particle allocation.
    private static final float[] SX = new float[2*N], SY = new float[2*N], SZ = new float[2*N];
    private static final int[] TINT = new int[2*N];

    private void star(float radius, float clock, float charge, float surge, boolean near) {
        // Transform the eye direction back into the rotating stellar frame for limb brightening.
        var m = pose.last().pose();
        float ex = -(m.m00()*m.m30()+m.m01()*m.m31()+m.m02()*m.m32());
        float ey = -(m.m10()*m.m30()+m.m11()*m.m31()+m.m12()*m.m32());
        float ez = -(m.m20()*m.m30()+m.m21()*m.m31()+m.m22()*m.m32());
        float inv = 1/(float)sqrt(ex*ex+ey*ey+ez*ez+.00001f);
        ex *= inv;
        ey *= inv;
        ez *= inv;
        // The photosphere and two soft volumes of ionised gas all have real depth.
        for (int layer = 0; layer <= 2; layer++) {
            int step = layer == 0 ? (near ? 1 : 2) : (near ? 2 : 3);
            int lat = layer == 0 && near ? 2 : 3;
            int row = 0;
            for (int j = -N/4; j <= N/4; j += lat) {
                int p = (N+j)%N;
                for (int i = 0; i < N; i += step) {
                    float x = X[p]*X[i], y = Y[p], z = X[p]*Y[i];
                    float facing = abs(x*ex+y*ey+z*ez);
                    float stream = Mth.sin(4*x-3*z+2*y+clock*7);
                    float warm = smooth(.5f+.9f*x+.36f*stream-.32f*y);
                    float r;
                    int tint;
                    if (layer == 0) {
                        // Fold several moving waves into bright filaments and darker convection cells.
                        float curl = Mth.sin(7*y+4*z+2.3f*stream-clock*12);
                        float cells = .59f*curl+.41f*Mth.sin(9*x+5*y-6*z+clock*9+1.6f*curl);
                        float ridge = 1-abs(cells);
                        float heat = min(1,.12f+.74f*ridge*ridge+.19f*(1-facing)+.24f*surge);
                        int base = FastColor.ARGB32.lerp(warm,0xff123fbd,0xffcc381c);
                        int fire = FastColor.ARGB32.lerp(warm,0xff30e6ff,0xffffad27);
                        tint = FastColor.ARGB32.lerp(smooth(heat/.64f),base,fire);
                        tint = FastColor.ARGB32.lerp(smooth((heat-.55f)/.45f),tint,0xfffff8dd);
                        r = radius*(.955f+.083f*ridge+.023f*stream);
                    } else {
                        float glow = layer == 1 ? 1.3f : 1.88f;
                        // Fade both the outer silhouette and the centre so the star retains contrast.
                        float edge = 4*facing*facing*(1-facing*facing);
                        float density = layer == 1 ? .29f*edge*edge : .105f*edge;
                        int gas = FastColor.ARGB32.lerp(warm,0xff32baff,0xffff8c26);
                        tint = alpha(gas,density*(.63f+.37f*charge+.38f*surge));
                        r = radius*(glow+.032f*stream+.14f*surge);
                    }
                    int v = row+i;
                    SX[v] = r*x;
                    SY[v] = r*y;
                    SZ[v] = r*z;
                    TINT[v] = tint;
                }
                if (j > -N/4) {
                    for (int i = 0; i < N; i += step) {
                        int next = (i+step)%N;
                        point(row+i);
                        point(row+next);
                        point(N-row+next);
                        point(N-row+i);
                    }
                }
                row = N-row;
            }
        }
    }

    private void point(int i) {
        vertex(SX[i],SY[i],SZ[i],TINT[i]);
    }

    // A pulsing, curved plasma bridge in the moving frame of a winding, rooted at one clamp.
    private void discharge(float radius, float orbit, int tint, float phase, float power, boolean near) {
        float x = radius*.86f, y = 0, z = 0;
        int n = near ? 14 : 8;
        int hot = alpha(FastColor.ARGB32.lerp(.46f,tint,ICE),power);
        for (int i = 1; i <= n; i++) {
            float u = (float)i/n;
            float arch = Mth.sin((float)PI*u);
            float a = radius*.86f*(1-u)+orbit*u;
            float b = arch*(.61f+.17f*Mth.sin(phase*5+13*u));
            float c = arch*(.39f*Mth.sin(phase*3+7*u)+.1f*Mth.sin(phase*7+21*u));
            float w = (.07f+.07f*power)*(.7f+.54f*arch);
            // Crossed ribbons taper out to the gas colour, visible from every side of the chamber.
            for (int dir = -1; dir <= 1; dir += 2) {
                float v = w*dir;
                vertex(x,y,z,hot); vertex(a,b,c,hot);
                vertex(a,b+v,c,alpha(tint,0)); vertex(x,y+v,z,alpha(tint,0));
                if (near) {
                    vertex(x,y,z,hot); vertex(a,b,c,hot);
                    vertex(a,b,c+v,alpha(tint,0)); vertex(x,y,z+v,alpha(tint,0));
                }
            }
            x = a;
            y = b;
            z = c;
        }
    }

    // Counter-wound streams link the two nozzles to the poles of the star.
    private void helix(float length, float phase, float power, int color, boolean near) {
        int n = near ? 22 : 12;
        float x = 0, y = 0, z = 0;
        int c = 0;
        for (int i = 0; i <= n; i++) {
            float u = (float)i/n;
            float turn = phase+u*7.8f, r = .61f+.68f*u;
            float a = r*Mth.cos(turn), b = r*Mth.sin(turn), depth = length*u;
            float light = .55f+.4f*Mth.sin(phase*2+u*11);
            int next = alpha(color,power*light);
            if (i > 0) {
                vertex(x,y,z,c); vertex(a,b,depth,next);
                vertex(a*1.23f,b*1.23f,depth,alpha(color,0)); vertex(x*1.23f,y*1.23f,z,alpha(color,0));
            }
            x = a;
            y = b;
            z = depth;
            c = next;
        }
    }

    private void winding(float radius, float power, float charge, float phase,boolean near) {
        float inner = radius-.32f;
        for (int i = 0; i < N; i+=near?1:2) {
            boolean brace = i%6 == 0;
            float z = brace ? .28f : .155f;
            float outer = radius+(brace ? .22f : 0);
            int color = i >= 12 && i < 36 ? CYAN : AMBER;
            int panel = brace ? 0xff9caeca : (i%6 == 1 ? 0xff1a2e47 : 0xff385070);
            float streak = smooth((Mth.cos(phase-i*(float)(4*PI/N))-.45f)/.55f);
            int light = FastColor.ARGB32.lerp(power,0xff647894,FastColor.ARGB32.lerp(.73f*streak,color,ICE));
            if (!near) {
                // Skip small end caps and transparent seams when the winding
                // is seen from across the hub. Keep both faces and the rim.
                band(i,2,inner,z,radius,z,brace?panel:light);
                band(i,2,inner,-z,radius,-z,brace?panel:light);
                band(i,2,radius,-z,radius,z,light);
                continue;
            }
            for (int face = -1; face <= 1; face += 2) {
                float h = z*face;
                band(i,1,inner,h,outer,h,panel);
                if (!brace) band(i,1,inner+.06f,h*1.12f,inner+.185f,h*1.12f,light);
            }
            band(i,1,inner,-z,inner,z,0xff152641);
            band(i,1,outer,-z,outer,z,brace ? 0xff425977 : light);
            if (brace) {
                cap(i,inner,outer,z);
                cap(i+1,inner,outer,z);
            } else if (charge > 0) {
                float tail = outer+.2f+.18f*streak;
                int glow = alpha(color,charge*(.31f+.46f*streak));
                vertex(outer*X[i],outer*Y[i],0,glow);
                vertex(outer*X[i+1],outer*Y[i+1],0,glow);
                vertex(tail*X[i+1],tail*Y[i+1],0,alpha(color,0));
                vertex(tail*X[i],tail*Y[i],0,alpha(color,0));
            }
        }
    }

    private void cap(int i, float a, float b, float z) {
        vertex(a*X[i],a*Y[i],-z,0xff425977); vertex(b*X[i],b*Y[i],-z,0xff425977);
        vertex(b*X[i],b*Y[i], z,0xff425977); vertex(a*X[i],a*Y[i], z,0xff425977);
    }

    private void band(int i, int step, float r, float z, float end, float depth, int tint) {
        int j = i+step;
        vertex(r*X[i],r*Y[i],z,tint); vertex(r*X[j],r*Y[j],z,tint);
        vertex(end*X[j],end*Y[j],depth,tint); vertex(end*X[i],end*Y[i],depth,tint);
    }

    private void plate(State s, float t, Font font) {
        float scale=aurora?.084f:.067f;
        pose.scale(scale,-scale,scale);
        rect(-96,-26,96,26,0,0xec09182d);
        rect(-96,-26,-95,26,.1f,CYAN);
        rect(95,-26,96,26,.1f,AMBER);
        for (int i = 0; i < 2; i++) {
            int left = -87+90*i, amount = i == 0 ? s.normal() : s.expert();
            rect(left,5,left+84,7,.1f,0xff284368);
            if (amount > 0) rect(left,5,left+84*amount/10000f,7,.2f,i == 0 ? CYAN : AMBER);
        }
        buffers.endBatch();
        int installed=ClientHubConstruction.progress(s.center());
        String phase = s.paused() ? "Пауза" : s.occupied() ? "Площадка занята" :
                !s.built() && installed>=0 ? "Монтаж "+percent(installed) :
                !s.built() && s.normal()+s.expert()==20000 ? "Монтаж" : !s.built() ? percent((s.normal()+s.expert())/2)
                : t >= 13 ? "Ядро запущено" : s.launch() >= 0 ? "Запуск" : "Готов к запуску";
        label(font,"РЕАКТОР   ·   "+phase,0,-20,176,1.24f,ICE);
        label(font,"Normal  "+percent(s.normal()),-45,-6,82,1,CYAN);
        label(font,"Expert  "+percent(s.expert()),45,-6,82,1,AMBER);
        label(font,s.normal()+s.expert()==0 ? "Сбор материалов  ·  /project" : "ПКМ по блоку  ·  /project",0,13,176,1,0xffc7dcf2);
    }

    private static String percent(int p) {
        return p/100+(p%100 >= 10 ? ","+p/10%10 : "")+"%";
    }

    private void rect(float x, float y, float u, float v, float z, int c) {
        vertex(x,y,z,c); vertex(u,y,z,c);
        vertex(u,v,z,c); vertex(x,v,z,c);
    }

    private void label(Font font, String text, int x, int y, int width, float scale, int tint) {
        var label = Component.literal(text).withStyle(scale > 1 ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int pixels = max(1,font.width(label));
        scale = min(scale,width/(float)pixels);
        pose.pushPose();
        pose.translate(x,y,.4f);
        pose.scale(scale,scale,1);
        font.drawInBatch(label,-pixels/2f,0,tint,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
