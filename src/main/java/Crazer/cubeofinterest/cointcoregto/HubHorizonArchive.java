package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.HubHorizon.*;

/** Independent of the dismountable site. Only finished, non-demo installations become monuments. */
final class HubHorizonArchive extends SavedData {
    static final String FILE="coint_horizon_archive";
    private static final Roll PENDING=new Roll(List.of(),List.of(),"",Map.of());
    record Roll(List<Entry> engineers, List<Entry> teams, String first, Map<UUID,Personal> people) {}

    static final class Ledger {
        final UUID id;
        final long[] starts=new long[PHASES], ends=new long[PHASES];
        int started, finished;
        String last="";
        Roll roll=PENDING;

        Ledger(UUID id) { this.id=id; }

        // A pre-existing build tells us which phases are present, never when they happened.
        boolean observe(int mask, int completed, long now, boolean baseline) {
            if ((started|mask)==started && completed<=finished) return false;
            if (!baseline) for (int i=0;i<PHASES;i++) {
                int bit=1<<i;
                if ((mask&bit)!=0 && (started&bit)==0) starts[i]=now;
                if (i>=finished && i<completed) ends[i]=now;
            }
            started|=mask;
            finished=Math.max(finished,completed);
            return true;
        }

        Season page(UUID viewer) {
            var dates=new ArrayList<Period>(PHASES);
            for (int i=0;i<PHASES;i++) dates.add(new Period(starts[i],ends[i]));
            return new Season(id,dates,roll.engineers,roll.teams,roll.first,last,
                    roll.people.getOrDefault(viewer,EMPTY),roll!=PENDING);
        }

        CompoundTag save(boolean sealed) {
            var t=new CompoundTag();
            t.putUUID("Run",id);
            t.putLongArray("Starts",starts);
            t.putLongArray("Ends",ends);
            t.putInt("Started",started);
            t.putInt("Finished",finished);
            if (!sealed) return t;
            t.putString("First",roll.first);
            t.putString("Last",last);
            t.put("Engineers",podium(roll.engineers));
            t.put("Teams",podium(roll.teams));
            var people=new ListTag();
            roll.people.forEach((uuid,p)->{
                var row=new CompoundTag();
                row.putUUID("Id",uuid);
                row.putIntArray("Score",new int[]{p.normal(),p.expert(),p.place(),p.deliveries(),p.crystals()});
                people.add(row);
            });
            t.put("People",people);
            return t;
        }

        static Ledger load(CompoundTag t,boolean sealed) {
            var l=new Ledger(t.getUUID("Run"));
            long[] start=t.getLongArray("Starts"), end=t.getLongArray("Ends");
            System.arraycopy(start,0,l.starts,0,Math.min(PHASES,start.length));
            System.arraycopy(end,0,l.ends,0,Math.min(PHASES,end.length));
            l.started=t.getInt("Started");
            l.finished=t.getInt("Finished");
            if (sealed) {
                var people=new HashMap<UUID,Personal>();
                for (Tag tag:t.getList("People",Tag.TAG_COMPOUND)) {
                    var r=(CompoundTag)tag;
                    int[] s=r.getIntArray("Score");
                    if (s.length==5) people.put(r.getUUID("Id"),new Personal(s[0],s[1],s[2],s[3],s[4]));
                }
                l.roll=new Roll(podium(t,"Engineers"),podium(t,"Teams"),t.getString("First"),people);
                l.last=t.getString("Last");
            }
            return l;
        }

        private static ListTag podium(List<Entry> entries) {
            var rows=new ListTag();
            for (Entry e:entries) {
                var t=new CompoundTag();
                t.putUUID("Id",e.id());
                t.putString("Name",e.name());
                t.putInt("Place",e.place());
                t.putInt("Points",e.points());
                t.putInt("Side",e.side());
                rows.add(t);
            }
            return rows;
        }

        private static List<Entry> podium(CompoundTag t,String key) {
            var out=new ArrayList<Entry>();
            for (Tag tag:t.getList(key,Tag.TAG_COMPOUND)) {
                if (out.size()==3) break;
                var r=(CompoundTag)tag;
                out.add(new Entry(r.getUUID("Id"),r.getString("Name"),r.getInt("Place"),
                        r.getInt("Points"),r.getInt("Side")));
            }
            return List.copyOf(out);
        }
    }

    private final Map<UUID,Ledger> monuments=new LinkedHashMap<>();
    private Ledger active;
    private Projection sent;
    private long nextPoll;

