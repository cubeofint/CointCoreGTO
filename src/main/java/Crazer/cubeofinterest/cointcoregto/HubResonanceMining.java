package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceSession.*;
import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.*;

/** Lives on the server thread. Packets contain only the last server-issued turn number. */
final class HubResonanceMining {
    private final HubReactor reactor;
    private final HubResonanceWorld world;
    final HubUmbraMusic music;
    private final Map<ServerPlayer,Visit> visits=new IdentityHashMap<>();
    private final Map<ServerPlayer,Long> requests=new IdentityHashMap<>();
    private int sequence;
    static final List<BlockPos> VEINS=Beat.VEINS;
    private HubResonanceSession opening;
    private int active;
    private boolean wasOpen;
    private long transmitted=Long.MIN_VALUE;
    private record Return(HubResonanceSession session,boolean trial,long tick) {}
    private final Map<ServerPlayer,Return> returns=new IdentityHashMap<>();

    private static final class Visit {
        final HubUmbraMusic.Stream stream;
        final UUID run;
        final HubResonanceTrial trial;
        HubResonanceSession session;
        HubResonanceSession.Player stats;
        BlockPos target;
        BlockPos next;
        long until;
        Profile tool;
        int serial,phase;
        long event,lastInput;
        Round round;
        boolean saving;
        boolean heart,conducted;
        final boolean modern;
        int slot=-1;
        long concert=Long.MIN_VALUE;
        final HubUmbraField field=new HubUmbraField();

        Visit(UUID run,ServerPlayer p,HubResonanceTrial trial) {
            this.run=run;
            this.trial=trial;
            modern=HubResonanceNetwork.showsEvents(p);
            stream=new HubUmbraMusic.Stream(p);
        }
        void send(ServerPlayer p) {
            HubResonanceNetwork.send(p,new Beat(serial,target,saving?Beat.SAVING:next!=null?Beat.SPHERE:round==null?Beat.IDLE:round.pattern,
                    round==null?0:round.marks,tool,round==null||saving?List.of():round.music));
        }
    }

    HubResonanceMining(HubReactor reactor,HubResonanceWorld world) {
        this.reactor=reactor;
        this.world=world;
        music=new HubUmbraMusic(reactor);
    }

    void open(UUID run,long event,HubResonanceStore.Board board) {
        if (opening!=null && opening.run.equals(run) && opening.event==event) return;
        opening=new HubResonanceSession(run,event);
        transmitted=Long.MIN_VALUE;
        merge(run,board);
    }

    void advance(HubResonanceSession session,long now,long left,int miners) {
        session.anomaly.tick(now,left,session.bursts(),session.shared(now),miners);
    }

    private void broadcastWave() {
        var plan=reactor.progress();
        if(plan==null || !opening.run.equals(plan.run))return;
        for(var observer:reactor.server.getPlayerList().getPlayers()) {
            if(observer.serverLevel()==reactor.server.overworld() && world.trial(observer)==null)
                wave(observer,plan);
        }
    }

    private BlockPos coreTarget(HubReactorPlan plan) {
        // A terminal project keeps its physical binding in the lobby's world data.
        var site=plan.site;
        if (!site.gui()) return new BlockPos(site.x(),site.y()+30,site.z());
        return reactor.installation==null ? null : reactor.installation.coreTarget(plan.run);
    }

    void wave(ServerPlayer observer,HubReactorPlan plan) {
        var wave=new HubUmbraEvent.View(TRANSFER,0,1000,0,0);
        HubResonanceNetwork.event(observer,wave,coreTarget(plan));
    }

    void merge(UUID run,HubResonanceStore.Board board) {
        if (opening!=null && board!=null && opening.run.equals(run) && opening.event==board.start())
            board.players().forEach((id,miner)->opening.balance(id,miner.total(),miner.last()));
    }

    void station(ServerPlayer p,HubReactorPlan plan) {
        long now=Util.getMillis();
        if (opening==null || !opening.shared(now)) return;
        HubResonanceNetwork.sendPulse(p,opening.pulse(null,now),coreTarget(plan));
    }

