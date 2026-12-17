package Crazer.cubeofinterest.cointcoregto;

import java.util.BitSet;
import java.util.List;

/** A read-only replica of the active hub hull. Indices always refer to the layout saved in the world. */
public record HubReactorBuildView(int layout, Phase phase, boolean demo, long now, int normal, int expert,
                                  int funded, BitSet owned, List<Integer> targets, Supplies normalSupply, Supplies expertSupply)
        implements HubReactorShell.Sized {
    public record Supplies(long items,long fluid) {
        public Supplies {
            long cap=(long)HubReactorMaterial.TOTAL_LIMIT*HubReactorRules.CAP;
            if (items<0 || fluid<0 || items>cap-fluid)
                throw new IllegalArgumentException("Invalid supplied quantities");
        }

        static Supplies from(HubReactorPlan plan,int side) {
            long items=0,fluid=0;
            if (plan!=null) for(int i=0;i<plan.rows.size();i++) {
                if (plan.rows.get(i).liquid()) fluid+=plan.total(side,i);
                else items+=plan.total(side,i);
            }
            return new Supplies(items,fluid);
        }
    }

    public enum Phase {
        NO_SITE("Нет площадки"), WAITING("Ожидание смены"), MATERIALS("Ждём материалы"),
        BUILDING("Идёт монтаж"), PAUSED("Монтаж на паузе"), OCCUPIED("Площадка занята"),
        BLOCKED("Монтаж задержан"), REMOVING("Разборка"), ASSEMBLED("Корпус собран"),
        IGNITION("Запуск ядра"), ONLINE("Реактор работает"), INCOMPATIBLE("Проверьте чертёж");

        public final String title;
        Phase(String title) { this.title=title; }
    }

    static final List<Integer> IDLE=List.of(-1,-1,-1,-1);
    public HubReactorBuildView {
        var shell=HubReactorShell.saved(layout);
        boolean absent=phase==Phase.NO_SITE || phase==Phase.INCOMPATIBLE;
        if (phase==null || normalSupply==null || expertSupply==null || now<0 || now>Long.MAX_VALUE-86_400_000L
                || normal<0 || normal>10000 || expert<0 || expert>10000
                || (absent?layout!=0:shell==null) || targets.size()!=4)
            throw new IllegalArgumentException("Invalid construction view");
        int total=absent?0:shell.parts.size();
        owned=(BitSet)owned.clone();
        targets=List.copyOf(targets);
        if (owned.length()>total || funded<0 || funded>total)
            throw new IllegalArgumentException("Invalid hull occupancy");
        for (int i=0;i<4;i++) {
            int target=targets.get(i);
            if (target==-1) continue;
            if (phase!=Phase.BUILDING || target<0 || target>=total || owned.get(target)
                    || targets.indexOf(target)!=i)
                throw new IllegalArgumentException("Invalid drone target");
        }
    }

    @Override public BitSet owned() { return (BitSet)owned.clone(); }
    public boolean sameHull(HubReactorBuildView other) {
        return other!=null && layout==other.layout && owned.equals(other.owned);
    }
    public int built() { return owned.cardinality(); }
    /** Same installed-block interlock as the world lights. Legacy hulls have no station circuits. */
    public int poweredCircuits() {
        int stage = HubOrbitPower.installed(HubReactorShell.saved(layout),owned,
                phase==Phase.ONLINE ? HubReactorLaunch.DURATION : -1).circuits();
        return phase==Phase.REMOVING ? Math.min(stage,0) : stage;
    }
    public List<HubReactorBlueprint.Part> parts() {
        var shell=HubReactorShell.saved(layout);
        return shell==null?List.of():shell.parts;
    }
    public String name() {
        var shell=HubReactorShell.saved(layout);
        return shell==null?"Реактор":shell.title;
    }
    public boolean complete() { return phase==Phase.ONLINE || phase==Phase.IGNITION || phase==Phase.ASSEMBLED; }
    public boolean inShift(long ageMs) { return demo || HubReactorShift.at(now+ageMs).open(); }
    public long untilBoundary(long ageMs) {
        var clock=HubReactorShift.at(now+ageMs);
        return clock.open()?clock.remaining():clock.nextStart()-clock.now();
    }
    public String nextShift(long ageMs) { return HubReactorShift.time(HubReactorShift.at(now+ageMs).nextStart()); }
}
