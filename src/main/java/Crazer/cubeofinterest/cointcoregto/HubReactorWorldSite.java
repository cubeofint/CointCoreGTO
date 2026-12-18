package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.Phase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.*;

/** Physical installation of a GUI run. Coordinates and ownership belong to this overworld, never to SQL. */
final class HubReactorWorldSite extends SavedData {
    private static final String FILE="coint_hub_reactor_site";
    private static final int BATCH=48, SCAN=512;
    private static final int FLAGS=Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private HubReactorShell shell=HubReactorShell.AURORA;
    private boolean paletteChecked;

    private UUID run;
    private BlockPos center=BlockPos.ZERO;
    private int turns;
    private final BitSet owned=new BitSet();
    private HubReactorAssembly assembly=new HubReactorAssembly();
    private HubReactorConstruction builders;
    final HubReactorReplayRecorder history=new HubReactorReplayRecorder();
    private long localIgnition=-1;
    private boolean ceremony;
    private long ceremonyShift;
    private HubReactorNotice result;
    private boolean paused, removing, incompatible, commissioned;
    private boolean verified;
    private boolean occupied;
    private CompoundTag original;
    private int cursor, normal, expert;
    private HubReactorShell countedShell;
    private int countedNormal,countedExpert,funded;
    private long nextWork;
    private String issue="", obstruction="";
    private State last=State.HIDDEN;
    private HubOrbitPower lighting = HubOrbitPower.OFFLINE;
    private final Map<String,BlockState> palette=new HashMap<>();
    private record Permit(UUID token, UUID run, BlockPos center, int turns, boolean bound, long expires) {
        boolean accepts(Request req, UUID current, boolean mounted, long tick) {
            return expires>=tick && token.equals(req.token()) && run.equals(current) && bound==mounted
                    && center.equals(req.center()) && turns==req.turns();
        }
    }
    private final Map<ServerPlayer,Permit> permits=new HashMap<>();
    private final Map<ServerPlayer,Long> cooldown=new HashMap<>();

    HubReactorFreight.Anchor dock(UUID current) {
        return current.equals(run) && !removing && !incompatible
                ? HubReactorFreight.Anchor.front(center,turns,shell.radius) : null;
    }

    BlockPos weldTarget(HubReactor service,int side,HubReactorFreight.Anchor anchor) {
        if (paused || removing || incompatible || !paletteChecked || occupied) return null;
        return assembly.find(service,anchor,side,min(center),max(center),
                owned,i->{
                    var part=shell.parts.get(i);
                    return part.side()==side ? position(center,turns,part) : null;
                },i->block(shell.parts.get(i)));
    }

