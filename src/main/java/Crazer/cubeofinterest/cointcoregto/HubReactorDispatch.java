package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.Objects;

/** Projection of the lobby's two presentation lanes onto immutable, already credited receipts. */
public final class HubReactorDispatch {
    public static final int HISTORY=32, MAX_ROWS=HISTORY+2;
    public static final int LAND=5000, GRIP=9100, DROP=18550, END=20000;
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
