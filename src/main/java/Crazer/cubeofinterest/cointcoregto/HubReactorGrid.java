package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** One schedule per GUI chain. Only database time can open a poll or confirm a winner. */
public final class HubReactorGrid {
    private HubReactorGrid() {}

    public enum Bonus {
        SPEED("Разгон", "+10%", "Скорость обработки GT", 0xff5fe2fa),
        ECONOMY("Экономия", "−15%", "Расход EU у механизмов GT", 0xffffbf63),
        MINING("Добыча", "+25%", "Скорость добычи блоков", 0xff69e2b4);

        public final String title, amount, description;
        public final int tint;
        Bonus(String title, String amount, String description, int tint) {
            this.title = title;
            this.amount = amount;
            this.description = description;
            this.tint = tint;
        }
    }

    public static final List<Bonus> OPTIONS = List.of(Bonus.values());
    public enum Phase { VOTE, ACTIVE, CHARGE, SKIPPED }

    public record Timing(int period, int poll, int boost) {
        public Timing {
            if (poll <= 0 || boost <= 0 || (long) poll + boost >= period) throw new IllegalArgumentException("Grid timing");
        }
        public int recharge() { return period - poll - boost; }

        Cycle at(long elapsed) {
            if (elapsed < 0) throw new IllegalArgumentException("Before ignition");
            int offset = (int) (elapsed % period);
            long round = elapsed / period;
            if (offset < poll) return new Cycle(round, Phase.VOTE, poll - offset);
            if (offset < poll + boost) return new Cycle(round, Phase.ACTIVE, poll + boost - offset);
            return new Cycle(round, Phase.CHARGE, period - offset);
        }
    }

    public static final Timing FULL = new Timing(48*3600_000, 6*3600_000, 12*3600_000);
    public static final Timing DEMO = new Timing(180_000, 60_000, 90_000);
    public static Timing timing(boolean demo) { return demo ? DEMO : FULL; }
    record Cycle(long round, Phase phase, int left) {}

    public record Counts(int speed, int economy, int mining) {
        public Counts {
            if (speed < 0 || economy < 0 || mining < 0 || (long)speed + economy + mining > Integer.MAX_VALUE)
                throw new IllegalArgumentException("Invalid grid totals");
        }
        public int total() { return speed + economy + mining; }
        public int forBonus(Bonus b) {
            return switch (b) { case SPEED -> speed; case ECONOMY -> economy; case MINING -> mining; };
        }

        // Rotate the tie-break priority every cycle, independent of node, join order or random seeds.
        public Bonus winner(long round) {
            Bonus result = null;
            int votes = 0;
            for (int i = 0; i < OPTIONS.size(); i++) {
                Bonus b = OPTIONS.get(((int)(round % OPTIONS.size()) + i) % OPTIONS.size());
                if (forBonus(b) > votes) {
                    result = b;
                    votes = forBonus(b);
                }
            }
            return result;
        }
    }

    /** Values sent to one viewer. The client never receives other voters' identities. */
    public record Panel(long round, Phase phase, int remaining, Counts counts, Bonus mine, HubReactorRules rules) {
        public Panel(long round, Phase phase, int remaining, Counts counts, Bonus mine) {
            this(round,phase,remaining,counts,mine,null);
        }
        public Panel {
            if (round < 0 || remaining < 0 || remaining > (rules==null ? FULL.period : rules.grid().period()) || mine != null && counts.forBonus(mine) == 0)
                throw new IllegalArgumentException("Invalid energy panel");
        }

        public int charge(Timing timing, int left) {
            return switch (phase) {
                case VOTE, SKIPPED -> 10000;
                case ACTIVE -> (int) (10000L * left / timing.boost);
                case CHARGE -> 10000 - (int) (10000L * left / timing.recharge());
            };
        }
    }

    record Snapshot(UUID run, long round, Phase phase, long deadline, Counts counts, Map<UUID,Bonus> choices, HubReactorRules rules) {
        static Snapshot create(UUID run, Timing timing, long elapsed, long sampled, Map<UUID,Bonus> choices) {
            return create(run,timing,elapsed,sampled,choices,0,null);
        }
        static Snapshot create(UUID run, Timing timing, long elapsed, long sampled, Map<UUID,Bonus> choices,
                               long firstRound, HubReactorRules rules) {
            Cycle cycle = timing.at(elapsed);
            int[] n = new int[OPTIONS.size()];
            for (var b : choices.values()) n[b.ordinal()]++;
            var totals = new Counts(n[0], n[1], n[2]);
            boolean skip = cycle.phase != Phase.VOTE && totals.total() == 0;
            int left = skip ? timing.period - (int)(elapsed % timing.period) : cycle.left;
            return new Snapshot(run, firstRound+cycle.round, skip ? Phase.SKIPPED : cycle.phase,
                    sampled + TimeUnit.MILLISECONDS.toNanos(left), totals, Map.copyOf(choices),rules);
        }

        int left(long now) {
            return (int)Math.max(0, TimeUnit.NANOSECONDS.toMillis(deadline - now));
        }
        Bonus active(long now) {
            return phase == Phase.ACTIVE && left(now) > 0 ? counts.winner(round) : null;
        }
        Panel panel(UUID id, long now) {
            return new Panel(round, phase, left(now), counts, choices.get(id),rules);
        }
    }

    public static String timer(int millis) {
        int seconds = (millis + 999) / 1000;
        return two(seconds / 3600) + ":" + two(seconds / 60 % 60) + ":" + two(seconds % 60);
    }

    private static String two(int value) { return value < 10 ? "0" + value : Integer.toString(value); }

    // Round savings down, including at the extremes of the signed long range.
    public static long reducedCost(long eu) {
        return reducedCost(eu,15);
    }
    public static long reducedCost(long eu, int percent) {
        return eu <= 0 ? eu : eu - (eu / 100 * percent + eu % 100 * percent / 100);
    }

    /** Round up to whole ticks. Never grant more than the advertised rate. */
    public static int acceleratedDuration(int duration) {
        return acceleratedDuration(duration,10);
    }
    public static int acceleratedDuration(int duration, int percent) {
        return duration <= 1 ? duration : duration - (int)((long)duration*percent/(100+percent));
    }
}
