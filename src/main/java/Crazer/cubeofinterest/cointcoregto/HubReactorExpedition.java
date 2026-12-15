package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material.*;

public final class HubReactorExpedition {
    private HubReactorExpedition() {}

    /** Season switch shared by the client, the hub and the game servers. Keep saved missions intact. */
    public static boolean enabled() { return false; }

    public record Supply(Material item, int demo, int full) {
        public int goal(boolean small) { return small ? demo : full; }
    }

    public enum Route {
        HELIOS("Гелиос", "Солнечная обсерватория", "+20% опыта с мобов", 0xffffb260,
                new Supply(COPPER,4,512), new Supply(STEEL,2,128), new Supply(CIRCUIT,1,64)),
        BOREAS("Борей", "Ледяной гигант", "+10% скорости движения", 0xff70caff,
                new Supply(STEEL,4,256), new Supply(CIRCUIT,2,64), new Supply(MOTOR,1,32)),
        EDEN("Эдем", "Зелёная планета", "+20% к лечению", 0xff66e8ad,
                new Supply(IRON,4,512), new Supply(COPPER,3,256), new Supply(MOTOR,1,32));

        public final String title, destination, effect;
        public final int tint;
        public final List<Supply> cargo;
        Route(String title, String destination, String effect, int tint, Supply... cargo) {
            this.title = title;
            this.destination = destination;
            this.effect = effect;
            this.tint = tint;
            this.cargo = List.of(cargo);
        }
        int index(Material item) {
            for (int i=0;i<cargo.size();i++) if (cargo.get(i).item == item) return i;
            return -1;
        }
    }

    public static final List<Route> ROUTES = List.of(Route.values());
    public enum Phase {
        VOTE("Выбор маршрута"), LOAD("Снаряжение"), OUTBOUND("Путь к цели"),
        RETURN("Возвращение"), REWARD("Бонус активен");
        public final String title;
        Phase(String title) { this.title = title; }
    }

    public record Timing(int poll, int leg, int reward) {}
    public static Timing timing(boolean demo) { return demo ? DEMO : FULL; }
    private static final Timing DEMO = new Timing(60_000,30_000,90_000);
    private static final Timing FULL = new Timing(7_200_000,7_200_000,28_800_000);

    record Flight(Phase phase, int left) {}
    static Flight flight(Timing t, long elapsed) {
        if (elapsed < 0) throw new IllegalArgumentException("Invalid departure");
        if (elapsed < t.leg) return new Flight(Phase.OUTBOUND,t.leg-(int)elapsed);
        if (elapsed < 2L*t.leg) return new Flight(Phase.RETURN,2*t.leg-(int)elapsed);
        long left = 2L*t.leg+t.reward-elapsed;
        return left > 0 ? new Flight(Phase.REWARD,(int)left) : null;
    }

    // Retain the five-outcome roll used by the original 20% bonus.
    static int boostedExperience(int amount, int roll) {
        return boostedExperience(amount,20,roll*20);
    }

    static int boostedExperience(int amount, int percent, int roll) {
        long gain = (long)amount*percent;
        return (int)Math.min(Integer.MAX_VALUE,amount+gain/100+(roll<gain%100?1:0));
    }

    static Route winner(long round, List<Integer> votes) {
        Route best = null;
        int maximum = 0;
        for (int i=0;i<ROUTES.size();i++) {
            int index = (int)((round % ROUTES.size()+i)%ROUTES.size());
            if (votes.get(index)>maximum) {
                maximum = votes.get(index);
                best = ROUTES.get(index);
            }
        }
        return best;
    }

    public record Panel(UUID mission, long round, Phase phase, int left, Route route, Route mine,
                        List<Integer> votes, List<Integer> amounts, HubReactorRules rules) {
        public Panel(UUID mission, long round, Phase phase, int left, Route route, Route mine,
                     List<Integer> votes, List<Integer> amounts) {
            this(mission,round,phase,left,route,mine,votes,amounts,null);
        }
        public Panel {
            votes = List.copyOf(votes);
            amounts = List.copyOf(amounts);
            if (round < 0 || left < 0 || left > (rules==null ? FULL.reward : 604800000) || (phase==Phase.VOTE) != (route==null)
                    || votes.size()!=3 || amounts.size()!=2*(rules==null || route==null?3:rules.bill(route).size()) || votes.stream().anyMatch(n -> n<0)
                    || votes.stream().mapToLong(Integer::longValue).sum() > Integer.MAX_VALUE
                    || amounts.stream().anyMatch(n -> n<0 || n>(rules==null ? 512 : HubReactorRules.CAP)))
                throw new IllegalArgumentException("Invalid expedition data");
        }
        public int totalVotes() { return votes.get(0)+votes.get(1)+votes.get(2); }
        public int size() { return amounts.size()/2; }
        public int amount(int side, int index) { return amounts.get(size()*side+index); }
        public int remaining(boolean demo, int side, int index) {
            return Math.max(0,goal(demo,side,index)-amount(side,index));
        }
        private int goal(boolean demo, int side, int index) {
            return rules==null ? route.cargo.get(index).goal(demo) : rules.cargo(route,index,side);
        }
        public int missing(boolean demo) {
            int sum = 0;
            for (int side=0;side<2;side++) for (int i=0;i<size();i++) sum += remaining(demo,side,i);
            return sum;
        }
        public int progress(boolean demo, int side) {
            int total = 0;
            for (int i=0;i<size();i++) total += (int)(10000L*amount(side,i)/goal(demo,side,i));
            return Math.min(10000,total/size());
        }
        public int limit(boolean demo, int side, int index, int stock) {
            return Math.min(64, bulkLimit(demo,side,index,stock));
        }
        public int bulkLimit(boolean demo, int side, int index, int stock) {
            if (phase!=Phase.LOAD || side<0 || side>1 || index<0 || index>=size() || stock<=0) return 0;
            return Math.min(stock,remaining(demo,side,index));
        }
    }

    record Snapshot(UUID run, Panel summary, long sampled, Map<UUID,Route> choices) {
        Snapshot { choices = Map.copyOf(choices); }
        int left() {
            return (int)Math.max(0,summary.left-TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-sampled));
        }
        Panel panel(UUID who) {
            return new Panel(summary.mission,summary.round,summary.phase,left(),summary.route,
                    choices.get(who),summary.votes,summary.amounts,summary.rules);
        }
    }
}
