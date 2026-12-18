package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.TimeUnit;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRules.*;
import static Crazer.cubeofinterest.cointcoregto.HubResonanceStore.*;

/** One shared portal on the lobby. Game nodes only announce the event and display its results. */
final class HubResonance {
    private final HubReactor r;
    private final HubResonanceStore store;
    final HubResonanceWorld world;
    private final Set<UUID> busy=new HashSet<>();
    private final Map<UUID,Miner> recent=new HashMap<>();
    private Options options;
    private Board board;
    private UUID run;
    private long synced, nextRead, lastWindow, announced, session;
    private boolean reading, writing, wasOpen;
    private long closing;
    private int notice=16, active;
    private static final DateTimeFormatter HMS=DateTimeFormatter.ofPattern("HH:mm").withZone(MSK);

    HubResonance(HubReactor reactor) {
        r=reactor;
        store=r.store.resonance;
        world=r.settings.lobby()?new HubResonanceWorld(r):null;
    }

    private long now() { return options==null?0:options.now()+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-synced); }
    private boolean fresh() { return options!=null && now()-options.now()<=20_000 && r.fresh(); }
    private Window window() {
        var p=r.progress();
        return p==null || options==null?Window.NONE:options.window(p.site.demo(),now());
    }

    private void poll() {
        if (reading || r.clock()<nextRead) return;
        reading=true;
        UUID expected=run;
        Boolean ready=world==null?null:world.ready();
        var w=window();
        boolean stats=board==null || w.open(now()) || wasOpen || lastWindow!=w.start();
        nextRead=r.clock()+100;
        r.async(()->store.poll(expected,ready,stats), snapshot->{
            reading=false;
            if (!java.util.Objects.equals(run,snapshot.run())) return;
            options=snapshot.options();
            r.gate.update(run,snapshot.gate());
            synced=System.nanoTime();
            if (snapshot.board()!=null) {
                board=snapshot.board();
                if (world!=null && board.start()==window().start()) {
                    recent.clear();
                    recent.putAll(board.players());
                    session=board.start();
                    world.mining.merge(run,board);
                }
            }
        },()->{reading=false;nextRead=r.clock()+160;});
    }

    HubArrival arrival(long epoch,HubReactorPlan plan) {
        int i=plan.resonanceIndex();
        long clock=now();
        var w=window();
        HubArrival.Gate gate;
        if (i<0) gate=HubArrival.Gate.INACTIVE;
        else if (plan.site.paused()) gate=HubArrival.Gate.PAUSED;
        else if (plan.remaining(0,i)==0) gate=HubArrival.Gate.QUOTA;
        else if (!fresh()) gate=HubArrival.Gate.UNKNOWN;
        else if (!enabled(plan,i,clock)) gate=HubArrival.Gate.UNAVAILABLE;
        else if (w.open(clock)) gate=HubArrival.Gate.OPEN;
        else if (w.charging(clock)) gate=HubArrival.Gate.CHARGING;
        else if (w.start()>clock) gate=HubArrival.Gate.NEXT;
        else gate=HubArrival.Gate.MANUAL;
        return HubArrival.snapshot(epoch,plan,gate,w.left(clock));
    }

    private boolean enabled(HubReactorPlan p,int index,long clock) {
        return index>=0 && fresh() && r.gate.repaired(p) && options.ready()>clock && (world==null || world.ready())
                && !p.site.paused() && p.remaining(0,index)>0;
    }

    void tick() {
        if (world!=null && !musicStarted) {
            musicStarted=true;
            world.mining.reloadMusic(null);
        }
        var p=r.progress();
        UUID key=p==null?null:p.run;
        if (!java.util.Objects.equals(run,key)) {
            run=key; nextRead=0; options=null; board=null; recent.clear();
            session=lastWindow=announced=0; wasOpen=charging=open=false; active=0; notice=16;
        }
        poll();
        if (r.clock()%20!=0) {
            if (world!=null) world.tick(charging,open,active);
            return;
        }
        long clock=now();
        var w=window();
        int i=p==null?-1:p.resonanceIndex();
        boolean enabled=enabled(p,i,clock);
        charging=enabled && w.charging(clock);
        open=enabled && w.open(clock);
        if (w.start()!=lastWindow) {
            lastWindow=w.start();notice=16;
            if (wasOpen) nextRead=0;
        }
        if (open && session!=w.start()) { recent.clear(); session=w.start(); }
        if (enabled && clock<w.start() && w.left(clock)<=15*MINUTE) {
            int m=w.left(clock)<=5*MINUTE?5:15;
            if (notice>m) {
                notice=m;
                announce("Врата в хабе откроются в "+HMS.format(Instant.ofEpochMilli(w.start()))+" МСК"
                        +(m==5?" · Зарядка началась":""));
            }
        }
        if (open && (!wasOpen || announced!=w.start())) {
            announced=w.start();
            announce("Врата открыты в хабе до "+HMS.format(Instant.ofEpochMilli(w.end()))+" МСК · Вместе добываем больше!");
        }
        if (wasOpen && !open && fresh()) {
            long ended=announced;
            r.async(()->store.poll(key,null,true),snap->{
                if (!snap.run().equals(run)) return;
                board=snap.board();
                int participants=board.start()==ended?board.players().size():0;
                int total=participants==0?0:board.total();
                announce("Врата закрыты · Добытчиков "+participants+" · Кристаллов "+total+" · /resonance top");
                if(world!=null && participants>0) for(var user:r.server.getPlayerList().getPlayers()) {
                    if (board.players().containsKey(user.getUUID()))
                        user.sendSystemMessage(HubReactorAnnouncements.link("Итоги Умбры","/resonance results"));
                }
            },()->{});
        }
        wasOpen=open;
        if (world==null) return;
        active=open?active(clock,null):0;
        if (open) {
            closing=w.end();
            world.mining.open(run,session,board);
        }
        world.tick(charging,open,active);
        if (r.clock()%100!=0 && !charging && !open && !lastSentOpen) return;
        lastSentOpen=charging || open;
        var rules=options==null?DEFAULT:options.rules();
        for (var player:r.server.getPlayerList().getPlayers()) {
            if (world.trial(player)!=null) continue;
            if (open && player.serverLevel()==r.server.overworld()) world.mining.station(player,p);
            var miner=recent.get(player.getUUID());
            HubResonanceNetwork.send(player,new HubResonanceNetwork.State(world.center(),world.facing(),charging,open,
                    w.left(clock),active,rules.factor(active),rules.next(active),i<0?0:p.total(0,i),i<0?0:p.rows.get(i).normal(),
                    miner==null?0:miner.total(),i<0?"":p.rows.get(i).phase().label()));
        }
    }
    private boolean charging,open,lastSentOpen;

    HubResonanceRules rules() { return options==null ? DEFAULT : options.rules(); }

    private void announce(String text) {
        r.server.getPlayerList().broadcastSystemMessage(Component.literal("Резонанс Умбры · "+text+"  ")
                .withStyle(ChatFormatting.LIGHT_PURPLE).append(HubReactorAnnouncements.link("Подробнее","/resonance")),false);
    }

    private int active(long now,UUID joining) {
        int count=joining==null?0:1;
        for (var e:recent.entrySet()) {
            if (e.getKey().equals(joining) || now-e.getValue().last()>=ACTIVE) continue;
            var user=r.server.getPlayerList().getPlayer(e.getKey());
            if (user!=null && world.inside(user)) count++;
        }
        return count;
    }

    long session() { return session; }
    long remaining() { return Math.max(0,closing-now()); }
    boolean quotaReached() {
        var plan=r.progress();
        if(plan==null || !fresh())return false;
        int index=plan.resonanceIndex();
        return index>=0 && plan.remaining(0,index)==0 || plan.phased() && plan.complete();
    }
    boolean available() {
        var p=r.progress();
        int i=p==null?-1:p.resonanceIndex();
        long clock=now();
        return open && enabled(p,i,clock) && window().open(clock) && window().start()==session;
    }

    void mine(ServerPlayer user,HubResonanceRhythm.Score score,HubResonanceSession.Boost boost,Consumer<Hit> done) {
        if (world==null || world.trial(user)!=null || !world.inside(user) || !available() || !score.success()) { done.accept(null);return; }
        var p=r.progress();
        int i=p.resonanceIndex();
        long clock=now();
        UUID id=user.getUUID(), expected=p.run;
        if (!busy.add(id)) { done.accept(null);return; }
        String name=user.getGameProfile().getName();
        int players=active(clock,id), phase=p.phase();
        long event=session;
        r.async(()->store.mine(expected,phase,event,id,name,players,score,boost),hit->{
            busy.remove(id);
            if (!expected.equals(run)) { done.accept(null);return; }
            if (hit.plan()==null) {
                user.displayClientMessage(Component.literal(hit.message()),true);
                nextRead=0;
                done.accept(null);
                return;
            }
            if (session==event) recent.put(id,hit.miner());
            if (hit.miner()!=null) r.guide.refresh(id, HubGuide.UMBRA);
            r.accept(hit.plan());
            if (world.inside(user)) {
                user.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,1,1.25f);
            }
            done.accept(hit);
            if (hit.plan().remaining(0,i)==0) {
                announce("Собраны все кристаллы этапа «"+p.rows.get(i).phase().title+"»!");
                nextRead=0;
            }
        },()->{
            busy.remove(id);
            done.accept(null);
            user.sendSystemMessage(Component.literal("Не удалось подтвердить вклад. Проверьте /resonance top."));
        });
    }

    void settings(ServerPlayer player) {
        if (options!=null && HubReactorAdmin.allowed(player)) HubResonanceNetwork.show(player,options);
        else player.sendSystemMessage(Component.literal("Ожидание настроек Умбры"));
    }

    void save(ServerPlayer player,long revision,HubResonanceRules candidate) {
        if (!HubReactorAdmin.allowed(player)) return;
        change(()->store.save(revision,candidate),s->player.sendSystemMessage(Component.literal(s)));
    }

    private void change(java.util.concurrent.Callable<String> update,Consumer<String> reply) {
        if (writing || !fresh()) { reply.accept("Дождитесь обновления данных Умбры"); return; }
        writing=true;
        r.async(update,s->{
            writing=false; nextRead=0; r.refreshRules(); reply.accept(s);
        },()->{writing=false;reply.accept("Ошибка записи. Проверьте журнал сервера.");});
    }

    private boolean musicStarted;
    private String status() {
        if (!fresh()) return "Ожидание общей базы";
        var p=r.progress();
        String point=world!=null && world.center()!=null?" · Центр "+world.center().toShortString():"";
        String info="Резонанс Умбры · "+options.rules().times()+" МСК · "+options.rules().minutes()+" мин."+point;
        if (p==null || !p.phased()) return info+"\nНужен проект «Аврора» с девятью этапами.";
        if (p.complete()) return info+"\nВсе этапы уже собраны.";
        int i=p.resonanceIndex();
        if (i<0) return info+"\nУ этапа нет цели Умбры. Администратор хаба может подключить /resonance bind.";
        info+="\n"+p.rows.get(i).phase().label()+" · Кристаллы "+p.total(0,i)+"/"+p.rows.get(i).normal();
        if (p.remaining(0,i)==0) return info+" · Ждём поставок обеих нод";
        if (p.site.paused()) return info+" · Пауза";
        if (!r.gate.repaired(p)) return info+"\n"+r.gate.status();
        if (options.ready()<=now()) return info+" · Врата не готовы";
        var w=window();
        if (w.open(now())) return info+"\nВрата открыты · Осталось "+(w.left(now())/1000)+" с · ЛКМ киркой в такт · Кузница в хабе /resonance forge";
        return info+(p.site.demo()?" · Демо · ручное открытие":" · Следующее открытие в "+HMS.format(Instant.ofEpochMilli(w.start()))+" МСК");
    }

    private String top(CommandSourceStack source) {
        if (board==null || board.players().isEmpty()) return "Пока нет добычи Умбры";
        var result=new StringBuilder("Умбра · "+DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(MSK)
                .format(Instant.ofEpochMilli(board.start()))+" МСК · Собрано "+board.total());
        int rank=0;
        for (var entry:board.players().entrySet()) {
            rank++;
            if (rank>10 && !(source.getEntity() instanceof ServerPlayer p && p.getUUID().equals(entry.getKey()))) continue;
            result.append("\n").append(rank).append(". ").append(entry.getValue().name()).append(" · ").append(entry.getValue().total());
        }
        return result.toString();
    }

    private static HubResonance service(CommandSourceStack s) { return HubReactor.get(s.getServer()).resonance; }
    private static int reply(CommandSourceStack s,String text) { s.sendSuccess(()->Component.literal(text),false);return 1; }
    static void register(RegisterCommandsEvent event) {
        var previews=Commands.literal("event");
        for(var kind:HubUmbraEvent.Kind.values()) {
            if(kind==HubUmbraEvent.Kind.NONE || kind==HubUmbraEvent.Kind.TRANSFER)continue;
            previews.then(Commands.literal(kind.name().toLowerCase(java.util.Locale.ROOT))
                    .executes(c->trial(c.getSource(),"event_"+kind.name(),0)));
        }
        var root=Commands.literal("resonance").requires(s->HubReactor.get(s.getServer())!=null)
                .executes(c->reply(c.getSource(),service(c.getSource()).status()))
                .then(Commands.literal("status").executes(c->reply(c.getSource(),service(c.getSource()).status())))
                .then(Commands.literal("results").requires(s->s.getEntity() instanceof ServerPlayer && service(s).world!=null)
                        .executes(c->{
                            var source=c.getSource();
                            String error=service(source).world.mining.results(source.getPlayerOrException());
                            return error==null?1:reply(source,error);
                        }))
                .then(Commands.literal("repair").executes(c->reply(c.getSource(),service(c.getSource()).r.gate.status())))
                .then(Commands.literal("test").requires(s -> s.hasPermission(3) && s.getEntity() instanceof ServerPlayer player
                        && player.hasPermissions(3) && service(s).world!=null)
                        .executes(c->trial(c.getSource(),"status",0))
                        .then(previews)
                        .then(Commands.literal("start").executes(c->trial(c.getSource(),"start",30))
                                .then(Commands.argument("minutes",IntegerArgumentType.integer(1,120))
                                        .executes(c->trial(c.getSource(),"start",IntegerArgumentType.getInteger(c,"minutes")))))
                        .then(Commands.literal("stop").executes(c->trial(c.getSource(),"stop",0)))
                        .then(Commands.literal("reset").executes(c->trial(c.getSource(),"reset",0)))
                        .then(Commands.literal("level")
                                .then(Commands.argument("level",IntegerArgumentType.integer(1,HubResonanceRhythm.LEVELS.size()))
                                        .executes(c->trial(c.getSource(),"level",IntegerArgumentType.getInteger(c,"level"))))))
                .then(Commands.literal("warp").requires(s->s.getEntity() instanceof ServerPlayer && service(s).world!=null)
                        .executes(c->reply(c.getSource(),service(c.getSource()).world.warp(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("music").requires(s->HubReactorCommands.admin(s) && service(s).world!=null)
                        .executes(c->reply(c.getSource(),service(c.getSource()).world.mining.music.status()))
                        .then(Commands.literal("reload").executes(c->{
                            service(c.getSource()).world.mining.reloadMusic(c.getSource());
                            return 1;
                        })))
                .then(Commands.literal("top").executes(c->reply(c.getSource(),service(c.getSource()).top(c.getSource()))))
                .then(Commands.literal("forge").requires(s->s.getEntity() instanceof ServerPlayer && service(s).world!=null)
                        .executes(c->{
                            var p=c.getSource().getPlayerOrException();
                            if (p.serverLevel()!=p.server.overworld()) return reply(c.getSource(),"Вернись к вратам через /umbra return");
                            service(c.getSource()).world.mining.smithy(p,null);
                            return 1;
                        }))
                .then(Commands.literal("settings").requires(s->s.getEntity() instanceof ServerPlayer p && HubReactorAdmin.allowed(p))
                        .executes(c->{service(c.getSource()).settings(c.getSource().getPlayerOrException());return 1;}))
                .then(Commands.literal("place").requires(HubReactorCommands::admin).executes(c->{
                    var s=c.getSource();var svc=service(s);
                    String text=svc.world.place(s.getPlayerOrException());svc.nextRead=0;
                    return reply(s,text);
                }))
                .then(Commands.literal("remove").requires(HubReactorCommands::admin)
                        .then(Commands.literal("confirm").executes(c->{
                            var s=c.getSource();var svc=service(s);String text=svc.world.remove();svc.nextRead=0;
                            return reply(s,text);
                        })))
                .then(Commands.literal("bind").requires(HubReactorCommands::admin).executes(c->control(c.getSource(),-1)))
                .then(Commands.literal("start").requires(HubReactorCommands::admin)
                        .executes(c->control(c.getSource(),5))
                        .then(Commands.argument("minutes",IntegerArgumentType.integer(1,120))
                                .executes(c->control(c.getSource(),IntegerArgumentType.getInteger(c,"minutes")))))
                .then(Commands.literal("stop").requires(HubReactorCommands::admin).executes(c->control(c.getSource(),0)));
        event.getDispatcher().register(root);
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) return; // Normal and Expert have their legacy exit.
        event.getDispatcher().register(Commands.literal("umbra").requires(s->HubService.isLobby(s.getServer()))
                .then(Commands.literal("return").executes(c->{
                    var p=c.getSource().getPlayerOrException();
                    var r=HubReactor.get(p.server);
                    if (r==null || r.resonance.world==null || !r.resonance.world.inside(p)) return 0;
                    r.resonance.world.leave(p);return 1;
                })));
    }
    private static int trial(CommandSourceStack s,String action,int value) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return reply(s,service(s).world.test(s.getPlayerOrException(),action,value));
    }

    private static int control(CommandSourceStack s,int minutes) {
        var svc=service(s);
        var p=svc.r.progress();
        if (p==null) return reply(s,"Сначала запустите проект");
        if (minutes>0 && !svc.world.ready()) return reply(s,"Сначала установите врата · /resonance place");
        UUID actor=s.getEntity() instanceof ServerPlayer user?user.getUUID():new UUID(0,0);
        svc.change(minutes<0?()->svc.r.store.rules.bindResonance(p.run,actor):()->svc.store.control(p.run,minutes),
                text->reply(s,text));
        return 1;
    }
}
