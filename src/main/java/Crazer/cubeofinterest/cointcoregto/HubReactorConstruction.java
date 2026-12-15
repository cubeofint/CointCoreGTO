package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

import static Crazer.cubeofinterest.cointcoregto.HubReactorConstructionNetwork.*;

/** A build pass is a promise to try, never a reservation. Only successful world edits survive a restart. */
final class HubReactorConstruction {
    static final int DURATION=HubReactorShift.WINDOW_SECONDS*20;
    private static final int PASS_LIMIT=48;
    private static final int MIN_FLIGHT=6, MAX_FLIGHT=20, LANDING_MARGIN=5;
    private static final int FLAGS=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** Work in blueprint coordinates. Preserve the stable bit indices used for ownership and removal. */
    static final class Route {
        final int total;
        int ticks;
        private final boolean demo;
        private final int demoSteps;
        private final int[][] lanes=new int[4][];
        private final int[] demoCarry=new int[4], batch=new int[4];
        private final double[] credit=new double[4];
        private final BitSet[] ready=new BitSet[4];
        private boolean started;

        Route(int size,BitSet animated,BlockPos center,int turns,IntFunction<BlockPos> position) {
            this(size,animated,center,turns,position,true);
        }

        Route(int size,BitSet animated,BlockPos center,int turns,IntFunction<BlockPos> position,boolean demo) {
            total=size-animated.cardinality();
            this.demo=demo;
            ticks=total<=(PASS_LIMIT-4)*(DURATION/10)?10:MIN_FLIGHT;
            demoSteps=DURATION/ticks;
            long[] order=new long[total];
            int[] counts=new int[4];
            int n=0;
            for (int i=0;i<size;i++) {
                if (animated.get(i)) continue;
                var p=position.apply(i).subtract(center);
                var local=HubReactorFreight.Anchor.offset(BlockPos.ZERO,(4-turns)&3,p.getX(),p.getZ());
                int x=local.getX(),z=local.getZ(),y=p.getY();
                int lane=(x>=0?1:0)+(z>=0?2:0);
                // Sweep adjacent rows in opposite directions and return along the next course.
                int row=(y&1)==0?Math.abs(x):32-Math.abs(x);
                int along=((x+y)&1)==0?Math.abs(z):32-Math.abs(z);
                int key=(((lane*64+y)*33+row)*33+along);
                order[n++]=((long)key<<32)|i;
                counts[lane]++;
            }
            Arrays.sort(order);
            int at=0;
            for (int lane=0;lane<4;lane++) {
                lanes[lane]=new int[counts[lane]];
                ready[lane]=new BitSet(counts[lane]);
                for (int j=0;j<counts[lane];j++) lanes[lane][j]=(int)order[at++];
            }
        }

        void refresh(BitSet owned,IntPredicate earned) {
            for (int lane=0;lane<4;lane++) {
                var row=lanes[lane];
                ready[lane].clear();
                for (int j=0;j<row.length;j++)
                    if (!owned.get(row[j]) && earned.test(row[j])) ready[lane].set(j);
            }
        }

        boolean hasWork() {
            for (var lane:ready) if (!lane.isEmpty()) return true;
            return false;
        }

        /** Spread only the outstanding funded blocks over the time left on the hub clock. */
        boolean schedule(long remainingMs) {
            if (demo) return true;
            int untilClose=(int)(remainingMs/50);
            if (untilClose<=MIN_FLIGHT) return false;
            // Aim five ticks early, but allow a delayed last flight to use that margin.
            int time=Math.max(MIN_FLIGHT,untilClose-LANDING_MARGIN);
            int left=0;
            for (int lane=0;lane<4;lane++) {
                batch[lane]=ready[lane].cardinality();
                left+=batch[lane];
            }
            // Slower flights keep the four drones visible on lightly funded shifts.
            // Reserve one rounding slot per lane even for late deliveries and large templates.
            int capacity=PASS_LIMIT-lanes.length;
            int required=left<=PASS_LIMIT?1:(left+capacity-1)/capacity;
            int interval=left<lanes.length*(time/10)?MAX_FLIGHT:left<=capacity*(time/10)?10:MIN_FLIGHT;
            int flights=Math.max((time+MAX_FLIGHT-1)/MAX_FLIGHT,time/interval);
            ticks=flights<required?MIN_FLIGHT:time/flights;
            // Use the actual fraction of time consumed, including incomplete intervals.
            // Repeatedly rounding down the remaining flight count would front-load deliveries.
            double slots=Math.max(required,Math.min((double)time/ticks,time/MIN_FLIGHT));
            for (int lane=0;lane<4;lane++) {
                int n=batch[lane];
                if (n==0) continue;
                credit[lane]+=(double)n/slots;
                int amount=(int)credit[lane];
                credit[lane]-=amount;
                // Sparse lanes may skip a flight. Keep a last block for the closing pass.
                if (!started && n>1) amount=Math.max(1,amount);
                batch[lane]=slots==1?n:Math.min(n-1,amount);
            }
            started=true;
            return true;
        }