    static HubHorizonArchive get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubHorizonArchive::load,HubHorizonArchive::new,FILE);
    }

    @Override public CompoundTag save(CompoundTag t) {
        if (active!=null) t.put("Current",active.save(false));
        var entries=new ListTag();
        for (var l:monuments.values()) entries.add(l.save(true));
        t.put("Seasons",entries);
        return t;
    }

    static HubHorizonArchive load(CompoundTag t) {
        var archive=new HubHorizonArchive();
        if (t.contains("Current")) archive.active=Ledger.load(t.getCompound("Current"),false);
        for (Tag tag:t.getList("Seasons",Tag.TAG_COMPOUND)) {
            var l=Ledger.load((CompoundTag)tag,true);
            archive.monuments.put(l.id,l);
        }
        return archive;
    }

    // Shell order is ascending by funding threshold. Check both halves, including partially built courses.
    static int started(BitSet owned) {
        var parts=HubReactorAurora.preview();
        int mask=0;
        for (int i=owned.nextSetBit(0);i>=0 && i<parts.size();) {
            int p=0;
            while (p<PHASES-1 && parts.get(i).threshold()>HubReactorPhase.boundary(p+1)) p++;
            mask|=1<<p;
            int lo=i+1, hi=parts.size();
            while (lo<hi) {
                int m=(lo+hi)>>>1;
                if (parts.get(m).threshold()<=HubReactorPhase.boundary(p+1)) lo=m+1;
                else hi=m;
            }
            i=owned.nextSetBit(lo);
        }
        return mask;
    }

    Ledger observe(UUID id,BitSet owned,int circuits,long now) {
        if (monuments.containsKey(id)) return monuments.get(id);
        boolean fresh=active==null || !active.id.equals(id);
        if (fresh) {
            active=new Ledger(id);
            nextPoll=0;
            setDirty();
        }
        if (active.observe(started(owned),circuits,now,fresh)) setDirty();
        return active;
    }

    void seal(Ledger l) {
        if (l!=active || l.finished<PHASES || l.roll==PENDING) return;
        monuments.put(l.id,l);
        active=null;
        setDirty();
    }

    View view(UUID viewer,Ledger current,int circuits) {
        var pages=new ArrayList<Season>();
        if (current!=null) pages.add(current.page(viewer));
        var past=new ArrayList<>(monuments.values());
        // Keep the founding crew on the last page even when many seasons have elapsed.
        for (int i=past.size()-1;i>0 && pages.size()<HISTORY-1;i--)
            if (past.get(i)!=current) pages.add(past.get(i).page(viewer));
        if (!past.isEmpty() && past.get(0)!=current) pages.add(past.get(0).page(viewer));
        return new View(Math.max(0,circuits),current!=null,pages);
    }

    void tick(HubReactor service, ServerLevel level, HubReactorPlan plan, HubOrbitPower power,
              BlockPos center, int turns, int layout, BitSet owned) {
        int n=power.circuits();
        long tick=service.clock();
        boolean aurora=n>=0 && plan!=null && plan.phased();
        boolean live=aurora && !plan.site.demo();
        Ledger current=live ? observe(plan.run,owned,n,service.shift.now()) : null;
        boolean project=n>=0 && owned.cardinality()<HubReactorAurora.preview().size();
        if (!project) sent=null;
        boolean changed=project && (sent==null || !sent.center().equals(center) || sent.turns()!=turns
                || sent.layout()!=layout || !sent.installed().equals(owned));
        if (changed) sent=new Projection(center,turns,layout,owned);
        boolean push=changed || tick%80==0;
        var visitors=new ArrayList<net.minecraft.server.level.ServerPlayer>();
        var boards=tick%40==0?HubStationBoardData.get(level):null;
        if (push || tick%40==0) for (var player:level.players()) {
            if (!HubHorizonNetwork.supported(player)) continue;
            if (push && sent!=null && player.distanceToSqr(center.getX(),center.getY()+30,center.getZ())<180*180)
                HubHorizonNetwork.send(player,sent);
            if (boards!=null && (boards.near(HubStationBoard.HELIOS,player.position(),96)
                    || boards.near(HubStationBoard.MEMORIAL,player.position(),96))) visitors.add(player);
        }
        if (current!=null && current==active && (n==PHASES || !visitors.isEmpty())
                && (tick>=nextPoll || n==PHASES)) {
            var roll=service.memorial(plan);
            if (roll!=null) {
                current.roll=roll;
                current.last=plan.launch==null ? "" : plan.launch.player();
                nextPoll=tick+200;
                if (n==PHASES && plan.complete()) seal(current);
            } else nextPoll=tick+20;
        }
        // A physically built demo can play the tapes, but cannot create or change a permanent roll.
        for (var p:visitors) HubHorizonNetwork.send(p,view(p.getUUID(),current,aurora?n:0));
    }
}
