package Crazer.cubeofinterest.cointcoregto;

/** Measured in shared world ticks. No client random rolls, per-chunk state or project writes. */
public final class HubEchoClock {
    private HubEchoClock() {}
    public enum Event {
        UMBRA(1,80), DRONE(2,180), STATION(3,230), BOARD(4,160), SHIP(6,380);
        public final int threshold, duration;
        Event(int threshold,int duration) { this.threshold=threshold; this.duration=duration; }
    }

    private static final Event[] ORDER={Event.DRONE,Event.STATION,Event.BOARD,Event.SHIP};
    private static final int SLOT=2400;
    public record Window(Event event,long start) {
        public float age(long tick,float partial) { return tick-start+partial; }
        public boolean active(long tick) { return tick>=start && tick-start<event.duration; }
    }

    public static Window at(long tick,int stage,boolean umbra) {
        if (stage<=0) return null;
        int span=umbra?3200:SLOT;
        long slot=Math.floorDiv(tick,span);
        long start=start(slot,span);
        Event e=umbra?Event.UMBRA:ORDER[Math.floorMod(slot,ORDER.length)];
        if (stage<e.threshold || tick<start || tick>=start+e.duration) return null;
        return new Window(e,start);
    }

    private static long start(long slot,int span) {
        return slot*span+600+Math.floorMod(slot*761L+317,1080L);
    }

    /** Current or next sighting on the station, using the same clock as the open sky. */
    public static Window next(long tick,Event event) {
        if (event==Event.UMBRA) throw new IllegalArgumentException("Station events only");
        long slot=Math.floorDiv(tick,SLOT);
        for (int i=0;i<=ORDER.length;i++,slot++) {
            if (ORDER[Math.floorMod(slot,ORDER.length)]!=event) continue;
            Window w=new Window(event,start(slot,SLOT));
            if (tick<w.start+event.duration) return w;
        }
        throw new IllegalArgumentException("Unknown echo");
    }

    public static float fade(float age,int duration) {
        return Math.max(0,Math.min(1,Math.min(age/24f,(duration-age)/30f)));
    }

    // Three isolated taps and one sustained contact. Both the beacon and the island use this meter.
    public static int note(int age) {
        if (age==9 || age==19 || age==29) return 1;
        return age==45 ? 2 : 0;
    }

    public static boolean lit(float age) {
        float a=age%80;
        return a>=9 && a<13 || a>=19 && a<23 || a>=29 && a<33 || a>=45 && a<66;
    }
}