    static HubReactorWorldSite get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubReactorWorldSite::load,HubReactorWorldSite::new,FILE);
    }

    static HubReactorWorldSite load(CompoundTag tag) {
        var site=new HubReactorWorldSite();
        site.history.load(tag);
        if (!tag.hasUUID("Run")) return site;
        site.run=tag.getUUID("Run");
        site.center=BlockPos.of(tag.getLong("Center"));
        site.turns=tag.getInt("Turns");
        site.paused=tag.getBoolean("Paused");
        site.removing=tag.getBoolean("Removing");
        site.owned.or(BitSet.valueOf(tag.getLongArray("Owned")));
        var saved=HubReactorShell.saved(tag.getInt("Layout"));
        if(saved!=null)site.shell=saved;
        site.commissioned=tag.getBoolean("Commissioned") || site.owned.cardinality()==site.shell.parts.size();
        if (saved==null || !tag.contains("Center",4) || !tag.contains("Owned",12)
                || site.owned.length()>site.shell.parts.size() || site.turns<0 || site.turns>3) {
            site.incompatible=true;
            site.original=tag.copy();
        }
        return site;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (incompatible) return original.copy();
        history.save(tag);
        if (run!=null) {
            tag.putUUID("Run",run);
            tag.putInt("Layout",shell.layout);
            tag.putLong("Center",center.asLong());
            tag.putInt("Turns",turns);
            tag.putBoolean("Paused",paused);
            tag.putBoolean("Removing",removing);
            if (commissioned) tag.putBoolean("Commissioned",true);
            tag.putLongArray("Owned",owned.toLongArray());
        }
        return tag;
    }

    // Before the first world edit, ensure the binding (or dismantle intent) reached disk.
    private boolean persist(ServerLevel level) {
        setDirty();
        var file=level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE+".dat").toFile();
        try {
            save(file);
            if (!NbtIo.readCompressed(file).getCompound("data").equals(save(new CompoundTag())))
                throw new IOException("World site data did not persist");
            return true;
        } catch (IOException | RuntimeException e) {
            LogManager.getLogger("CointCoreGTO:Reactor").error("Cannot persist reactor installation",e);
            return false;
        }
    }

    static BlockPos position(BlockPos base,int turns,Part part) {
        int x=part.x(), y=part.y(), z=part.z();
        return switch (turns) {
            case 0 -> base.offset(x,y,z);
            case 1 -> base.offset(-z,y,x);
            case 2 -> base.offset(-x,y,-z);
            case 3 -> base.offset(z,y,-x);
            default -> throw new IllegalArgumentException("Invalid orientation");
        };
    }

    boolean nearPiston(BlockPos pos) {
        return contains(pos,14);
    }

    private BlockPos min(BlockPos p) { return p.offset(-shell.radius,0,-shell.radius); }
    private BlockPos max(BlockPos p) { return p.offset(shell.radius,shell.height-1,shell.radius); }

    private AABB boundsAt(BlockPos p) {
        return new AABB(min(p),max(p).offset(1,1,1));
    }

    boolean overlaps(AABB box) {
        return run!=null && boundsAt(center).intersects(box);
    }

    boolean contains(BlockPos p) {
        return contains(p,0);
    }

    private boolean contains(BlockPos p,int margin) {
        return run!=null && Math.abs((long)p.getX()-center.getX())<=shell.radius+margin
                && Math.abs((long)p.getZ()-center.getZ())<=shell.radius+margin
                && p.getY()>=center.getY()-margin && p.getY()<center.getY()+shell.height+margin;
    }

    private String bounds(ServerLevel level,BlockPos p,boolean inspect) {
        if (p.getY()<level.getMinBuildHeight() || p.getY()>level.getMaxBuildHeight()-shell.height)
            return "Проверь высоту. От основания нужно "+shell.height+" блоков вверх.";
        if (Math.abs((long)p.getX())>=30000000-shell.radius || Math.abs((long)p.getZ())>=30000000-shell.radius)
            return "Площадка выходит за границу мира.";
        var lo=min(p);
        var hi=max(p);
        if (!level.getWorldBorder().isWithinBounds(lo) || !level.getWorldBorder().isWithinBounds(hi))
            return "Площадка выходит за границу мира.";
        for (int x=lo.getX()>>4; x<=(hi.getX()>>4); x++) {
            for (int z=lo.getZ()>>4; z<=(hi.getZ()>>4); z++) {
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if (chunk==null) return "Не все чанки загружены. Подойди ближе.";
                // Only CHECK and BIND inspect the volume. Never load a chunk or instantiate a pending block entity.
                if (!inspect) continue;
                for (var pos:chunk.getBlockEntitiesPos()) {
                    if (pos.getX()>=lo.getX() && pos.getX()<=hi.getX() && pos.getY()>=lo.getY()
                            && pos.getY()<=hi.getY() && pos.getZ()>=lo.getZ() && pos.getZ()<=hi.getZ())
                        return blocked(pos);
                }
                for (var pos:BlockPos.betweenClosed(Math.max(lo.getX(),x*16),lo.getY(),Math.max(lo.getZ(),z*16),
                        Math.min(hi.getX(),x*16+15),hi.getY(),Math.min(hi.getZ(),z*16+15)))
                    if (!chunk.getBlockState(pos).isAir()) return blocked(pos);
            }
        }
        return "";
    }

    private String blocked(BlockPos pos) {
        return "Занято на "+pos.toShortString()+". Нужен воздух "+shell.dimensions()+".";
    }

    private String check(ServerLevel level,BlockPos p) {
        String error=bounds(level,p,true);
        if (!error.isEmpty()) return error;
        var service=HubReactor.get(level.getServer());
        if (service!=null && service.architect!=null && (service.architect.library.overlaps(boundsAt(p))
                || service.resonance.world.overlaps(boundsAt(p))))
            return "Площадка пересекает другую стройку.";
        BlockPos spawn=level.getSharedSpawnPos();
        if (Math.abs(spawn.getX()-p.getX())<=shell.radius && Math.abs(spawn.getZ()-p.getZ())<=shell.radius
                && spawn.getY()+1>=p.getY() && spawn.getY()<p.getY()+shell.height)
            return "Здесь точка появления игроков. Выбери другое место.";
        return "";
    }

    private void reply(ServerPlayer player,UUID token,String text) {
        send(player,new Reply(run!=null,paused,center,turns,token,text,shell.layout));
    }

    private void permit(ServerPlayer player,UUID id,BlockPos p,int rotation,long tick,String text) {
        UUID token=UUID.randomUUID();
        permits.put(player,new Permit(token,id,p,rotation,run!=null,tick+2400));
        send(player,new Reply(run!=null,paused,p,rotation,token,text,shell.layout));
    }

    void handle(HubReactor service,ServerPlayer player,Request req) {
        long tick=service.clock();
        var level=service.server.overworld();
        var plan=service.progress();
        if (req.action()==Action.CHECK && cooldown.getOrDefault(player,0L)>tick) {
            reply(player,null,"Подожди секунду перед повторной проверкой.");
            return;
        }
        Permit proof=permits.remove(player);
        if (incompatible || removing) {
            reply(player,null,status());
            return;
        }
        if (req.action()!=Action.STATUS && (service.releasingLaunch()
                || plan!=null && plan.showScheduled() && (run==null || boundTo(plan.run)))) {
            reply(player,null,"Идёт запуск реактора. Дождись окончания показа.");
            return;
        }
        if (run!=null) {
            if (req.action()!=Action.STATUS) {
                if (proof==null || !proof.accepts(req,run,true,tick)) {
                    permit(player,run,center,turns,tick,"Площадка изменилась. Проверь данные ещё раз.");
                    return;
                }
                switch (req.action()) {
                    case PAUSE -> paused=true;
                    case RESUME -> paused=false;
                    case REMOVE -> {
                        removing=true;
                        cursor=0;
                        if (!persist(level)) {
                            removing=false;
                            setDirty();
                            reply(player,null,"Ошибка записи мира. Разборка отменена.");
                            return;
                        }
                    }
                    default -> { reply(player,null,"Место уже выбрано."); return; }
                }
                permits.clear();
                issue="";
                if (builders!=null) builders.suspend();
                nextWork=0;
                setDirty();
            }
            if (removing) reply(player,null,status());
            else permit(player,run,center,turns,tick,status());
            return;
        }
        if (!service.readyToMount() || plan==null || !plan.site.gui()) {
            reply(player,null,"Сначала запусти проект в GUI и дождись ответа базы.");
            return;
        }
        // Only new sites choose the current hull. Saved installations keep their layout and palette.
        shell=HubReactorShell.choose(HubReactorWorldSite::available);
        if (req.action()==Action.STATUS) {
            reply(player,null,shell.title+" · Укажи центр нижнего слоя. Нужен воздух "+shell.dimensions()+".");
            return;
        }
        if (req.action()!=Action.CHECK && (req.action()!=Action.BIND || proof==null
                || !proof.accepts(req,plan.run,false,tick))) {
            reply(player,null,"Повтори проверку места.");
            return;
        }
        cooldown.put(player,tick+5);
        var problem=check(level,req.center());
        if (!problem.isEmpty()) {
            reply(player,null,problem);
            return;
        }
        if (req.action()==Action.CHECK) {
            permit(player,plan.run,req.center(),req.turns(),tick,shell.title+" · Место свободно. Подтверди монтаж за 2 минуты.");
            return;
        }
        run=plan.run;
        center=req.center().immutable();
        turns=req.turns();
        paused=false;
        if (!persist(level)) {
            clear();
            reply(player,null,"Ошибка записи мира. Монтаж отменён.");
            return;
        }
        permits.clear();
        permit(player,run,center,turns,tick,"Площадка закреплена. Прогресс берётся из проекта.");
    }

    private void clear() {
        run=null;
        center=BlockPos.ZERO;
        turns=normal=expert=cursor=0;
        paused=removing=occupied=commissioned=verified=false;
        issue=obstruction="";
        nextWork=0;
        permits.clear();
        owned.clear();
        assembly=new HubReactorAssembly();
        builders=null;
        localIgnition=-1;
        ceremony=false;
        result=null;
        palette.clear();
        paletteChecked=false;
        shell=HubReactorShell.AURORA;
        setDirty();
    }

    boolean bound() { return run!=null; }
    boolean boundTo(UUID id) { return id.equals(run); }

    BlockPos coreTarget(UUID id) {
        return boundTo(id) && !removing && !incompatible ? center.above(shell.coreY) : null;
    }

    boolean readyForLaunch() {
        return verified && !incompatible && !removing && !paused && last.built();
    }

    boolean unfinished(UUID id) {
        return id.equals(run) && !removing && !incompatible && owned.cardinality()<shell.parts.size();
    }

    /** Capture on the server thread. Never load a chunk or scan world blocks for the map. */
    HubReactorBuildView buildView(HubReactorPlan current,HubReactorShift shift) {
        var plan=reactor(current,current.run);
        int n=plan==null?0:plan.progress(0), e=plan==null?0:plan.progress(1);
        boolean demo=current.site.demo();
        var a=HubReactorBuildView.Supplies.from(plan,0);
        var b=HubReactorBuildView.Supplies.from(plan,1);
        if (plan==null || !boundTo(current.run) || incompatible) {
            var state=incompatible && boundTo(current.run)?Phase.INCOMPATIBLE:Phase.NO_SITE;
            return new HubReactorBuildView(0,state,demo,shift.now(),n,e,0,new BitSet(),HubReactorBuildView.IDLE,a,b);
        }
        if (countedShell!=shell || countedNormal!=n || countedExpert!=e) {
            countedShell=shell;
            countedNormal=n;
            countedExpert=e;
            funded=0;
            for (var part:shell.parts) if (part.earned(n,e)) funded++;
        }
        Phase phase;
        if (removing) phase=Phase.REMOVING;
        else if (last.built() && owned.cardinality()==shell.parts.size()) {
            int launch=last.launch();
            phase=launch<0?Phase.ASSEMBLED:launch<HubReactorLaunch.DURATION?Phase.IGNITION:Phase.ONLINE;
        } else if (paused || current.site.paused()) phase=Phase.PAUSED;
        else if (!paletteChecked && !issue.isEmpty()) phase=Phase.BLOCKED;
        else if (!shift.allows(current)) phase=Phase.WAITING;
        else if (occupied) phase=Phase.OCCUPIED;
        else if (builders!=null && builders.flying()) phase=Phase.BUILDING;
        else if (!issue.isEmpty()) phase=Phase.BLOCKED;
        else phase=funded>owned.cardinality()?Phase.BUILDING:Phase.MATERIALS;
        var targets=phase==Phase.BUILDING && builders!=null?builders.targets():HubReactorBuildView.IDLE;
        return new HubReactorBuildView(shell.layout,phase,demo,shift.now(),n,e,funded,owned,targets,a,b);
    }

    String status() {
        if (run==null) return "";
        if (incompatible) return "Чертёж изменился. Монтаж и разборка заблокированы.";
        String label=removing?"Разборка":paused?"Пауза монтажа":owned.cardinality()==shell.parts.size()?"Готово":"Монтаж";
        return label+" · "+owned.cardinality()+"/"+shell.parts.size()+" · "+shell.title+" · "+center.toShortString()
                +(issue.isEmpty()?"":" · "+issue);
    }

    static HubReactorPlan reactor(HubReactorPlan current,UUID id) {
        return current!=null && current.site.gui() && current.run.equals(id) ? current.find(id) : null;
    }

    HubReactorNotice notice(HubReactor service) {
        var current=service.progress();
        if (run==null || removing || incompatible || !paletteChecked || reactor(current,run)==null) return null;
        var shift=service.shift;
        if (result!=null) return result.live(run,shift.now()) ? result : null;
        if (ceremony && last.built()) {
            var n=HubReactorNotice.ceremony(run,center.asLong(),ceremonyShift,last.launch(),shift.now());
            if (n.phase()==HubReactorNotice.Phase.ONLINE) result=n;
            return n;
        }
        if (commissioned || paused || current.site.paused() || !service.readyToMount() || normal+expert==0) return null;
        boolean demo=current.site.demo();
        boolean financed=false;
        if (!demo && !shift.open() && shift.nextStart()-shift.now()<=HubReactorNotice.INVITE_MS) {
            // Only invite people if there is at least one earned block left to install.
            for (int i=owned.nextClearBit(0);i<shell.parts.size();i=owned.nextClearBit(i+1)) {
                if (shell.parts.get(i).earned(normal,expert)) { financed=true; break; }
            }
        }
        boolean flying=builders!=null && builders.flying() && builders.issue.isEmpty() && !occupied;
        boolean lastSections=normal==10000 && expert==10000 && owned.cardinality()*5>=shell.parts.size()*4;
        return HubReactorNotice.work(run,center.asLong(),shift,demo,financed,flying,lastSections);
    }

    void tick(HubReactor service,boolean changing) {
        updateSite(service,changing);
        if (service.clock()%10==0 && service.fresh() && !changing) updatePower(service);
        history.tick(this,service,changing);
    }

    private int storyStage;
    int storyStage() { return storyStage; }

    int installedStage() { return Math.max(0, lighting.circuits()); }

    private void updatePower(HubReactor service) {
        var level = service.server.overworld();
        if (!HubOrbitLift.station(level)) return;
        var plan = reactor(service.progress(), run);
        var next = HubOrbitPower.OFFLINE;
        if (plan != null && !incompatible && paletteChecked && !removing) {
            int launch = -1;
            if (last.built()) {
                if (localIgnition >= 0)
                    launch = (int)Math.min(HubReactorLaunch.DURATION, (service.clock()-localIgnition)*50);
                else launch = plan.launch == null ? HubReactorLaunch.DURATION : Math.max(-1, plan.launch.position());
            }
            next = HubOrbitPower.installed(shell, owned, launch);
        }
        storyStage=plan!=null && plan.phased() ? Math.max(0,next.circuits()) : 0;
        HubHorizonArchive.get(level).tick(service,level,plan,next,center,turns,shell.layout,owned);
        // A small heartbeat also covers logins, respawns and returns from Umbra.
        if (next.equals(lighting) && (next.circuits()<0 || service.clock()%40!=0)) return;
        lighting = next;
        for (var player : level.players()) HubNetwork.power(player, next);
    }

    private void updateSite(HubReactor service,boolean changing) {
        long tick=service.clock();
        if (tick%100==0) {
            permits.entrySet().removeIf(e->e.getValue().expires<tick || e.getKey().hasDisconnected());
            cooldown.entrySet().removeIf(e->e.getValue()<=tick);
        }
        if (run==null || incompatible) return;
        if(!paletteChecked){
            if(tick<nextWork)return;
            for(String material:shell.materials)if(!available(material)){
                issue="Нет декора "+material+". Верни мод на хаб для продолжения.";
                nextWork=tick+200;
                return;
            }
            paletteChecked=true;
        }
        var level=service.server.overworld();
        var current=service.progress();
        var project=reactor(current,run);
        boolean online=service.fresh() && !changing;
        boolean halted=!removing && (paused || !online || project==null || current.site.paused());
        if (project!=null && online && !removing && (tick%10==0 || !last.active())) {
            int n=project.progress(0), e=project.progress(1);
            if (n!=normal || e!=expert) {
                normal=n;
                expert=e;
                if (builders!=null) builders.suppliesChanged();
                nextWork=0;
            }
        }
        boolean building=unfinished(run);
        boolean scheduled=building && !halted && !service.shift.allows(current);
        halted|=scheduled;
        if (halted) {
            if (builders!=null) builders.suspend();
            occupied=false;
            issue=scheduled?service.shift.status():!online?"Ждём базу":project==null?"Другой сезон":current.site.paused()?"Сбор на паузе":"";
        } else if (tick>=nextWork && (removing || normal+expert>0)) {
            String boundary=bounds(level,center,false);
            if (boundary.isEmpty()) advance(service,level,tick);
            else {
                if (builders!=null) builders.suspend();
                issue=boundary;
                nextWork=tick+40;
            }
        }
        boolean active=run!=null && project!=null && !removing;
        boolean ready=active && normal==10000 && expert==10000 && owned.cardinality()==shell.parts.size();
        int at=ready ? (project.launch==null ? HubReactorLaunch.DURATION : Math.max(-1,project.launch.position())) : -1;
        // A newly placed last block is authoritative. After a reload, validate the saved
        // mask against loaded chunks before releasing any pending launch.
        if (ready && building) verified=true;
        if (ready && verified && !ceremony && (!commissioned || project.launching())) {
            commissioned=true;
            ceremony=true;
            ceremonyShift=project.site.demo()?0:service.shift.start();
            setDirty();
            // Only a new installation of an already launched project gets a local replay.
            if (at>=HubReactorLaunch.DURATION) localIgnition=tick;
        }
        if (ready && localIgnition>=0)
            at=(int)Math.min(HubReactorLaunch.DURATION,(tick-localIgnition)*50);
        if (tick%40==0 || active!=last.active() || ready!=last.built() || halted!=last.paused() || occupied!=last.occupied()
                || normal!=last.normal() || expert!=last.expert() || (at>=0)!=(last.launch()>=0)
                || (at==HubReactorLaunch.DURATION)!=(last.launch()==HubReactorLaunch.DURATION)) {
            if (!active && !last.active()) return;
            last=active ? new State(true,center,turns,normal,expert,ready,at,halted,occupied,shell.layout) : State.HIDDEN;
            for (var player:level.players()) send(player,last);
            if (active && !ready && (halted || occupied || builders==null || !builders.flying()))
                HubReactorConstructionNetwork.send(level,new HubReactorConstructionNetwork.Frame(
                        center,turns,10,owned.cardinality(),shell.parts.size(),java.util.List.of()));
        }
    }

    private static boolean available(String material) {
        var id=ResourceLocation.tryParse(material);
        if(id==null || !BuiltInRegistries.BLOCK.containsKey(id))return false;
        var state=BuiltInRegistries.BLOCK.get(id).defaultBlockState();
        // Vanilla materials are fixed by the built-in blueprint, including the two old light sources.
        return id.getNamespace().equals("minecraft") ? !state.isAir() && !state.hasBlockEntity()
                : HubReactorTemplate.staticDecor(id,state);
    }

    private BlockState block(Part part) {
        return palette.computeIfAbsent(part.block(),id->
                BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse(id)).defaultBlockState());
    }

    private void advance(HubReactor service,ServerLevel level,long tick) {
        if (!removing) {
            boolean demo=service.progress().site.demo();
            if (builders==null) builders=new HubReactorConstruction(shell.parts.size(),new BitSet(),center,turns,
                    boundsAt(center),owned,i->position(center,turns,shell.parts.get(i)),i->block(shell.parts.get(i)),
                    i->shell.parts.get(i).earned(normal,expert),assembly,demo);
            if (builders.busy()) {
                if (builders.advance(level,tick,demo?Long.MAX_VALUE:service.shift.remaining())) {
                    setDirty();
                }
                occupied=builders.occupied;
                issue=builders.issue;
                nextWork=builders.due();
                if (builders.busy()) return;
            }
        }
        // Audit existing bits in bounded slices. Missing blocks must go back through a drone pass.
        for (int checked=0,edits=0; checked<SCAN && edits<BATCH; checked++) {
            if (cursor>=shell.parts.size()) {
                cursor=0;
                if (removing && owned.isEmpty()) {
                    clear();
                    return;
                }
                issue=obstruction;
                obstruction="";
                verified=!removing && owned.cardinality()==shell.parts.size() && issue.isEmpty();
                nextWork=tick+(issue.isEmpty()?100:20);
                if (!removing && !issue.isEmpty()) builders.suppliesChanged();
                return;
            }
            int i=removing ? shell.parts.size()-1-cursor++ : cursor++;
            Part part=shell.parts.get(i);
            boolean ours=owned.get(i);
            if (!ours && (removing || !part.earned(normal,expert))) continue;
            BlockPos pos=position(center,turns,part);
            BlockState expected=block(part), actual=level.getBlockState(pos);
            if (expected.isAir() || expected.hasBlockEntity()) {
                issue="Нет блока "+part.block();
                nextWork=tick+200;
                cursor--;
                return;
            }
            if (ours && actual==expected && !actual.hasBlockEntity()) {
                if (!removing) continue;
                if (level.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS)) {
                    owned.clear(i);
                    edits++;
                    setDirty();
                } else obstruction="Не удалось убрать "+pos.toShortString();
                continue;
            }
            if (ours) {
                owned.clear(i);
                verified=false;
                setDirty();
            }
            if (!removing && part.earned(normal,expert))
                obstruction=actual.isAir()?"Ожидание монтажа":"Занято "+pos.toShortString();
        }
    }
}
