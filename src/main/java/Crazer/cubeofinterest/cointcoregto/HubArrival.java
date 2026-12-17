package Crazer.cubeofinterest.cointcoregto;

/** One public snapshot per lobby heartbeat. No per-player or private project data. */
public record HubArrival(long serverTime, int stage, int percent, boolean paused, Gate gate, long gateMs) {
    public enum Gate { UNKNOWN, INACTIVE, PAUSED, QUOTA, UNAVAILABLE, MANUAL, NEXT, CHARGING, OPEN }

    static HubArrival capture(HubReactor service) {
        long now = System.currentTimeMillis();
        if (service == null || !service.fresh())
            return new HubArrival(now, -1, 0, false, Gate.UNKNOWN, 0);
        var plan = service.progress();
        if (plan == null || !plan.phased())
            return new HubArrival(now, -1, 0, false, Gate.INACTIVE, 0);
        return service.resonance.arrival(now, plan);
    }

    static HubArrival snapshot(long now, HubReactorPlan plan, Gate gate, long remaining) {
        int stage = plan.phase();
        int percent = 100;
        if (stage < HubReactorPhase.ALL.size()) {
            var phase = HubReactorPhase.ALL.get(stage);
            int normal = phase.fraction(plan.rows, 0, plan::total);
            int expert = phase.fraction(plan.rows, 1, plan::total);
            percent = (normal + expert) / 200;
        }
        // Completed deliveries are not proof that the physical reactor has started.
        return new HubArrival(now, stage, percent, plan.site.paused(), gate, remaining);
    }
}
