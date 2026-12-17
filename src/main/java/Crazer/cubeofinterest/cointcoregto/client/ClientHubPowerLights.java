package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.lang.Math.*;

/** Local emergency strips on exposed station lamps. Never edit block states or request chunks. */
final class ClientHubPowerLights {
    private static final int RANGE = 3;
    private static final List<ChunkPos> ORDER = new ArrayList<>();
    private static final Direction[] SIDES = Direction.values();
    private static final Map<Long,Column> columns = new HashMap<>();
    private static long nextSpark;

    private record Column(WeakReference<LevelChunk> chunk, List<Lamp> lamps) {}
    private record Lamp(BlockPos pos, BlockState state, int sector, float radius, int faces, boolean strip) {}

    static {
        for (int z=-RANGE;z<=RANGE;z++) for (int x=-RANGE;x<=RANGE;x++) ORDER.add(new ChunkPos(x,z));
        ORDER.sort(Comparator.comparingInt(p -> p.x*p.x+p.z*p.z));
    }

    private ClientHubPowerLights() {}

    static void clear() {
        columns.clear();
        nextSpark=0;
    }

    private static boolean lamp(BlockState state) {
        if (state.is(Blocks.SEA_LANTERN) || state.is(Blocks.OCHRE_FROGLIGHT)) return true;
        var key=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!key.getNamespace().equals(CointCoreGTO.MODID)) return false;
        return switch (key.getPath()) {
            case "orbit_cyan","orbit_amber","orbit_white","orbit_coolant","orbit_energy","orbit_plasma" -> true;
            default -> false; // lift labels, safety markers and signals stay lit
        };
    }

    static void tick(ClientLevel level, Vec3 eye, ClientHubCircuits.Frame frame) {
        int cx=(int)floor(eye.x/16), cz=(int)floor(eye.z/16);
        columns.keySet().removeIf(k -> abs(ChunkPos.getX(k)-cx)>RANGE || abs(ChunkPos.getZ(k)-cz)>RANGE);
        int budget=2;
        for (var delta:ORDER) {
            int x=cx+delta.x,z=cz+delta.z;
            long key=ChunkPos.asLong(x,z);
            var chunk=level.getChunkSource().getChunkNow(x,z);
            if (chunk==null) {
                columns.remove(key);
                continue;
            }
            var old=columns.get(key);
            if (old!=null && old.chunk.get()==chunk) continue;
            columns.remove(key);
            if (budget>0) {
                columns.put(key,scan(level,chunk));
                budget--;
            }
        }
        long tick=level.getGameTime();
        if (frame.launch()>=0 || tick<nextSpark) return;
        nextSpark=tick+44+level.random.nextInt(32);
        Lamp choice=null;
        int n=0;
        for (var column:columns.values()) for (var l:column.lamps) {
            if (!l.strip || HubStationSystems.lightsAt(l.sector,l.radius)<=frame.circuits() || !l.pos.closerToCenterThan(eye,17)
                    || l.pos.getY()<HubOrbitLift.DECK || level.random.nextInt(++n)!=0) continue;
            choice=l;
        }
        if (choice==null || !level.hasChunkAt(choice.pos) || level.getBlockState(choice.pos)!=choice.state) return;
        for (Direction side:SIDES) {
            if ((choice.faces & 1<<side.ordinal())==0) continue;
            var p=Vec3.atCenterOf(choice.pos).relative(side,.57);
            for (int i=0;i<4;i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK,p.x,p.y,p.z,
                    level.random.nextGaussian()*.065,-.04,level.random.nextGaussian()*.065);
            break;
        }
    }

    private static Column scan(ClientLevel level, LevelChunk chunk) {
        var lamps=new ArrayList<Lamp>();
        var next=new BlockPos.MutableBlockPos();
        int x0=chunk.getPos().getMinBlockX(), z0=chunk.getPos().getMinBlockZ();
        for (int y0=64;y0<176;y0+=16) {
            if (level.isOutsideBuildHeight(y0)) continue;
            var section=chunk.getSection(level.getSectionIndex(y0));
            if (section.hasOnlyAir() || !section.maybeHas(ClientHubPowerLights::lamp)) continue;
            for (int i=0;i<4096;i++) {
                int dx=i&15,dy=i>>8,dz=i>>4&15;
                var state=section.getBlockState(dx,dy,dz);
                if (!lamp(state)) continue;
                int x=x0+dx,y=y0+dy,z=z0+dz;
                if (ClientHubCircuits.safetyLight(x,y-HubOrbitLift.DECK+1,z)) continue;
                if (y>=HubOrbitLift.DECK && (abs(x)<=24 && abs(z)<=24 || abs(x-183)<=20 && abs(z)<=18)) continue;
                var pos=new BlockPos(x,y,z);
                int faces=0;
                for (var side:SIDES) {
                    next.setWithOffset(pos,side);
                    if (level.hasChunkAt(next) && !level.getBlockState(next).isSolidRender(level,next))
                        faces|=1<<side.ordinal();
                }
                if (faces!=0) lamps.add(new Lamp(pos,state,ClientHubCircuits.sector(x,z),ClientHubCircuits.waveDistance(x,z),
                        faces,(abs(x)+abs(z)+y)%4==0));
            }
        }
        return new Column(new WeakReference<>(chunk),lamps);
    }

    static void render(ClientLevel level, Vec3 eye, float partial, PoseStack pose, MultiBufferSource.BufferSource buffers) {
        var frame=ClientHubPower.frame();
        float t=(level.getGameTime()%72000+partial)/20;
        float pulse=(float)(.11+.87*pow(.5+.5*cos(t*2.35),2))*(1-frame.blackout());
        pose.pushPose();
        try {
            pose.translate(-eye.x,-eye.y,-eye.z);
            var matrix=pose.last().pose();
            var out=buffers.getBuffer(RenderType.debugQuads());
            for (var column:columns.values()) {
                var chunk=column.chunk.get();
                if (chunk==null || level.getChunkSource().getChunkNow(chunk.getPos().x,chunk.getPos().z)!=chunk) continue;
                for (var l:column.lamps) {
                    var p=l.pos;
                    double d=p.distToCenterSqr(eye);
                    if (d>=48*48 || chunk.getBlockState(p)!=l.state) continue;
                    float fade=min(1,(48-(float)sqrt(d))*.125f);
                    float dark=(1-frame.power(l.sector,l.radius))*fade;
                    float wave=frame.wave(l.radius)*fade;
                    if (dark<.01f && wave<.01f) continue;
                    boolean guide=p.getY()==HubOrbitLift.DECK-1;
                    float x=p.getX()+.5f,y=p.getY()+.5f,z=p.getZ()+.5f;
                    for (var side:SIDES) {
                        if ((l.faces & 1<<side.ordinal())==0 || (eye.x-x)*side.getStepX()+
                                (eye.y-y)*side.getStepY()+(eye.z-z)*side.getStepZ()<=.5) continue;
                        if (dark>.01f) panel(out,matrix,x,y,z,side,.503f,.5f,.5f,
                                (int)((guide?97:213)*dark)<<24|0x061020);
                        if (!guide && l.strip && dark*pulse>.03f) {
                            panel(out,matrix,x,y,z,side,.506f,.48f,.19f,(int)(85*dark*pulse)<<24|0xff220d);
                            panel(out,matrix,x,y,z,side,.509f,.35f,.052f,(int)(245*dark*pulse)<<24|0xff5738);
                        }
                        if (wave>.02f) panel(out,matrix,x,y,z,side,.512f,.5f,.5f,
                                (int)(210*wave)<<24|(x<0?0x71edff:0xffdc92));
                    }
                }
            }
            buffers.endBatch();
        } finally { pose.popPose(); }
    }

    private static void panel(VertexConsumer v, Matrix4f m, float x,float y,float z, Direction side,
                              float depth,float w,float h,int color) {
        int dx=side.getStepX(),dy=side.getStepY(),dz=side.getStepZ();
        x+=dx*depth; y+=dy*depth; z+=dz*depth;
        float a=dy!=0?w:dz*w,b=-dx*w,c=dy==0?h:0,e=-dy*h;
        v.vertex(m,x-a,y-c,z-b-e).color(color).endVertex();
        v.vertex(m,x+a,y-c,z+b-e).color(color).endVertex();
        v.vertex(m,x+a,y+c,z+b+e).color(color).endVertex();
        v.vertex(m,x-a,y+c,z-b+e).color(color).endVertex();
    }
}
