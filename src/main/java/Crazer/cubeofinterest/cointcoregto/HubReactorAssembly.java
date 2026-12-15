package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.Predicate;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreight.Anchor;

/** Cosmetic hints scoped to one installation. Ownership and the actual block are always authoritative. */
final class HubReactorAssembly {
    private static final int WINDOW=500;
    private final BitSet[] recent={new BitSet(),new BitSet()};
    private long window=-1, nextSpark;

    static BlockPos target(HubReactor service,HubReactorChain project,int side,Anchor anchor) {
        var plan=service.progress();
        // Legacy demo sites have no ownership mask. Never infer ownership from a matching block.
        if (anchor==null || side<0 || side>1 || !service.readyToMount() || plan==null || plan.site.paused()
                || HubReactorMount.stage(plan,plan.run,project)==null) return null;
        if (project==HubReactorChain.REACTOR && service.installation.dock(plan.run)!=null)
            return service.installation.weldTarget(service,side,anchor);
        if (service.architect.library.unavailable()) return null;
        var mount=service.architect.library.freightMount(plan.run,project);
        return mount==null ? null : mount.weldTarget(service,side,anchor);
    }

    // Two 25-second buckets cover the incoming flight without a timestamp per block.
    private void rotate(long tick) {
        long slot=tick/WINDOW;
        if (slot==window) return;
        recent[(int)(slot&1)].clear();
        if (slot!=window+1) recent[(int)((slot+1)&1)].clear();
        window=slot;
    }

    boolean mark(int index,long tick) {
        rotate(tick);
        recent[(int)(window&1)].set(index);
        if (tick<nextSpark) return false;
        nextSpark=tick+4;
        return true;
    }

    static void spark(ServerLevel level,BlockPos pos) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,pos.getX()+.5,pos.getY()+1.04,pos.getZ()+.5,
                6,.2,.08,.2,.055);
    }

    BlockPos find(HubReactor service,Anchor anchor,int side,BlockPos min,BlockPos max,BitSet owned,
                  IntFunction<BlockPos> position,IntFunction<BlockState> expected) {
        var level=service.server.overworld();
        var front=Direction.from2DDataValue(anchor.turns());
        return select(service.clock(),anchor,side,min,max,owned,position,face->{
            var state=expected.apply(face.index);
            if (state.isAir() || state.hasBlockEntity()) return false;
            for (int step=0;step<=Math.max(5,face.inset);step++) {
                var at=face.pos.relative(front,step);
                var chunk=level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
                if (chunk==null) return false;
                var actual=chunk.getBlockState(at);
                if (step==0 ? actual!=state : !actual.isAir()) return false;
            }
            return true;
        });
    }

    record Face(int index,BlockPos pos,int inset,int score) {}

    private static int depth(BlockPos p,BlockPos origin,Direction front) {
        return (p.getX()-origin.getX())*front.getStepX()+(p.getZ()-origin.getZ())*front.getStepZ();
    }

    // Project the owned mask onto the dock-facing wall. Query chunks for just a few finalists.
    BlockPos select(long tick,Anchor anchor,int side,BlockPos min,BlockPos max,BitSet owned,
                    IntFunction<BlockPos> position,Predicate<Face> visible) {
        if (owned.isEmpty()) return null;
        rotate(tick);
        var origin=anchor.center();
        var front=Direction.from2DDataValue(anchor.turns());
        var right=front.getCounterClockWise();
        int edge=Math.max(depth(min,origin,front),depth(max,origin,front));
        if (edge < -78 || edge > -3) return null;
        Face[] wall=new Face[35*64];
        for (int i=owned.nextSetBit(0);i>=0;i=owned.nextSetBit(i+1)) {
            var p=position.apply(i);
            if (p==null) continue;
            int y=p.getY()-origin.getY(), z=depth(p,origin,front), inset=edge-z;
            if (y<0 || y>63 || z < -78 || z > -15 || inset<0 || inset>12) continue;
            int x=depth(p,origin,right)*(side==0?-1:1);
            if (x<2 || x>36) continue;
            // The rear bulkhead masks the bottom three rows immediately behind each pit.
            if (y<3 && z>=-17 && Math.abs(x-8)<=4) continue;
            int index=35*y+x-2;
            if (wall[index]!=null && wall[index].inset<=inset) continue;
            int bonus=recent[0].get(i) || recent[1].get(i) ? 1024 : 0;
            wall[index]=new Face(i,p,inset,bonus+3*y-5*Math.abs(x-8)-3*inset);
        }
        return Arrays.stream(wall).filter(Objects::nonNull).sorted(Comparator.comparingInt(Face::score).reversed())
                .limit(24).filter(visible).map(Face::pos).findFirst().orElse(null);
    }
}
