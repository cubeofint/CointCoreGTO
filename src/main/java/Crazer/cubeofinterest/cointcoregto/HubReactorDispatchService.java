package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;

/** Main-thread subscriptions. All viewers of the same tab on this node share one poll. */
final class HubReactorDispatchService {
    private final HubReactor core;
    private final Map<ServerPlayer,Viewer> viewers=new HashMap<>();
    private record Viewer(UUID window,long expires,boolean build) {}
    private record Pulse(UUID run,Lane normal,Lane expert) {}
    private Pulse sent;
    private long nextWrite,retry,nextRead;
    private boolean reading,writing;
    private UUID flying;
    private final HubReactorBuildFeed feed;
    private final HubReactorOrbit orbit=new HubReactorOrbit();

    HubReactorDispatchService(HubReactor core) {
        this.core=core;
        this.feed=new HubReactorBuildFeed(core);
    }

    void subscribe(ServerPlayer player,UUID window) {
        subscribe(player,window,false);
    }

    void subscribe(ServerPlayer player,UUID window,boolean build) {
        if (core.views.dispatch(player,core,window,true))
            viewers.put(player,new Viewer(window,core.clock()+50,build));
    }

    private boolean eligible(ServerPlayer p,Viewer v) {
        return v.expires()>core.clock() && !p.isRemoved() && p.connection.connection.isConnected()
                && core.server.getPlayerList().getPlayer(p.getUUID())==p
                && core.views.dispatch(p,core,v.window(),false);
    }

    void zenith(ServerPlayer player,HubReactorZenithNetwork.Query q) {
        if (!core.views.zenith(player,core,q.window())) return;
        var plan=core.progress();
        var id=player.getUUID();
        String node=core.settings.lobby()?null:core.settings.node();
        var author=core.currentAuthor(player);
        if (!core.fresh()) {
            HubReactorZenithNetwork.send(player,q,null);
            return;
        }
        core.history.read(()->core.store.zenith.read(plan,node,id,author,q.before()),data->{
            if (player.isRemoved() || !player.connection.connection.isConnected()
                    || core.server.getPlayerList().getPlayer(id)!=player
                    || !core.views.dispatch(player,core,q.window(),false)) return;
            if (!core.fresh() || !java.util.Objects.equals(author,core.currentAuthor(player))) data=null;
            if (data!=null && node!=null) {
                var ports=ZenithDiagnostics.snapshot(player,core);
                data=new HubReactorZenith.Panel(data.side(),data.team(),data.now(),data.demo(),data.teamsReady(),
                        data.mine(),data.more(),data.goals(),ports);
            }
            HubReactorZenithNetwork.send(player,q,data);
        });
    }

    void tick() {
        long tick=core.clock();
        feed.publish();
        boolean sky=feed.due() && orbit.due(core);
        if (!sky && tick<nextRead && (viewers.isEmpty() || !feed.due())) return;
        viewers.entrySet().removeIf(e->!eligible(e.getKey(),e.getValue()));
        var plan=core.progress();
        if (flying!=null && (plan==null || !flying.equals(plan.run))) traffic(null,Flights.EMPTY);
        if (plan==null || !core.fresh()) return;
        UUID run=plan.run;
        if (sky || feed.due() && viewers.values().stream().anyMatch(Viewer::build)) {
            feed.read(sample->{
                if (sky) orbit.update(core,sample);
                viewers.forEach((p,v)->{
                    if (v.build() && eligible(p,v))
                        HubReactorBuildNetwork.send(p,v.window(),core.installation!=null,sample);
                });
            });
        }
        if (tick<nextRead || reading) return;
        boolean manifest=viewers.values().stream().anyMatch(v->!v.build());
        boolean air=core.installation==null && plan.site.gui()
                && core.server.overworld().players().stream().anyMatch(HubReactorDispatchNetwork::supportsTraffic);
        if (!manifest && !air) {
            nextRead=tick+10;
            return;
        }
        reading=true;
        nextRead=tick+20;
        core.async(()->core.store.dispatch.read(run,manifest),sample->{
            reading=false;
            if (core.progress()==null || !run.equals(core.progress().run) || !core.fresh()) return;
            if (air) traffic(run,sample.flights());
            if (!manifest) return;
            viewers.forEach((p,v)->{
                if (!v.build() && eligible(p,v)) HubReactorDispatchNetwork.send(p,v.window(),sample.panel());
            });
        },()->{ reading=false; nextRead=core.clock()+60; });
    }

    private void traffic(UUID run,Flights flights) {
        boolean clear=Flights.EMPTY.equals(flights);
        if (clear && flying==null) return;
        flying=clear?null:run;
        for (var player:core.server.overworld().players()) {
            if (HubReactorDispatchNetwork.supportsTraffic(player)) HubReactorDispatchNetwork.sendTraffic(player,flights);
        }
    }

    private static boolean same(Lane a,Lane b) {
        return a.dock()==b.dock() && a.first()==b.first() && a.last()==b.last()
                && a.waiting()==b.waiting() && a.preview()==b.preview() && b.elapsed()>=a.elapsed();
    }

    void publish(UUID run,Lane normal,Lane expert,long now) {
        if (writing || now<retry) return;
        if (now<nextWrite && sent!=null && run.equals(sent.run()) && same(sent.normal(),normal)
                && same(sent.expert(),expert)) return;
        writing=true;
        long captured=System.nanoTime();
        core.async(()->{
            core.store.dispatch.publish(run,normal,expert,captured);
            return new Pulse(run,normal,expert);
        },pulse->{
            writing=false;
            sent=pulse;
            nextWrite=now+5000;
        },()->{ writing=false; retry=now+5000; });
    }
}
