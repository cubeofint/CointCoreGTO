package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayDeque;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.DURATION;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Flight;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightStore.Arrival;

/** Two independent, bounded presentation lanes. Payment and construction never depend on this clock. */
final class HubReactorFreightQueue {
    private static final class Shipment {
        final Arrival first;
        final boolean preview;
        long amount;
        int other;
        long started;

        Shipment(Arrival first,boolean preview) {
            this.first=first;
            this.preview=preview;
            amount=first.amount();
        }

        void add(Arrival row) {
            if (first.player().equals(row.player()) && first.resource().equals(row.resource())) {
                amount=Math.addExact(amount,row.amount());
            } else if (other<Integer.MAX_VALUE) other++;
        }
    }

    private static final class Lane {
        Shipment active;
        // A stage changes only after the previous one has been completed.
        // Merge consecutive arrivals by stage, leaving the flight already on screen intact.
        final ArrayDeque<Shipment> waiting=new ArrayDeque<>();

        void add(Arrival row) {
            var tail=waiting.peekLast();
            if (tail!=null && tail.first.project()==row.project()) tail.add(row);
            else if (waiting.size()<HubReactorChain.ALL.size()) waiting.add(new Shipment(row,false));
        }

        void advance(long now) {
            if (active!=null && now-active.started>=DURATION) active=null;
            if (active==null && !waiting.isEmpty()) {
                active=waiting.remove();
                active.started=now;
            }
        }
    }

    private final Lane[] lanes={new Lane(),new Lane()};
    private long cursor=-1;

    long cursor() { return cursor; }

    void accept(List<Arrival> rows,long now) {
        boolean initial=cursor<0;
        if (initial) cursor=0;
        for (var row:rows) {
            if (row.sequence()<=cursor) continue;
            cursor=row.sequence();
            if (!initial) lanes[row.side()].add(row);
        }
        advance(now);
    }

    void advance(long now) {
        for (var lane:lanes) lane.advance(now);
    }

    HubReactorChain project(int side,HubReactorChain fallback) {
        var active=lanes[side].active;
        return active==null?fallback:active.first.project();
    }

    Flight flight(int side,long now) {
        var active=lanes[side].active;
        if (active==null || now-active.started>=DURATION) return null;
        var row=active.first;
        return new Flight(row.sequence(),(int)Math.max(0,now-active.started),row.player(),row.resource(),
                active.amount,active.other,active.preview);
    }

    boolean preview(HubReactorChain project,long now) {
        advance(now);
        for (var lane:lanes) if (lane.active!=null) return false;
        for (int side=0;side<2;side++) {
            var sample=new Arrival(side+1,project,side,"Демо",side==0?"minecraft:iron_ingot":"fluid@minecraft:water",
                    side==0?16384:256000);
            var active=new Shipment(sample,true);
            active.started=now;
            lanes[side].active=active;
        }
        return true;
    }
}
