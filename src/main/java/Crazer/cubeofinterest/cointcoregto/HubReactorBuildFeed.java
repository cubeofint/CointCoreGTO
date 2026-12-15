package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildStore.Sample;

/** No client request can trigger a world scan, a chunk ticket or a separate SQL worker. */
final class HubReactorBuildFeed {
    private final HubReactor core;
    private long nextRead,nextWrite,check;
    private boolean reading,writing;
    private HubReactorBuildView last;
    private UUID lastRun;

    HubReactorBuildFeed(HubReactor core) { this.core=core; }

    private static boolean same(HubReactorBuildView a, HubReactorBuildView b) {
        return a.phase()==b.phase() && a.layout()==b.layout() && a.built()==b.built()
                && a.normal()==b.normal() && a.expert()==b.expert() && a.targets().equals(b.targets())
                && a.normalSupply().equals(b.normalSupply()) && a.expertSupply().equals(b.expertSupply());
    }

    void publish() {
        long tick=core.clock();
        if (core.installation==null || tick<check || writing || !core.fresh() || core.progress()==null) return;
        check=tick+3;
        UUID run=core.progress().run;
        var view=core.installation.buildView(core.progress(),core.shift);
        if (tick<nextWrite && run.equals(lastRun) && same(view,last)) return;
        writing=true;
        long captured=System.nanoTime();
        core.async(()->{
            core.store.construction.publish(run,view,captured);
            return view;
        },sent->{
            writing=false;
            last=sent;
            lastRun=run;
            nextWrite=tick+100;
        },()->{ writing=false; check=core.clock()+100; });
    }

    boolean due() { return !reading && core.clock()>=nextRead; }

    void read(Consumer<Sample> update) {
        var plan=core.progress();
        nextRead=core.clock()+6;
        if (core.installation!=null) {
            update.accept(new Sample(core.installation.buildView(plan,core.shift),0));
            return;
        }
        reading=true;
        core.async(()->core.store.construction.read(plan.run),sample->{
            reading=false;
            if (core.fresh() && core.progress()!=null && plan.run.equals(core.progress().run)) {
                if (sample==null) nextRead=core.clock()+20;
                update.accept(sample);
            }
        },()->{
            reading=false;
            nextRead=core.clock()+60;
            update.accept(null);
        });
    }
}
