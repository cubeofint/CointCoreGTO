package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorReplay.Summary;
import static Crazer.cubeofinterest.cointcoregto.HubReactorReplayNetwork.*;

/** Keep archive reads, including the season cut, out of the material delivery worker. */
final class HubReactorReplayService {
    private static final long REPORT_MS=15*60_000L;
    private static final byte[] EMPTY={};
    private final HubReactor core;
    private final HubReactorReplayStore store;
    private final ThreadPoolExecutor reader=new ThreadPoolExecutor(0,1,30,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(12),task->{
                var thread=new Thread(task,"CointCoreGTO-ConstructionHistory");
                thread.setDaemon(true);
                return thread;
            });
    private record Key(UUID run,long start) {}
    private record Request(ServerPlayer player,Query query) {}
    private record Data(List<Summary> shifts,byte[] tape) {}
    private record Cache(Key key,Data data,long until) {}
    private final Map<Key,List<Request>> requests=new HashMap<>();
    private final Set<UUID> seen=new HashSet<>();
    private Cache season,recent;
    private UUID current;
    private Summary result;
    private long nextPoll,nextSave,nextWarning;
    private boolean polling,saving;

    HubReactorReplayService(HubReactor core) {
        this.core=core;
        this.store=core.store.replays;
    }

    void close() { reader.shutdownNow(); }

    private <T> void read(Callable<T> action,Consumer<T> done) {
        try {
            reader.execute(()->{
                try {
                    var value=action.call();
                    core.callback(()->done.accept(value));
                } catch (Exception ex) {
                    core.callback(()->{
                        if (core.clock()>=nextWarning) {
                            LogManager.getLogger("CointCoreGTO:ConstructionHistory").warn("Cannot read construction history",ex);
                            nextWarning=core.clock()+1200;
                        }
                        done.accept(null);
                    });
                }
            });
        } catch (RejectedExecutionException full) { done.accept(null); }
    }

    void request(ServerPlayer p,Query q) {
        if (!core.views.replay(p,core,q)) return;
        if (q.start()==Long.MIN_VALUE) return;
        var key=new Key(core.progress().run,q.start());
        var request=new Request(p,q);
        if (!core.fresh()) { reply(request,key,null); return; }
        var cached=q.start()==Long.MAX_VALUE?season:recent;
        if (cached!=null && core.clock()<cached.until && cached.key.equals(key)) {
            reply(request,key,cached.data);
            return;
        }
        var waiting=requests.computeIfAbsent(key,k->new ArrayList<>());
        boolean loading=!waiting.isEmpty();
        waiting.removeIf(old->old.player==p);
        waiting.add(request);
        if (loading) return;
        read(()->{
            if (key.start<=0) return new Data(store.list(key.run,-key.start),EMPTY);
            var clip=key.start==Long.MAX_VALUE?store.season(key.run):store.read(key.run,key.start);
            return clip==null?null:new Data(List.of(),clip.encode());
        },data->{
            if (data!=null) {
                if (key.start==Long.MAX_VALUE) season=new Cache(key,data,core.clock()+200);
                else if (key.start>0) recent=new Cache(key,data,core.clock()+1200);
            }
            var group=requests.remove(key);
            if (group!=null) for (var r:group) reply(r,key,data);
        });
    }

    private void reply(Request request,Key key,Data data) {
        var p=request.player;
        var q=request.query;
        if (p.isRemoved() || !p.connection.connection.isConnected()
                || core.server.getPlayerList().getPlayer(p.getUUID())!=p
                || !core.views.dispatch(p,core,q.window(),false) || !key.run.equals(core.progress().run)) return;
        send(p,new Reply(q.window(),q.serial(),data==null?List.of():data.shifts,data==null?EMPTY:data.tape,data==null));
    }

    private void archive() {
        if (core.installation==null || saving || core.clock()<nextSave) return;
        var recorder=core.installation.history;
        var entry=recorder.pending();
        if (entry==null) return;
        saving=true;
        core.async(()->{
            store.save(entry.run(),entry.clip());
            return entry.clip().summary();
        },s->{
            saving=false;
            recorder.saved(entry);
            core.installation.setDirty();
            if (entry.run().equals(current)) accept(s);
        },()->{ saving=false; nextSave=core.clock()+200; });
    }

    private void accept(Summary s) {
        if (s==null || result!=null && s.start()<=result.start()) return;
        result=s;
        seen.clear();
        season=null;
    }

    void tick() {
        var plan=core.progress();
        if (plan!=null && !plan.run.equals(current)) {
            current=plan.run;
            seen.clear();
            result=null;
            season=recent=null;
            nextPoll=0;
        }
        archive();
        if (plan==null || !plan.site.gui() || !core.fresh() || core.clock()%20!=0) return;
        var players=core.server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        long now=core.installation==null?System.currentTimeMillis():core.shift.now();
        // Catch returning players after scheduled restarts without polling the archive all day.
        if (!polling && core.clock()>=nextPoll && (plan.site.demo() || now-HubReactorShift.at(now).start()<REPORT_MS+300_000)) {
            polling=true;
            nextPoll=core.clock()+120;
            UUID run=current;
            read(()->store.latest(run),s->{
                polling=false;
                if (run.equals(current)) accept(s);
            });
        }
        if (result==null || !recent(result,now)) return;
        for (var p:players) if (supported(p.connection.connection) && seen.add(p.getUUID()))
            p.sendSystemMessage(message(result));
    }

    static boolean recent(Summary s,long now) {
        long age=now-s.start()-s.duration();
        return age>=0 && age<REPORT_MS;
    }

    private static String pct(int n,int total) {
        int tenths=n*1000/total;
        return tenths/10+","+(tenths%10)+"%";
    }

    static Component message(Summary s) {
        return Component.literal("Реактор · Смена завершена  ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(pct(s.before(),s.total())+" → "+pct(s.after(),s.total())
                        +"  ·  Блоков установлено за смену — "+(s.after()-s.before())+"\n").withStyle(ChatFormatting.WHITE))
                .append(HubReactorAnnouncements.link("Смотреть повтор","/project replay "+s.start()))
                .append(HubReactorAnnouncements.link("Открыть проект","/project"));
    }
}
