package Crazer.cubeofinterest.cointcoregto.client;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.*;
import static java.lang.Math.*;

/** One client-side trip. Never expose a section of the trail beyond an unverified cell. */
final class ClientHubGuidance {
    enum Tile { CLEAR, UNKNOWN, BLOCKED }
    enum Status { OFF_DECK, WAIT, DETOUR, READY, ARRIVED }
    interface Probe { Tile check(int x,int z); }

    final Target target;
    private final ClientHubRoute graph=new ClientHubRoute();
    private Path path;
    private int start,end,retry;
    private int goal;
    private Status status=Status.WAIT;

    ClientHubGuidance(Target target) { this.target=target; goal=cell(target.x,target.z); }
    void destination(int point) {
        if (point==goal) return;
        goal=point;
        graph.reset();
        path=null;
        retry=0;
    }
    Path path() { return path; }
    int goal() { return goal; }
    int start() { return start; }
    int end() { return end; }
    Status status() { return status; }
    int remaining() { return path==null?0:(int)ceil(path.remaining(start)); }

    Status update(int x,int z,double aboveDeck,Probe probe) {
        int here=cell(x,z);
        if (aboveDeck<-.05 || aboveDeck>1.55 || !walkable(here)) {
            path=null;
            retry=0;
            return status=Status.OFF_DECK;
        }
        if (retry>0) { retry--; return status; }
        int index=path==null?-1:path.locate(start,here);
        if (index<0) {
            path=graph.find(here,goal);
            if (path==null) {
                graph.reset();
                retry=12;
                return status=Status.DETOUR;
            }
            index=0;
        }
        start=index;
        end=index;
        for (int i=start;i<=path.last() && path.at(i)-path.at(start)<=40;i++) {
            int a=path.x(i),b=path.z(i);
            Tile tile=probe.check(a,b);
            if (tile==Tile.UNKNOWN) break;
            if (tile==Tile.BLOCKED) return detour(a,b,probe);
            if (i>start && path.x(i-1)!=a && path.z(i-1)!=b) {
                int u=path.x(i-1),v=path.z(i-1);
                Tile side=probe.check(u,b),other=probe.check(a,v);
                if (side==Tile.UNKNOWN || other==Tile.UNKNOWN) break;
                if (side==Tile.BLOCKED) return detour(u,b,probe);
                if (other==Tile.BLOCKED) return detour(a,v,probe);
            }
            end=i;
            if (i==path.last() && path.remaining(start)<=1.5) return status=Status.ARRIVED;
        }
        return status=end>start?Status.READY:Status.WAIT;
    }

    private Status detour(int x,int z,Probe probe) {
        // Learn a local stretch of wall in one pass rather than retrying adjacent blocks one by one.
        for (int a=x-4;a<=x+4;a++) for (int b=z-4;b<=z+4;b++)
            if (walkable(cell(a,b)) && probe.check(a,b)==Tile.BLOCKED) graph.block(cell(a,b));
        path=null;
        return status=Status.DETOUR;
    }
}
