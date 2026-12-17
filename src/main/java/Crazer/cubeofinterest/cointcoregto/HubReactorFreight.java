package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Objects;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.*;

/** World-local dock placement and the last restart show. Live queues are never persisted. */
final class HubReactorFreight extends SavedData {
    private static final String FILE="coint_hub_freight";
    private Anchor manual;
    private boolean disabled;
    private UUID run;
    private HubReactorFreightQueue queue=new HubReactorFreightQueue();
    private boolean reading;
    private long shownShift=Long.MIN_VALUE, retryShow;
    private boolean loadingShow;
    private long nextRead, nextFrame;
    private Frame last=new Frame(null,null);
    Frame collision;
    long collisionAt;
    private final Dispatch[] workers=new Dispatch[2];
    private Ceremony ceremony=new Ceremony();

    /** Only celebrate a transition witnessed on this hub. Loading a finished season is silent. */
    static final class Ceremony {
        private UUID stage;
        private boolean complete;
        private long at=-1;

        void observe(UUID id,boolean done,long now) {
            if (!Objects.equals(stage,id)) at=-1;
            else if (done && !complete) at=now;
            stage=id;
            complete=done;
        }

        void preview(long now) { at=now+DISPATCH+ASSEMBLY-FINALE; }

        int elapsed(long now) {
            return at>=0 && now>=at && now-at<FINALE ? (int)(now-at) : -1;
        }
    }

    // Keep a short visual tail on the pad even when the next crane cycle has already started.
    record Dispatch(long start,BlockPos pad,int turns,String project,Job destination) {
        static Dispatch launch(Port port,int side,long now,BlockPos target) {
            long start=now-port.flight().elapsed()+DISPATCH;
            Job destination=new Job(0,0,0,0);
            if (target!=null) {
                var delta=target.subtract(port.center());
                var local=Anchor.offset(BlockPos.ZERO,(4-port.turns())&3,delta.getX(),delta.getZ());
                var candidate=new Job(0,local.getX(),delta.getY(),local.getZ());
                if (candidate.valid(side)) destination=candidate;
            }
            return new Dispatch(start,port.center(),port.turns(),port.project(),destination);
        }

        Job at(Port port,long now) {
            long elapsed=now-start;
            if (port==null || elapsed<0 || elapsed>=ASSEMBLY || !pad.equals(port.center())
                    || turns!=port.turns() || !project.equals(port.project())) return null;
            return new Job((int)elapsed,destination.x(),destination.y(),destination.z());
        }
    }

    record Anchor(BlockPos center,int turns) {
        static Anchor front(BlockPos base,int turns,int depth) {
            return new Anchor(offset(base,turns,0,depth+15),turns);
        }

        static BlockPos offset(BlockPos center,int turns,int x,int z) {
            return switch (turns) {
                case 0 -> center.offset(x,0,z);
                case 1 -> center.offset(-z,0,x);
                case 2 -> center.offset(-x,0,-z);
                case 3 -> center.offset(z,0,-x);
                default -> throw new IllegalArgumentException("Invalid freight direction");
            };
        }

        BlockPos pad(int side) { return offset(center,turns,side==0?-8:8,0); }

        boolean fits(ServerLevel level) {
            if (center.getY()<level.getMinBuildHeight() || center.getY()+48>level.getMaxBuildHeight()) return false;
            for (int d:new int[]{-16,16})
                if (!level.getWorldBorder().isWithinBounds(center.offset(d,0,d))) return false;
            return true;
        }
    }