        int[] take(int lane) {
            var bits=ready[lane];
            int at=bits.nextSetBit(0);
            if (at<0) return new int[0];
            // Unscheduled demos keep their original, immediately available build speed.
            if (demo) {
                demoCarry[lane]+=Math.max(demoSteps,lanes[lane].length);
                batch[lane]=demoCarry[lane]/demoSteps;
                demoCarry[lane]%=demoSteps;
            }
            int[] result=new int[batch[lane]];
            int n=0;
            while (at>=0 && n<result.length) {
                result[n++]=lanes[lane][at];
                bits.clear(at);
                at=bits.nextSetBit(at+1);
            }
            return n==result.length?result:Arrays.copyOf(result,n);
        }
    }

    private final Route route;
    private final BlockPos center;
    private final int turns;
    private final AABB bounds;
    private final BitSet owned;
    private final IntFunction<BlockPos> position;
    private final IntFunction<BlockState> state;
    private final IntPredicate earned;
    private final HubReactorAssembly assembly;
    private final int[] pending=new int[PASS_LIMIT];
    private final int[] droneTargets=new int[4];
    private int count;
    private boolean refresh=true;
    private String obstruction="";
    private long due;
    boolean occupied;
    String issue="";

    HubReactorConstruction(int size,BitSet animated,BlockPos center,int turns,AABB bounds,BitSet owned,
                           IntFunction<BlockPos> position,IntFunction<BlockState> state,IntPredicate earned,
                           HubReactorAssembly assembly,boolean demo) {
        this.center=center;
        this.turns=turns;
        this.bounds=bounds;
        this.owned=owned;
        this.position=position;
        this.state=state;
        this.earned=earned;
        this.assembly=assembly;
        route=new Route(size,animated,center,turns,position,demo);
    }

    void suppliesChanged() { refresh=true; }

    void suspend() {
        count=0;
        due=0;
        refresh=true;
        occupied=false;
        issue=obstruction="";
    }

    boolean busy() { return count>0 || occupied || refresh || route.hasWork(); }
    boolean flying() { return count>0; }
    List<Integer> targets() {
        return flying()?List.of(droneTargets[0],droneTargets[1],droneTargets[2],droneTargets[3])
                :HubReactorBuildView.IDLE;
    }
    long due() { return due; }

    private void refreshRoute() {
        if (refresh) {
            route.refresh(owned,earned);
            refresh=false;
        }
    }

    /** Called only with a fresh project and all chunks loaded. Recheck the whole site on touch-down. */
    boolean advance(ServerLevel level,long tick,long remainingMs) {
        if (tick<due) return false;
        // A complete site or an unfunded course must never ask a visitor to move.
        if (count==0) {
            refreshRoute();
            if (!route.hasWork()) {
                occupied=false;
                issue="";
                return false;
            }
        }
        var inside=level.getEntitiesOfClass(LivingEntity.class,bounds,e->e.isAlive() && !e.isSpectator());
        occupied=!inside.isEmpty();
        if (occupied) {
            issue="Освободи площадку · "+inside.get(0).blockPosition().toShortString();
            for (var entity:inside) if (entity instanceof ServerPlayer player)
                player.displayClientMessage(Component.literal("Выйди за границы площадки, чтобы продолжить монтаж."),true);
            if (count>0) send(level,new Frame(center,turns,route.ticks,owned.cardinality(),route.total,List.of()));
            count=0;
            refresh=true;
            due=tick+20;
            return false;
        }
        boolean edited=false;
        for (int n=0;n<count;n++) {
            int i=pending[n];
            if (owned.get(i) || !earned.test(i)) continue;
            var pos=position.apply(i);
            var expected=state.apply(i);
            if (expected.isAir() || expected.hasBlockEntity() || !level.isEmptyBlock(pos) || level.getBlockEntity(pos)!=null
                    || !level.getEntities((Entity)null,new AABB(pos),e->e.isAlive() && !e.isSpectator()).isEmpty()) {
                obstruction="Занято "+pos.toShortString();
                continue;
            }
            if (level.setBlock(pos,expected,FLAGS)) {
                owned.set(i);
                edited=true;
                if (assembly.mark(i,tick)) HubReactorAssembly.spark(level,pos);
            } else obstruction="Не удалось поставить "+pos.toShortString();
        }
        boolean finishedPass=count!=0;
        count=0;
        // A pending pass may land until closing. Never advertise a new one across the boundary.
        refreshRoute();
        if (!route.schedule(remainingMs)) {
            if (finishedPass) send(level,new Frame(center,turns,route.ticks,owned.cardinality(),route.total,List.of()));
            due=tick+route.ticks;
            return edited;
        }
        var passes=new ArrayList<Pass>(4);
        Arrays.fill(droneTargets,-1);
        for (int lane=0;lane<4;lane++) {
            int[] indices=route.take(lane);
            var points=new ArrayList<BlockPos>(indices.length);
            int start=count;
            for (int i:indices) {
                var pos=position.apply(i);
                if (!level.isEmptyBlock(pos) || level.getBlockEntity(pos)!=null) {
                    obstruction="Занято "+pos.toShortString();
                    continue;
                }
                pending[count++]=i;
                points.add(pos);
            }
            if (!points.isEmpty()) {
                droneTargets[lane]=pending[start];
                passes.add(new Pass(lane,BuiltInRegistries.BLOCK.getKey(state.apply(pending[start]).getBlock()),List.copyOf(points)));
            }
        }
        issue=obstruction;
        if (count==0) obstruction="";
        due=tick+route.ticks;
        if (finishedPass || count>0)
            send(level,new Frame(center,turns,route.ticks,owned.cardinality(),route.total,List.copyOf(passes)));
        return edited;
    }
}