    String results(ServerPlayer p) {
        if (p.serverLevel()!=reactor.server.overworld()) return "Посмотри итоги после возвращения на станцию.";
        var trial=world.trial(p);
        var session=trial==null?opening:trial.session;
        if (session==null || !session.has(p.getUUID())) return "Сначала побывай в Умбре.";
        if (session.join(p.getUUID()).pending>0 || session.pending>0 && !reactor.resonance.available())
            return "Дождись подтверждения добычи.";
        returns.remove(p);
        HubResonanceNetwork.report(p,session.results(p.getUUID(),trial!=null,trial==null&&!reactor.resonance.available()));
        return null;
    }

    private void reports(boolean open) {
        var it=returns.entrySet().iterator();
        while (it.hasNext()) {
            var entry=it.next();
            var p=entry.getKey();
            var r=entry.getValue();
            var session=r.session();
            var trial=world.trial(p);
            long elapsed=reactor.clock()-r.tick();
            if (!p.connection.connection.isConnected() || !p.isAlive() || p.isSpectator() || elapsed>400
                    || trial!=null && trial.session!=session) { it.remove(); continue; }
            boolean ended=r.trial()?trial==null:!open || session!=opening;
            if (elapsed<5 || p.serverLevel()!=reactor.server.overworld()
                    || (ended?session.pending>0:session.join(p.getUUID()).pending>0)) continue;
            it.remove();
            HubResonanceNetwork.report(p,session.results(p.getUUID(),r.trial(),ended));
        }
    }

    private void pulse(ServerPlayer p,Visit v,long now) {
        HubResonanceNetwork.sendPulse(p,v.session.pulse(v.stats,now),null);
    }
    void reloadMusic(net.minecraft.commands.CommandSourceStack caller) {
        music.reload(caller,()->visits.forEach((p,v)->{
            music.reset(v.stream);
            if (v.round!=null && !v.saving) idle(p,v);
        }));
    }
    void requestMusic(ServerPlayer p,String hash) {
        var v=visits.get(p);
        if (v!=null && world.inside(p)) music.request(v.stream,hash);
    }
    void enter(ServerPlayer p) {
        var test=world.trial(p);
        var v=new Visit(test==null?reactor.progress().run:test.token,p,test);
        returns.remove(p);
        v.session=test==null?opening:test.session;
        if (v.session==null) { world.leave(p);return; }
        visits.put(p,v);
        music.sync(p,Util.getMillis());
        if (test!=null) {
            equip(p,v,test.tool());
            return;
        }
        UUID id=p.getUUID();
        reactor.async(()->reactor.store.resonance.tool(v.run,id,false),profile->equip(p,v,profile),()->{
            if (visits.get(p)==v) {
                p.sendSystemMessage(Component.literal("Не удалось получить кирку. Попробуй войти позже."));
                world.leave(p);
            }
        });
    }

    private void equip(ServerPlayer p,Visit v,Profile profile) {
        if (visits.get(p)!=v || !world.inside(p)) return;
        v.target=next(p,null);
        if (v.target==null || !HubResonanceTool.give(p,profile)) {
            p.sendSystemMessage(Component.literal(v.target==null?"Умбра · Не найдены жилы":"Освободи слот на панели быстрого доступа"));
            world.leave(p);
            return;
        }
        v.tool=profile;
        v.stats=v.session.join(p.getUUID());
        pulse(p,v,Util.getMillis());
        idle(p,v);
        p.sendSystemMessage(Component.literal((v.trial==null?"Умбра":"Тест Умбры · Без зачёта")+
                " · Найди парящий кристалл. ЛКМ по аметисту внизу, затем бей в такт. Нужно 3 из 5."
                +" Вернуться — /umbra return. Кузница в хабе — /resonance forge."));
    }

    void updateTrial(ServerPlayer p,HubResonanceTrial test) {
        var v=visits.get(p);
        if (v==null || v.trial!=test || !world.inside(p)) return;
        v.session=test.session;
        v.stats=v.session.join(p.getUUID());
        v.stats.breakChain();
        pulse(p,v,Util.getMillis());
        v.tool=test.tool();
        HubResonanceTool.refresh(p,v.tool);
        idle(p,v);
    }

    boolean pending(ServerPlayer p) { return requests.getOrDefault(p,0L)==Long.MAX_VALUE; }