    static HubReactorFreight get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HubReactorFreight::load,HubReactorFreight::new,FILE);
    }

    static HubReactorFreight load(CompoundTag tag) {
        var result=new HubReactorFreight();
        result.disabled=tag.getBoolean("Disabled");
        if (tag.contains("ShownShift",4)) result.shownShift=tag.getLong("ShownShift");
        if (tag.contains("Center",4) && tag.contains("Turns",3)) {
            int turns=tag.getInt("Turns");
            if (turns>=0 && turns<4) result.manual=new Anchor(BlockPos.of(tag.getLong("Center")),turns);
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("Disabled",disabled);
        if (shownShift!=Long.MIN_VALUE) tag.putLong("ShownShift",shownShift);
        if (manual!=null) {
            tag.putLong("Center",manual.center.asLong());
            tag.putInt("Turns",manual.turns);
        }
        return tag;
    }

    private Anchor anchor(HubReactor service,HubReactorChain project) {
        if (disabled) return null;
        if (manual!=null) return manual;
        var plan=service.progress();
        if (plan==null) return null;
        if (project==HubReactorChain.REACTOR) {
            var installed=service.installation.dock(plan.run);
            if (installed!=null) return installed;
            if (!plan.site.gui()) {
                var site=plan.site;
                return Anchor.front(new BlockPos(site.x(),site.y(),site.z()),0,HubReactorSite.RADIUS);
            }
        }
        return service.architect.library.dock(plan.run,project);
    }

    private static HubReactorChain current(HubReactor service) {
        var plan=service.progress();
        return plan==null?HubReactorChain.REACTOR:plan.project;
    }

    private void reset(UUID id) {
        run=id;
        queue=new HubReactorFreightQueue();
        workers[0]=workers[1]=null;
        ceremony=new Ceremony();
        nextRead=nextFrame=0;
    }

    String control(HubReactor service,CommandSourceStack source,String action) {
        if ("off".equals(action)) {
            disabled=true;
            reset(run);
            setDirty();
            return "Грузовой док скрыт. Приём поставок продолжается.";
        }
        if ("set".equals(action)) {
            if (!(source.getEntity() instanceof ServerPlayer player)) return "Встань между площадками лицом к проекту.";
            var candidate=new Anchor(player.blockPosition(),(player.getDirection().get2DDataValue()+2)&3);
            if (!candidate.fits(service.server.overworld())) return "Нужно 48 блоков в высоту и отступ от границы мира.";
            manual=candidate;
            disabled=false;
            nextFrame=0;
            setDirty();
        } else if ("auto".equals(action)) {
            disabled=false;
            manual=null;
            nextFrame=0;
            setDirty();
        }
        if (disabled) return "Док скрыт. Для включения используй /project dock auto или /project dock set.";
        var project=current(service);
        var position=anchor(service,project);
        if (position==null) return "У проекта нет площадки. Встань между доками лицом к проекту и введи /project dock set.";
        if (!position.fits(service.server.overworld())) return "Недостаточно места до границы мира. Перенеси док через /project dock set.";
        if ("preview".equals(action)) {
            long now=Util.getMillis();
            if (!queue.preview(project,now)) return "Дождись завершения текущего рейса.";
            ceremony.preview(now);
            nextFrame=0;
            if (service.progress()!=null && !service.shift.allows(service.progress()))
                return "Пробный рейс Normal и Expert · 30 с полёта и 15 с разгрузки без списаний · дроны по расписанию · "+service.shift.status();
            return "Пробный рейс Normal и Expert · 30 с полёта и 15 с разгрузки · дроны вернутся на 55-й секунде · без списаний и вклада.";
        }
        return "Док · "+(manual==null?"Авто":"Вручную")+" · "+project.title+" · Normal "+position.pad(0).toShortString()
                +" · Expert "+position.pad(1).toShortString()+" · /project dock preview";
    }

    private boolean canReplay(HubReactor service,HubReactorShift shift) {
        var plan=service.progress();
        return !disabled && plan!=null && !plan.site.demo() && service.fresh() && shift.freightWindow()
                && shift.start()>shownShift && queue.cursor()>=0 && anchor(service,plan.project)!=null;
    }

    private void restartShow(HubReactor service,long now) {
        var shift=service.shift;
        if (loadingShow || now<retryShow || !canReplay(service,shift)) return;
        var target=queue;
        var id=run;
        var project=current(service);
        loadingShow=true;
        service.async(()->service.store.zenith.lastFlights(id,project,shift),rows->{
            loadingShow=false;
            if (queue!=target || service.shift.start()!=shift.start() || !canReplay(service,service.shift)
                    || !id.equals(service.progress().run) || current(service)!=project) return;
            shownShift=shift.start();
            setDirty();
            target.replay(rows,Util.getMillis());
        },()->{ loadingShow=false; retryShow=Util.getMillis()+5000; });
    }

    void tick(HubReactor service) {
        long tick=service.clock();
        if (tick%5!=0) return;
        var plan=service.progress();
        var id=plan==null?null:plan.run;
        if (!Objects.equals(run,id)) reset(id);
        if (id!=null && !disabled && service.fresh() && !reading && tick>=nextRead) {
            reading=true;
            var target=queue;
            long cursor=target.cursor();
            nextRead=tick+40;
            service.async(()->service.store.arrivals(id,cursor),rows->{
                reading=false;
                if (queue!=target) return;
                target.accept(rows,Util.getMillis());
                if (rows.size()>=96) nextRead=0;
            },()->{
                reading=false;
                nextRead=service.clock()+120;
            });
        }
        long now=Util.getMillis();
        if (!disabled && plan!=null && service.fresh())
            ceremony.observe(plan.site.id(),plan.complete()
                    && (plan.project!=HubReactorChain.REACTOR || !service.installation.unfinished(plan.run))
                    && !service.architect.library.unfinished(plan.run,plan.project),now);
        queue.advance(now);
        restartShow(service,now);
        var normal=port(service,0,now);
        var expert=port(service,1,now);
        if (id!=null && service.fresh())
            service.dispatch.publish(id,queue.lane(0,normal!=null,now),queue.lane(1,expert!=null,now),now);
        var frame=new Frame(normal,expert,job(service,normal,0,now),job(service,expert,1,now),ceremony.elapsed(now));
        collision=frame;
        collisionAt=now;
        if (tick<nextFrame && same(last.normal(),normal) && same(last.expert(),expert)
                && (last.normalJob()==null)==(frame.normalJob()==null)
                && (last.expertJob()==null)==(frame.expertJob()==null)
                && (last.finale()<0)==(frame.finale()<0)) return;
        nextFrame=tick+40;
        var previous=last;
        last=frame;
        if (previous.normal()==null && previous.expert()==null && frame.normal()==null && frame.expert()==null) return;
        for (var player:service.server.overworld().players()) send(player,frame);
    }

    private Port port(HubReactor service,int side,long now) {
        var project=queue.project(side,current(service));
        var anchor=anchor(service,project);
        if (anchor==null || !anchor.fits(service.server.overworld())) return null;
        return new Port(anchor.pad(side),anchor.turns,project.title,queue.flight(side,now));
    }

    private Job job(HubReactor service,Port port,int side,long now) {
        // Keep accepting containers all day. A fitting shuttle is visual only, but works the same shift.
        // A standalone dock without a season can only be running an operator preview.
        if (service.progress()!=null && !service.shift.allows(service.progress())) {
            workers[side]=null;
            return null;
        }
        var worker=workers[side];
        if (worker!=null) {
            Job current=worker.at(port,now);
            if (current!=null) return current;
            workers[side]=null;
        }
        if (port==null || port.flight()==null || port.flight().mode()==Mode.REPLAY
                || port.flight().elapsed()<DISPATCH) return null;
        var project=queue.project(side,current(service));
        var position=anchor(service,project);
        var target=position==null?null:HubReactorAssembly.target(service,project,side,position);
        workers[side]=Dispatch.launch(port,side,now,target);
        return workers[side].at(port,now);
    }

    private static boolean same(Port a,Port b) {
        if (a==null || b==null) return a==b;
        if (!a.center().equals(b.center()) || a.turns()!=b.turns() || !a.project().equals(b.project())) return false;
        if (a.flight()==null || b.flight()==null) return a.flight()==b.flight();
        return a.flight().id()==b.flight().id() && a.flight().mode()==b.flight().mode();
    }
}
