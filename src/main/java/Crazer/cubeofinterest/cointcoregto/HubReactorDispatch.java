package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Objects;

/** Projection of the lobby's two presentation lanes onto immutable, already credited receipts. */
public final class HubReactorDispatch {
    public static final int HISTORY=32, MAX_ROWS=HISTORY+2;
    // Milliseconds since departure. The gantry choreography is anchored to touchdown.
    public static final int LAND=30_000, GRIP=LAND+4100, DROP=LAND+13_550, END=LAND+15_000;
    public static final Lane IDLE=new Lane(false,0,0,0,0,false);

    private HubReactorDispatch() {}

    public enum Phase {
        CREDIT("Зачислено"), QUEUE("В очереди"), FLIGHT("В пути"), UNLOAD("Разгрузка"),
        TRANSFER("К проекту"), DONE("Доставлено");
        public final String label;
        Phase(String label) { this.label=label; }
    }

    public record Cargo(long id,int side,HubReactorChain project,String player,String team,String resource,int amount,long time) {
        public Cargo {
            Objects.requireNonNull(project);
            if (id<=0 || side<0 || side>1 || player.length()>32 || team.length()>64
                    || !HubReactorMaterial.resource(resource) || amount<=0 || time<0)
                throw new IllegalArgumentException("Invalid freight receipt");
        }
    }

    /** first..last is inclusive, restricted to this side. A preview never owns a receipt. */
    public record Lane(boolean dock,long first,long last,int elapsed,long waiting,boolean preview) {
        public Lane {
            if (first<0 || last<first || waiting<0 || elapsed<0 || elapsed>=END
                    || first==0 && last!=0 || preview && first!=0
                    || !dock && (first!=0 || preview || waiting!=0)
                    || waiting!=0 && waiting<=last)
                throw new IllegalArgumentException("Invalid freight lane");
        }
        public boolean active() { return first!=0 || preview; }
        public boolean contains(long id) { return first>0 && id>=first && id<=last; }
        public int position(long age) { return (int)Math.min(END,elapsed+Math.max(0,age)); }
        public float travel(long age) {
            int t=position(age);
            return !active() || t>=DROP ? -1 : Math.min(1,t/(float)LAND);
        }
        public Phase phase(long id,long age) {
            if (!dock) return Phase.CREDIT;
            if (waiting>0 && id>=waiting) return Phase.QUEUE;
            if (!contains(id)) return Phase.CREDIT;
            int t=position(age);
            return t<LAND?Phase.FLIGHT:t<GRIP?Phase.UNLOAD:t<DROP?Phase.TRANSFER:Phase.DONE;
        }
    }

    /** Public sky telemetry. No manifest, player names, quantities or receipt IDs. */
    public record Flights(int normal, int expert) {
        public static final int FADE = LAND + 650;
        public static final Flights EMPTY = new Flights(-1, -1);

        public Flights {
            if (normal < -1 || normal >= FADE || expert < -1 || expert >= FADE)
                throw new IllegalArgumentException("Invalid orbital flight time");
        }

        static Flights from(Panel panel, long delay) {
            if (!panel.online()) return EMPTY;
            return new Flights(elapsed(panel.normal(), delay), elapsed(panel.expert(), delay));
        }

        private static int elapsed(Lane lane, long delay) {
            // A manual dock preview follows the same clock, without creating any receipts.
            if (!lane.dock() || !lane.active()) return -1;
            int time = lane.position(delay);
            return time < FADE ? time : -1;
        }

        public int time(boolean fromExpert, long ageMs) {
            int t = fromExpert ? expert : normal;
            return t < 0 || ageMs >= FADE - t ? -1 : t + (int)Math.max(0, ageMs);
        }

        /** Keep the local clock through small packet jitter. Resync each lane independently. */
        public Flights sync(Flights previous, long ageMs) {
            return new Flights(sync(normal, previous.time(false, ageMs)), sync(expert, previous.time(true, ageMs)));
        }

        private static int sync(int sample, int predicted) {
            return sample >= 0 && predicted >= 0 && Math.abs(sample - predicted) < 120 ? predicted : sample;
        }
    }

    public record Panel(boolean online,Lane normal,Lane expert,List<Cargo> cargo) {
        public Panel {
            Objects.requireNonNull(normal);
            Objects.requireNonNull(expert);
            cargo=List.copyOf(cargo);
            if (cargo.size()>MAX_ROWS) throw new IllegalArgumentException("Too many freight receipts");
        }
        public Lane lane(int side) { return side==0?normal:expert; }
    }
}
