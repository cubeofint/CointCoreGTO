package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchiveTerminal;
import Crazer.cubeofinterest.cointcoregto.HubRailLine;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import java.io.IOException;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.PriorityQueue;

import static java.lang.Math.*;

/** Main deck only. All points are block indices, north is negative Z. */
final class ClientHubRoute {
    static final int BLUE=0x22daff, AMBER=0xffa32f, VIOLET=0xbb8cff;
    private static final int R=250, W=2*R+1;
    private static final BitSet DECK=readDeck();

    enum Target {
        ARRIVAL(1,"Зал прибытия",0,125),
        NORMAL(1,"Лифт Normal",-24,122),
        EXPERT(1,"Лифт Expert",24,122,AMBER),
        DOCK_N(2,"Док Normal",-97,-3),
        DOCK_E(2,"Док Expert",97,-3,AMBER),
        SOUTH_WEST(3,"Юго-запад",-110,110),
        SOUTH_EAST(3,"Юго-восток",110,110),
        GATE(4,"Параллакс",160,0,VIOLET),
        WEST(4,"Западный мост",-178,0),
        NORTH_WEST(5,"Северо-запад",-110,-110),
        NORTH_EAST(5,"Северо-восток",110,-110),
        GALLERY(6,"Сев. галерея",0,-145),
        RING_N(7,"Кольцо · С",0,-233),
        RING_W(7,"Кольцо · З",-233,0),
        RING_E(7,"Кольцо · В",233,0),
        OBSERVATORY(8,"Обсерватория",0,231),
        REACTOR(9,"Реактор",0,32),
        MEMORIAL(9,"Стена инженеров",-18,32),
        HELIOS(9,"Архив Гелиоса",18,32,VIOLET),
        RAIL_S(1,"Монорельс · Ю",0),
        RAIL_SE(3,"Монорельс · ЮВ",1),
        RAIL_E(4,"Монорельс · В",2),
        RAIL_NE(5,"Монорельс · СВ",3),
        RAIL_N(6,"Монорельс · С",4),
        RAIL_NW(5,"Монорельс · СЗ",5),
        RAIL_W(4,"Монорельс · З",6),
        RAIL_SW(3,"Монорельс · ЮЗ",7);

        final int sector,x,z,color;
        final String title;
        Target(int sector,String title,int stop) {
            this(sector,title,HubRailLine.X(stop),HubRailLine.Z(stop),0x51f3b4);
        }
        Target(int sector,String title,int x,int z) { this(sector,title,x,z,BLUE); }
        Target(int sector,String title,int x,int z,int color) {
            this.sector=sector;
            this.title=title;
            this.x=x;
            this.z=z;
            this.color=color;
        }

        static List<Target> choices(int sector) {
            return Arrays.stream(values()).filter(t->t.sector==sector).toList();
        }
    }

    private static BitSet readDeck() {
        try (var in=ClientHubRoute.class.getResourceAsStream("/assets/cointcoregto/horizon/orbit_deck.nav")) {
            if (in==null) throw new IOException("Missing Horizon deck");
            byte[] data=in.readAllBytes();
            if (data.length!=(W*W+7)/8) throw new IOException("Invalid Horizon deck length");
            var deck=BitSet.valueOf(data);
            var area=HubArchiveTerminal.BOUNDS;
            for (int x=(int)floor(area.minX);x<=area.maxX;x++)
                for (int z=(int)floor(area.minZ);z<=area.maxZ;z++)
                    if (HubArchiveTerminal.obstructs(x,z)) deck.clear(cell(x,z));
            return deck;
        } catch (IOException e) {
            System.getLogger("Horizon").log(System.Logger.Level.WARNING,"Navigation unavailable",e);
            return new BitSet();
        }
    }

    static int cell(int x,int z) {
        return x< -R || x>R || z< -R || z>R ? -1 : (z+R)*W+x+R;
    }
    static int x(int i) { return i%W-R; }
    static int z(int i) { return i/W-R; }
    static boolean walkable(int i) { return i>=0 && DECK.get(i); }

