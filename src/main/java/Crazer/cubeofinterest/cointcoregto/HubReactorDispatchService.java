package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorDispatch.*;

/** Main-thread subscriptions. One read per second per occupied node, never one query per viewer. */
final class HubReactorDispatchService {
    private final HubReactor core;
    private final Map<ServerPlayer,Viewer> viewers=new HashMap<>();
    private record Viewer(UUID window,long expires) {}
    private record Pulse(UUID run,Lane normal,Lane expert) {}
    private Pulse sent;
    private long nextWrite,retry,nextRead;
    private boolean reading,writing;

    HubReactorDispatchService(HubReactor core) { this.core=core; }

    void subscribe(ServerPlayer player,UUID window) {
        if (core.views.dispatch(player,core,window,true))
            viewers.put(player,new Viewer(window,core.clock()+50));
    }

    private boolean eligible(ServerPlayer p,Viewer v) {
        return v.expires()>core.clock() && !p.isRemoved() && p.connection.connection.isConnected()
                && core.server.getPlayerList().getPlayer(p.getUUID())==p
                && core.views.dispatch(p,core,v.window(),false);
    }

    void tick() {
        long tick=core.clock();
        if (viewers.isEmpty() || tick<nextRead || reading) return;
        viewers.entrySet().removeIf(e->!eligible(e.getKey(),e.getValue()));
        if (viewers.isEmpty() || core.progress()==null || !core.fresh()) return;
        UUID run=core.progress().run;
        reading=true;
        nextRead=tick+20;
        core.async(()->core.store.dispatch.read(run),panel->{
            reading=false;
            if (core.progress()==null || !run.equals(core.progress().run) || !core.fresh()) return;
            viewers.forEach((p,v)->{
                if (eligible(p,v)) HubReactorDispatchNetwork.send(p,v.window(),panel);
            });
        },()->{ reading=false; nextRead=core.clock()+60; });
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
