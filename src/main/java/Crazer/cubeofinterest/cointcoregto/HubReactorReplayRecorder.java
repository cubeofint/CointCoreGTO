package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.Phase;
import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.MAX_MS;
import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.timed;

/** Lives with the installation's SavedData. Work continues when the archive database is down. */
final class HubReactorReplayRecorder {
    private static final int STEP=200, DEMO_TAIL=3000;
    private static final String KEY="ConstructionHistory";
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger("CointCoreGTO:ConstructionHistory");
    record Pending(UUID run,HubReactorReplay clip) {}
    private final ArrayDeque<Pending> pending=new ArrayDeque<>();
    private final ArrayList<HubReactorBuildView> frames=new ArrayList<>();
    private long start,lastSample,activity,closedAt;
    private UUID run;
    private boolean disabled;

    Pending pending() { return pending.peek(); }
    void saved(Pending entry) { if (entry==pending.peek()) pending.remove(); }

    private HubReactorBuildView last() { return frames.get(frames.size()-1); }
    private static boolean same(HubReactorBuildView a,HubReactorBuildView b) {
        return a.built()==b.built() && a.targets().equals(b.targets()) && a.phase()==b.phase()
                && a.normal()==b.normal() && a.expert()==b.expert() && a.funded()==b.funded()
                && a.normalSupply().equals(b.normalSupply()) && a.expertSupply().equals(b.expertSupply())
                && a.owned().equals(b.owned());
    }

    private void append(HubReactorBuildView v) {
        if (!frames.isEmpty() && v.now()==last().now()) frames.set(frames.size()-1,v);
        else frames.add(v);
    }

    private long deadline() {
        return (last().demo()?start:HubReactorShift.at(start).start())+MAX_MS;
    }

    private void finish(long when) {
        long end=Math.min(deadline(),Math.max(start+1,when));
        if (last().built()>frames.get(0).built()) {
            append(timed(last(),end,true));
            var clip=new HubReactorReplay(start,(int)(end-start),frames);
            if (pending.size()>=8) LOG.warn("Archive queue full, skipping shift {}",start);
            else pending.add(new Pending(run,clip));
        }
        closedAt=end;
        frames.clear();
        run=null;
    }

    /** Null denotes an interruption. Do not extrapolate motion through a hub restart or a database outage. */
    boolean sample(UUID current,HubReactorShift clock,HubReactorBuildView v) {
        long now=clock.now();
        if (now<=0 || now<lastSample) return false;
        boolean dirty=false;
        if (run!=null) {
            if (now-lastSample>1000 && last().phase()==Phase.BUILDING) {
                lastSample=Math.min(deadline(),lastSample+STEP);
                append(timed(last(),lastSample,true));
                dirty=true;
            }
            boolean lostSite=v!=null && (!run.equals(current) || v.layout()!=last().layout()
                    || v.demo()!=last().demo() || v.phase()==Phase.REMOVING);
            if (lostSite || now>=deadline()) {
                // Include landings between the last regular sample and the closing tick.
                if (!lostSite && v!=null && now-deadline()<1000)
                    append(timed(v,deadline(),true));
                finish(now);
                dirty=true;
            }
        }
        if (v==null || v.parts().isEmpty() || v.phase()==Phase.REMOVING || !v.demo() && !clock.open())
            return dirty;
        if (run==null) {
            if (current==null || v.phase()!=Phase.BUILDING || v.targets().equals(HubReactorBuildView.IDLE)) return dirty;
            run=current;
            start=v.demo() || closedAt>clock.start()?now:clock.start();
            activity=lastSample=now;
            if (now>start) append(timed(v,start,true));
            append(v);
            return true;
        }
        if (now-lastSample<STEP) return dirty;
        lastSample=now;
        if (v.built()!=last().built() || v.phase()==Phase.BUILDING && !v.targets().equals(HubReactorBuildView.IDLE))
            activity=now;
        if (!same(last(),v)) {
            append(v);
            dirty=true;
        }
        if (v.demo() && now-activity>=DEMO_TAIL) {
            finish(now);
            dirty=true;
        }
        return dirty;
    }

    void tick(HubReactorWorldSite site,HubReactor core,boolean changing) {
        if (disabled) return;
        try {
            var clock=core.shift;
            var plan=core.progress();
            if (run==null && (!site.bound() || plan==null || !plan.site.demo() && !clock.open())) return;
            if (run!=null && clock.now()-lastSample<STEP && clock.now()<deadline()) return;
            var view=plan!=null && !changing && core.fresh()?site.buildView(plan,clock):null;
            if (sample(plan==null?null:plan.run,clock,view)) site.setDirty();
        } catch (RuntimeException error) {
            disabled=true;
            LOG.warn("Suspending construction recording for this server session",error);
        }
    }

    private static CompoundTag pack(UUID id,HubReactorReplay clip) {
        CompoundTag tag=new CompoundTag();
        tag.putUUID("Run",id);
        tag.putByteArray("Tape",clip.encode());
        return tag;
    }

    void save(CompoundTag parent) {
        if (run==null && pending.isEmpty() && closedAt==0) return;
        CompoundTag history=new CompoundTag();
        history.putLong("ClosedAt",closedAt);
        ListTag queue=new ListTag();
        for (var entry:pending) {
            try { queue.add(pack(entry.run(),entry.clip())); }
            catch (IllegalArgumentException ex) { LOG.warn("Skipping oversized replay checkpoint",ex); }
        }
        history.put("Queue",queue);
        if (!disabled && run!=null) {
            try {
                history.put("Active",pack(run,new HubReactorReplay(start,MAX_MS,frames)));
                history.putLong("Sample",lastSample);
                history.putLong("Activity",activity);
            } catch (IllegalArgumentException ex) { LOG.warn("Skipping invalid active recording",ex); }
        }
        parent.put(KEY,history);
    }

    void load(CompoundTag parent) {
        if (!parent.contains(KEY)) return;
        var history=parent.getCompound(KEY);
        closedAt=history.getLong("ClosedAt");
        var queue=history.getList("Queue",Tag.TAG_COMPOUND);
        for (int i=0;i<Math.min(8,queue.size());i++) {
            var tag=queue.getCompound(i);
            try { pending.add(new Pending(tag.getUUID("Run"),HubReactorReplay.decode(tag.getByteArray("Tape")))); }
            catch (RuntimeException ex) { LOG.warn("Unreadable queued construction recording",ex); }
        }
        if (!history.contains("Active")) return;
        try {
            var tag=history.getCompound("Active");
            var clip=HubReactorReplay.decode(tag.getByteArray("Tape"));
            start=clip.summary().start();
            lastSample=history.getLong("Sample");
            activity=history.getLong("Activity");
            if (lastSample<clip.at(MAX_MS).now() || lastSample>start+MAX_MS || activity<start || activity>lastSample)
                throw new IllegalArgumentException("Invalid checkpoint clock");
            run=tag.getUUID("Run");
            frames.addAll(clip.frames());
        } catch (RuntimeException ex) {
            start=lastSample=activity=0;
            LOG.warn("Unreadable active construction recording",ex);
        }
    }
}
