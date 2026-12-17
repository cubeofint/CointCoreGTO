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

/** Lives on the server thread. Packets contain only the last server-issued turn number. */
final class HubResonanceMining {
    private final HubReactor reactor;
    private final HubResonanceWorld world;
    final HubUmbraMusic music;
    private final Map<ServerPlayer,Visit> visits=new IdentityHashMap<>();
    private final Map<ServerPlayer,Long> requests=new IdentityHashMap<>();
    private int sequence;
    static final List<BlockPos> VEINS=UmbraIsland.VEINS.stream().map(c->new BlockPos(c.x(),c.y(),c.z())).toList();

    private static final class Visit {
        final HubUmbraMusic.Stream stream;
        final UUID run;
        final HubResonanceTrial trial;
        BlockPos target;
        BlockPos next;
        long until;
        Profile tool;
        int serial,phase;
        long event,lastInput;
        Round round;
        boolean saving;

        Visit(UUID run,ServerPlayer p,HubResonanceTrial trial) {
            this.run=run;
            this.trial=trial;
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
        idle(p,v);
        p.sendSystemMessage(Component.literal((v.trial==null?"Умбра":"Тест Умбры · Без зачёта")+
                " · Найди парящий кристалл. ЛКМ по аметисту внизу, затем бей в такт. Нужно 3 из 5."
                +" Вернуться — /umbra return. Кузница в хабе — /resonance forge."));
    }

    void updateTrial(ServerPlayer p,HubResonanceTrial test) {
        var v=visits.get(p);
        if (v==null || v.trial!=test || !world.inside(p)) return;
        v.tool=test.tool();
        HubResonanceTool.refresh(p,v.tool);
        idle(p,v);
    }

    boolean pending(ServerPlayer p) { return requests.getOrDefault(p,0L)==Long.MAX_VALUE; }

    void leave(ServerPlayer p) {
        requests.remove(p);
        var v=visits.remove(p);
        if (v!=null) {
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
        if(v.next!=null) {
            v.target=v.next;
            v.next=null;
        }
        v.serial=++sequence;
        v.saving=false;
        v.round=null;
        v.send(p);
    }
    private boolean near(ServerPlayer p,Visit v) {
        return world.inside(p) && HubResonanceTool.equipped(p,v.tool)
                && p.getEyePosition().distanceToSqr(v.target.getCenter())<25
                && p.canReach(v.target,0) && p.level().getBlockState(v.target).is(Blocks.AMETHYST_BLOCK);
    }

    // Test visits are pinned to their own token, even when a scheduled opening begins.
    private boolean current(Visit v) {
        return v.trial!=null || reactor.resonance.available() && v.event==reactor.resonance.session()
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
        reactor.async(()->reactor.store.resonance.sphere(v.run,v.phase,v.event,id),
                result->sphereResult(p,v,result),()->{if(visits.get(p)==v)idle(p,v);});
    }

    private void sphereResult(ServerPlayer p,Visit v,Profile result) {
        if(visits.get(p)!=v || !world.inside(p))return;
        if(result!=null) {
            boolean level=result.level()>v.tool.level();
            v.tool=result;
            if(level)HubResonanceTool.refresh(p,result);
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
        if (!near(p,v)) return;
        if (v.round==null) {
            var plan=reactor.progress();
            if (v.trial==null && (plan==null || !plan.run.equals(v.run) || !reactor.resonance.available())) return;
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
            int before=v.round.marks;
            int result=v.round.strike(now);
            if (result>0) p.playNotifySound(result==MISS?SoundEvents.NOTE_BLOCK_BASS.value():SoundEvents.AMETHYST_BLOCK_HIT,
                    SoundSource.PLAYERS,.85f,result==EXACT?1.85f:result==HIT?1.22f:.75f);
            if (v.round.marks!=before) v.send(p);
        }
    }

    void tick() {
        long now=Util.getMillis();
        boolean trackChanged=music.tick(now);
        if (visits.isEmpty()) return;
        var plan=reactor.progress();
        for (var entry:List.copyOf(visits.entrySet())) {
            ServerPlayer p=entry.getKey();
            var v=entry.getValue();
            if (v.trial!=world.trial(p) || !world.inside(p) || v.trial==null && (plan==null || !plan.run.equals(v.run))) {
                world.leave(p);
                continue;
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
            if (!v.round.done()) {
                if (before!=v.round.marks) v.send(p);
                continue;
            }
            Score score=v.round.score();
            if (!score.success()) {
                p.displayClientMessage(Component.literal("Попадания "+score.hits()+"/5 · Ещё раз — ЛКМ по жиле"),true);
                idle(p,v);
                continue;
            }
            v.saving=true;
            v.send(p);
            if (v.trial!=null) {
                int amount=v.trial.mine(reactor.resonance.rules(),score);
                finish(p,v,score,v.trial.tool(),amount);
                continue;
            }
            reactor.resonance.mine(p,score,hit->{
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
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP,SoundSource.PLAYERS,.75f,1.15f);
            p.sendSystemMessage(Component.literal("Камертон · Уровень "+v.tool.level()+" · +"+v.tool.bonus()+"% к добыче").withStyle(ChatFormatting.AQUA));
        }
        int shards=v.tool.shards()-previous.shards();
        p.displayClientMessage(Component.literal("Попадания "+score.hits()+"/5 · Точно "+score.perfect()
                +" · +"+amount+(v.trial==null?" в реактор":" тестовых, без зачёта")+(shards>0?" · Осколки +"+shards:"")).withStyle(ChatFormatting.AQUA),true);
        if (v.tool.canForge() && !previous.canForge()) hint(p);
        var next=next(p,v.target);
        if (next==null) {
            p.sendSystemMessage(Component.literal("Умбра · Доступные жилы закончились"));
            world.leave(p);
            return;
        }
        if(v.tool.forged() && v.tool.nextXp()>=0 && current(v)) {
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