    static final class Path {
        private final int[] steps;
        private final double[] length;
        Path(int[] steps) {
            this.steps=steps;
            length=new double[steps.length];
            for (int i=1;i<steps.length;i++)
                length[i]=length[i-1]+hypot(x(i)-x(i-1),z(i)-z(i-1));
        }
        int last() { return steps.length-1; }
        int cell(int i) { return steps[i]; }
        int x(int i) { return ClientHubRoute.x(steps[i]); }
        int z(int i) { return ClientHubRoute.z(steps[i]); }
        double at(int i) { return length[i]; }
        double remaining(int i) { return at(last())-at(i); }
        int locate(int from,int point) {
            for (int i=from;i<steps.length;i++) if (steps[i]==point) return i;
            return -1;
        }
    }

    private record Node(int id,int cost,int score) implements Comparable<Node> {
        public int compareTo(Node b) {
            int byScore=Integer.compare(score,b.score);
            return byScore!=0?byScore:Integer.compare(b.cost,cost);
        }
    }

    private final int[] previous=new int[W*W],costs=new int[W*W];
    private final BitSet blocked=new BitSet();
    void block(int i) { if (i>=0) blocked.set(i); }
    void reset() { blocked.clear(); }
    private boolean open(int x,int z) {
        int i=cell(x,z);
        return walkable(i) && !blocked.get(i);
    }

    // Octile A*. Never cut a corner between a wall and a hole, even on a diagonal spoke.
    Path find(int from,Target target) {
        return find(from,cell(target.x,target.z));
    }

    // Aim for the nearest safe spot facing the console, never for a void tile or a boarding pad.
    static HubStationBoard board(Target target) {
        return switch (target) {
            case MEMORIAL -> HubStationBoard.MEMORIAL;
            case HELIOS -> HubStationBoard.HELIOS;
            case OBSERVATORY -> HubStationBoard.OBSERVATORY;
            default -> null;
        };
    }

    static int destination(Target target,HubStationBoard.Pose offset) {
        var id=board(target);
        if (id==null || offset.x()==0 && offset.z()==0 && offset.yaw()==0) return cell(target.x,target.z);
        var pos=offset.move(id.center);
        double dir=id==HubStationBoard.OBSERVATORY?-1:1;
        double dx=sin(offset.angle())*dir,dz=cos(offset.angle())*dir;
        int cx=(int)floor(pos.x),cz=(int)floor(pos.z),best=-1;
        double score=Double.POSITIVE_INFINITY;
        for (int x=cx-8;x<=cx+8;x++) for (int z=cz-8;z<=cz+8;z++) {
            if (!walkable(cell(x,z))) continue;
            double a=x+.5-pos.x,b=z+.5-pos.z;
            if (a*a+b*b>64) continue;
            double cost=hypot(a-4*dx,b-4*dz);
            if (cost<score) { score=cost; best=cell(x,z); }
        }
        return best;
    }

    Path find(int from,int goal) {
        if (!walkable(from) || blocked.get(from) || !walkable(goal) || blocked.get(goal)) return null;
        int goalX=x(goal),goalZ=z(goal);
        Arrays.fill(costs,Integer.MAX_VALUE);
        var queue=new PriorityQueue<Node>();
        costs[from]=0;
        previous[from]=-1;
        queue.add(new Node(from,0,0));
        while (!queue.isEmpty()) {
            Node n=queue.poll();
            if (n.cost!=costs[n.id]) continue;
            if (n.id==goal) {
                int count=0;
                for (int i=goal;i!=-1;i=previous[i]) count++;
                int[] path=new int[count];
                for (int i=goal;i!=-1;i=previous[i]) path[--count]=i;
                return new Path(path);
            }
            int x=x(n.id),z=z(n.id);
            for (int dz=-1;dz<=1;dz++) for (int dx=-1;dx<=1;dx++) {
                int a=x+dx,b=z+dz;
                boolean diagonal=dx!=0 && dz!=0;
                if ((dx==0 && dz==0) || !open(a,b)) continue;
                if (diagonal && (!open(a,z) || !open(x,b))) continue;
                int next=cell(a,b),cost=n.cost+(diagonal?14:10);
                if (cost>=costs[next]) continue;
                if (!open(a-1,b) || !open(a+1,b) || !open(a,b-1) || !open(a,b+1)) cost+=3;
                if (cost>=costs[next]) continue;
                previous[next]=n.id;
                costs[next]=cost;
                int u=abs(goalX-a),v=abs(goalZ-b);
                queue.add(new Node(next,cost,cost+10*max(u,v)+4*min(u,v)));
            }
        }
        return null;
    }
}