    void leave(ServerPlayer p) {
        requests.remove(p);
        var v=visits.remove(p);
        if (v!=null) {
            v.field.clear(p);
            if (v.stats!=null) {
                v.stats.breakChain();
                if (v.stats.attempts>0) returns.put(p,new Return(v.session,v.trial!=null,reactor.clock()));
            }
            music.leave(v.stream);
            HubResonanceTool.clear(p);
        }
    }

    void smithy(ServerPlayer p,UUID craft) {
        if (p.serverLevel()!=reactor.server.overworld() || p.isSpectator() || !p.isAlive()) return;
        long tick=reactor.clock();
        if (requests.getOrDefault(p,0L)>tick) return;
        var test=world.trial(p);
        if (test!=null) {
            if (!test.valid(Util.getMillis(),p.hasPermissions(3),false)) return;
            var profile=craft==null?test.tool():test.forge(craft);
            if (profile==null) return;
            requests.put(p,craft==null?tick:tick+4);
            HubResonanceNetwork.smithy(p,test.token,profile,craft!=null);
            if (craft==null) p.sendSystemMessage(Component.literal("Тестовая кузница · Осколки и кирка действуют только до конца теста."));
            return;
        }
        var plan=reactor.progress();
        if (plan==null || !plan.phased() || craft!=null && !craft.equals(plan.run)) {
            p.sendSystemMessage(Component.literal("Кузница · Нужен текущий проект «Аврора»"));
            return;
        }
        requests.put(p,Long.MAX_VALUE);
        UUID id=p.getUUID();
        reactor.async(()->reactor.store.resonance.tool(plan.run,id,craft!=null),result->{
            if (craft!=null && result!=null && result.forged()) reactor.guide.refresh(id, HubGuide.SMITH);
            if (!requests.containsKey(p)) return;
            requests.put(p,craft==null?tick:reactor.clock()+4);
            if (p.serverLevel()!=reactor.server.overworld() || !p.connection.connection.isConnected()) return;
            if (result==null || reactor.progress()==null || !plan.run.equals(reactor.progress().run)) {
                p.sendSystemMessage(Component.literal("Кузница · Проект изменился"));
                return;
            }
            HubResonanceNetwork.smithy(p,plan.run,result,craft!=null);
        },()->{
            requests.remove(p);
            p.sendSystemMessage(Component.literal("Кузница недоступна. Открой её повторно."));
        });
    }

    private static BlockPos next(ServerPlayer p,BlockPos previous) {
        List<BlockPos> choices=new ArrayList<>();
        for (var pos:VEINS) {
            if (previous!=null && pos.distSqr(previous)<121) continue;
            if (p.level().getBlockState(pos).is(Blocks.AMETHYST_BLOCK)) choices.add(pos);
        }
        return choices.isEmpty()?null:choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
    }
    private void idle(ServerPlayer p,Visit v) {
        if (v.round!=null && !v.round.done() && v.stats.combo>0) {
            v.stats.breakChain();
            HubResonanceTool.glow(p,false);
            pulse(p,v,Util.getMillis());
        }
        if(v.next!=null) {
            v.target=v.next;
            v.next=null;
        }
        v.serial=++sequence;
        v.saving=false;
        v.round=null;
        v.heart=false;
        v.conducted=false;
        v.send(p);
    }
    private boolean near(ServerPlayer p,Visit v) {
        return world.inside(p) && HubResonanceTool.equipped(p,v.tool)
                && (v.heart || p.getEyePosition().distanceToSqr(v.target.getCenter())<25
                && p.canReach(v.target,0) && p.level().getBlockState(v.target).is(Blocks.AMETHYST_BLOCK));
    }

    // Test visits are pinned to their own token, even when a scheduled opening begins.
    private boolean current(Visit v) {
        return v.trial!=null || v.session==opening && reactor.resonance.available() && v.event==reactor.resonance.session()
                && reactor.progress().phase()==v.phase;
    }

