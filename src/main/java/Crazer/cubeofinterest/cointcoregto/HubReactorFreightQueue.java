package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Mode;

import java.util.ArrayDeque;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.DURATION;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightNetwork.Flight;
import static Crazer.cubeofinterest.cointcoregto.HubReactorFreightStore.Arrival;

/** Two independent, bounded presentation lanes. Payment and construction never depend on this clock. */
final class HubReactorFreightQueue {
    private static final class Shipment {
        final Arrival first;
        final Mode mode;
        long amount, last;
        int other;
        long started;

        Shipment(Arrival first,Mode mode) {
            this.first=first;
            this.mode=mode;
            amount=first.amount();
            last=first.sequence();
        }

        void add(Arrival row) {
            last=row.sequence();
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
            else if (waiting.size()<HubReactorChain.ALL.size()) waiting.add(new Shipment(row,Mode.LIVE));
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

    // Both endpoints are required: one crane cycle can contain several players' nonconsecutive
    // receipts. Only IDs on the same side inside this interval are aboard this particular capsule.
    HubReactorDispatch.Lane lane(int side,boolean dock,long now) {
        if (!dock) return HubReactorDispatch.IDLE;
        var lane=lanes[side];
        var a=lane.active;
        var next=lane.waiting.peekFirst();
        // After a quiet hour the live feed can be empty, even with archived deliveries.
        // Never infer that all receipts since ID 1 are queued in that case.
        long waiting=next!=null?next.first.sequence():cursor<=0?0:cursor+1;
        int elapsed=a==null?0:(int)Math.min(DURATION-1,Math.max(0,now-a.started));
        // A replay is local scenery. It must not move any credited receipt back into flight.
        if (a==null || a.mode==Mode.REPLAY) return new HubReactorDispatch.Lane(true,0,0,0,waiting,false);
        if (a.mode==Mode.PREVIEW) return new HubReactorDispatch.Lane(true,0,0,elapsed,waiting,true);
        return new HubReactorDispatch.Lane(true,a.first.sequence(),a.last,elapsed,waiting,false);
    }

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
                active.amount,active.other,active.mode);
    }

    // At most one actual receipt per planet. Never replace a live flight or append a duplicate
    // to the waiting queue. Any fresh deliveries during playback will depart in order.
    void replay(List<Arrival> rows,long now) {
        advance(now);
        for (var row:rows) {
            if (row.sequence()<=0 || row.amount()<=0) continue;
            var lane=lanes[row.side()];
            if (lane.active!=null) continue;
            lane.active=new Shipment(row,Mode.REPLAY);
            lane.active.started=now;
        }
    }

    boolean preview(HubReactorChain project,long now) {
        advance(now);
        for (var lane:lanes) if (lane.active!=null) return false;
        for (int side=0;side<2;side++) {
            var sample=new Arrival(side+1,project,side,"Демо",side==0?"minecraft:iron_ingot":"fluid@minecraft:water",
                    side==0?16384:256000);
            var active=new Shipment(sample,Mode.PREVIEW);
            active.started=now;
            lanes[side].active=active;
        }
        return true;
    }
}