    // One optional precision shot after a credited series. No client-supplied hit or XP value.
    private void shoot(ServerPlayer p,Visit v,long now) {
        if(now>v.until || !world.inside(p) || !HubResonanceTool.equipped(p,v.tool)
                || !current(v))return;
        var orb=Beat.sphere(v.target,v.serial);
        var eye=p.getEyePosition();
        var hit=new net.minecraft.world.phys.AABB(orb,orb).inflate(.29).clip(eye,eye.add(p.getLookAngle().scale(7)));
        if(hit.isEmpty() || p.pick(7,1,false).getLocation().distanceToSqr(eye)<hit.get().distanceToSqr(eye))return;
        v.saving=true;
        var id=p.getUUID();
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.9f,1.9f);
        p.serverLevel().sendParticles(p,net.minecraft.core.particles.ParticleTypes.END_ROD,false,
                orb.x,orb.y,orb.z,18,.13,.13,.13,.06);
        if (v.trial!=null) {
            sphereResult(p,v,v.trial.sphere());
            return;
        }
        v.session.begin(v.stats);
        reactor.async(()->reactor.store.resonance.sphere(v.run,v.phase,v.event,id),
                result->{v.session.end(v.stats);sphereResult(p,v,result);},
                ()->{v.session.end(v.stats);if(visits.get(p)==v)idle(p,v);});
    }

    private void sphereResult(ServerPlayer p,Visit v,Profile result) {
        if (result!=null) v.stats.sphere();
        if(visits.get(p)!=v || !world.inside(p))return;
        if(result!=null) {
            boolean level=result.level()>v.tool.level();
            v.tool=result;
            if(level) {
                HubResonanceTool.refresh(p,result);
                HubResonanceTool.glow(p,v.stats.combo>=GLINT);
            }
            p.displayClientMessage(Component.literal("Искра Шва · +1 опыта"+(level?" · Уровень "+result.level():"")),true);
        }
        idle(p,v);
    }

    void strike(ServerPlayer p,int serial) {
        var v=visits.get(p);
        if (v==null || v.tool==null || v.saving || v.serial!=serial) return;
        long now=Util.getMillis();
        if (now-v.lastInput<110) return;
        v.lastInput=now;
        if(v.next!=null) {
            shoot(p,v,now);
            return;
        }
        var anomaly=v.session.anomaly;
        if (v.round==null && v.modern && (anomaly.live(HEART,now) || anomaly.warning(HEART,now) && anomaly.age(now)>-9000
                || anomaly.live(EVAC,now) && anomaly.age(now)>51000))return;
        if (v.round==null && (v.session.boosted(v.stats,now) || v.modern && anomaly.live(GOLD,now))
                && p.pick(5,1,false) instanceof BlockHitResult aimed && aimed.getType()==HitResult.Type.BLOCK
                && (v.session.boosted(v.stats,now) || aimed.getBlockPos().equals(VEINS.get(0)) || anomaly.done())
                && VEINS.contains(aimed.getBlockPos()) && world.inside(p) && HubResonanceTool.equipped(p,v.tool)
                && p.canReach(aimed.getBlockPos(),0) && p.level().getBlockState(aimed.getBlockPos()).is(Blocks.AMETHYST_BLOCK))
            v.target=aimed.getBlockPos();
        if (!near(p,v)) return;
        if (v.round==null) {
            var plan=reactor.progress();
            if (v.trial==null && (plan==null || !plan.run.equals(v.run) || v.session!=opening || !reactor.resonance.available())) return;
            if (!(p.pick(5,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                    || !v.target.equals(hit.getBlockPos())) return;
            if (v.trial==null) {
                v.phase=plan.phase();
                v.event=reactor.resonance.session();
            }
            music.sync(p,now);
            v.round=new Round(now,p.latency,ThreadLocalRandom.current(),music.notes(p,now));
            v.serial=++sequence;
            v.send(p);
        } else {
            if (!current(v)) return;
            int before=v.round.marks;
            int result=v.round.strike(now);
            if (v.heart && result>0) v.conducted=true;
            if (result>0) p.playNotifySound(result==MISS?SoundEvents.NOTE_BLOCK_BASS.value():SoundEvents.AMETHYST_BLOCK_HIT,
                    SoundSource.PLAYERS,.85f,result==EXACT?1.85f:result==HIT?1.22f:.75f);
            if (v.round.marks!=before) {
                scored(p,v,before,now);
                v.send(p);
            }
        }
    }

    private void scored(ServerPlayer p,Visit v,int before,long now) {
        int old=v.stats.combo;
        boolean shared=v.session.shared(now);
        v.session.scored(v.stats,before,v.round.marks,v.trial==null?active:1,now);
        int combo=v.stats.combo;
        if ((old>=GLINT)!=(combo>=GLINT)) HubResonanceTool.glow(p,combo>=GLINT);
        if (combo!=old && (combo==GLINT || combo==SPARKS || combo==BONUS || combo==SURGE || combo==WAVE))
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE,SoundSource.PLAYERS,.75f,1+combo*.017f);
        if (!shared && v.session.shared(now)) {
            for (var entry:visits.entrySet()) {
                var other=entry.getValue();
                if (other.session!=v.session || other.stats==null) continue;
                var miner=entry.getKey();
                pulse(miner,other,now);
                miner.playNotifySound(SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.8f,1.3f);
                miner.displayClientMessage(Component.literal("Сверхрезонанс · Все жилы активны · Добыча ×2 на 30 с")
                        .withStyle(ChatFormatting.GOLD),true);
            }
        } else pulse(p,v,now);
    }

    private void heart(ServerPlayer p,Visit v,long now) {
        var a=v.session.anomaly;
        if(!a.live(HEART,now) || v.saving || v.stats==null || !v.modern)return;
        if(v.next!=null)idle(p,v);
        if(v.round!=null)return;
        int slot=a.slot(now);
        if(slot<0 || v.concert==a.start() && v.slot==slot || !HubResonanceTool.equipped(p,v.tool))return;
        var plan=reactor.progress();
        if(v.trial==null) {
            if(plan==null || !reactor.resonance.available())return;
            v.phase=plan.phase();
            v.event=reactor.resonance.session();
        }
        v.heart=true;
        v.slot=slot;
        v.concert=a.start();
        v.serial=++sequence;
        v.round=new Round(now,p.latency,ThreadLocalRandom.current(),HubUmbraEvent.delayNotes(a.delay(now,slot)));
        v.send(p);
    }

    void tick(int active,boolean open) {
        this.active=active;
        reports(open);
        long now=Util.getMillis();
        if(opening!=null) {
            var a=opening.anomaly;
            if(open) {
                advance(opening,now,reactor.resonance.remaining(),active);
                if(a.live(HEART,now) && a.done() && a.age(now)>=HubUmbraEvent.BREAK && transmitted!=a.start()) {
                    transmitted=a.start();
                    broadcastWave();
                }
            } else if(wasOpen && opening.hasCrystals() && (a.kind()==EVAC || reactor.resonance.quotaReached())) {
                broadcastWave();
            }
        }
        wasOpen=open;
        boolean trackChanged=music.tick(now);
        if (visits.isEmpty()) return;
        var plan=reactor.progress();
        for (var entry:List.copyOf(visits.entrySet())) {
            ServerPlayer p=entry.getKey();
            var v=entry.getValue();
            if (v.trial!=world.trial(p) || !world.inside(p) || v.trial==null &&
                    (plan==null || !plan.run.equals(v.run) || v.session!=opening)) {
                world.leave(p);
                continue;
            }
            if (v.stats!=null && reactor.clock()%5==0) pulse(p,v,now);
            if(v.modern && v.stats!=null) {
                if(v.heart && !v.saving && v.concert!=v.session.anomaly.start())idle(p,v);
                v.field.tick(p,v.session.anomaly,v.stats.pouch,now,reactor.clock(),v.round!=null);
                heart(p,v,now);
            }
            if (trackChanged) music.reset(v.stream);
            else if (reactor.clock()%200==0 && v.round==null) music.sync(p,now);
            if(v.next!=null && !v.saving && (now>=v.until || v.target.distToCenterSqr(p.position())>36
                    || !current(v)))
                idle(p,v);
            if (v.round==null || v.saving) continue;
            if (!near(p,v) || !current(v)) {
                idle(p,v);
                continue;
            }
            int before=v.round.marks;
            v.round.advance(now);
            if (before!=v.round.marks) scored(p,v,before,now);
            if (!v.round.done()) {
                if (before!=v.round.marks) v.send(p);
                continue;
            }
            Score score=v.round.score();
            var a=v.session.anomaly;
            if(v.heart && v.conducted && a.start()==v.concert)a.sing(v.slot,p.getUUID(),score);
            if (!score.success()) {
                if(!v.heart)p.displayClientMessage(Component.literal("Попадания "+score.hits()+"/5 · Ещё раз — ЛКМ по жиле"),true);
                idle(p,v);
                continue;
            }
            v.saving=true;
            v.send(p);
            var source=a.kind();
            long trigger=a.start();
            boolean live=v.modern && a.live(source,now);
            boolean gold=live && source==GOLD && (v.target.equals(VEINS.get(0)) || a.done());
            boolean bonus=live && (source==ECLIPSE && score.hits()==5 || source==HEART && a.done());
            var basic=v.session.boost(v.stats,now);
            var bag=v.stats.pouch;
            int drops=bag.spend();
            var boost=new Boost(basic.combo(),basic.doubleYield() || gold,drops+(bonus?1:0));
            boolean contributes=live && (gold || source==COLLAPSE);
            if (v.trial!=null) {
                int amount=v.trial.mine(reactor.resonance.rules(),score,boost);
                if(contributes)a.stabilize(source,trigger);
                v.session.balance(p.getUUID(),v.trial.crystals(),now);
                v.stats.xp+=amount;
                finish(p,v,score,v.trial.tool(),amount);
                continue;
            }
            v.session.begin(v.stats);
            reactor.resonance.mine(p,score,boost,hit->{
                v.session.end(v.stats);
                if (hit!=null) {
                    if(contributes)a.stabilize(source,trigger);
                    v.session.balance(p.getUUID(),hit.miner().total(),hit.miner().last());
                    v.stats.xp+=hit.amount();
                } else bag.bank+=drops;
                if (visits.get(p)!=v || !world.inside(p)) return;
                if (hit==null) idle(p,v);
                else finish(p,v,score,hit.profile(),hit.amount());
            });
        }
    }

    private void finish(ServerPlayer p,Visit v,Score score,Profile earned,int amount) {
        var previous=v.tool;
        v.tool=earned;
        if (v.tool.level()>previous.level()) {
            HubResonanceTool.refresh(p,v.tool);
            HubResonanceTool.glow(p,v.stats.combo>=GLINT);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP,SoundSource.PLAYERS,.75f,1.15f);
            p.sendSystemMessage(Component.literal("Камертон · Уровень "+v.tool.level()+" · +"+v.tool.bonus()+"% к добыче").withStyle(ChatFormatting.AQUA));
        }
        int shards=v.tool.shards()-previous.shards();
        p.displayClientMessage(Component.literal("Попадания "+score.hits()+"/5 · Точно "+score.perfect()
                +" · +"+amount+(v.trial==null?" в реактор":" тестовых, без зачёта")+(shards>0?" · Осколки +"+shards:"")).withStyle(ChatFormatting.AQUA),true);
        if (v.tool.canForge() && !previous.canForge()) hint(p);
        if(v.heart) { idle(p,v);return; }
        var next=next(p,v.target);
        if (next==null) {
            p.sendSystemMessage(Component.literal("Умбра · Доступные жилы закончились"));
            world.leave(p);
            return;
        }
        var a=v.session.anomaly;
        long now=Util.getMillis();
        if(v.tool.forged() && v.tool.nextXp()>=0 && current(v) && !a.live(HEART,now)
                && !(v.modern && a.live(EVAC,now) && a.age(now)>36500)) {
            v.next=next;
            v.until=Util.getMillis()+Beat.TARGET_MS+latency(p.latency);
            v.round=null;
            v.saving=false;
            v.serial=++sequence;
            v.send(p);
            return;
        }
        v.target=next;
        idle(p,v);
    }
    static void hint(ServerPlayer p) {
        p.sendSystemMessage(Component.literal("Осколки собраны! В хабе выкуй личную кирку «Камертон»  ")
                .withStyle(ChatFormatting.LIGHT_PURPLE).append(HubReactorAnnouncements.link("Кузница","/resonance forge")));
    }
}
