package Crazer.cubeofinterest.cointcoregto;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A short-lived description of the actual hub installation, including the shared launch. */
record HubReactorNotice(UUID run, long center, long shift, Phase phase, long expires) {
    enum Phase { INVITE, BUILDING, FINAL, ASSEMBLED, IGNITION, ONLINE }
    static final long INVITE_MS = 120_000L, LIVE_MS = 20_000L, RESULT_MS = 300_000L;

    static HubReactorNotice work(UUID run, long center, HubReactorShift clock, boolean demo,
                                 boolean funded, boolean flying, boolean lastSections) {
        long now = clock.now();
        if (!demo && !clock.open()) {
            long next = clock.nextStart();
            if (!funded || next - now > INVITE_MS) return null;
            return new HubReactorNotice(run, center, next, Phase.INVITE, Math.min(next, now + LIVE_MS));
        }
        if (!flying) return null;
        return new HubReactorNotice(run, center, demo ? 0 : clock.start(),
                lastSections ? Phase.FINAL : Phase.BUILDING,
                now + (demo ? LIVE_MS : Math.min(LIVE_MS, clock.remaining())));
    }

    static HubReactorNotice ceremony(UUID run, long center, long shift, int elapsed, long now) {
        Phase phase = elapsed < 0 ? Phase.ASSEMBLED :
                elapsed < HubReactorLaunch.DURATION ? Phase.IGNITION : Phase.ONLINE;
        return new HubReactorNotice(run, center, shift, phase, now + (phase == Phase.ONLINE ? RESULT_MS : LIVE_MS));
    }

    boolean live(UUID currentRun, long now) {
        return run.equals(currentRun) && now < expires;
    }

    boolean sameShow(HubReactorNotice other) {
        return other != null && run.equals(other.run) && center == other.center && shift == other.shift;
    }

    boolean samePhase(HubReactorNotice other) {
        return sameShow(other) && phase == other.phase;
    }

    // Keep recipients across short pauses, reconnects and repeated reads of the same heartbeat.
    static final class Audience {
        private final Map<UUID, Phase> seen = new HashMap<>();
        private final Map<UUID, Long> signalAt = new HashMap<>();
        private HubReactorNotice show;

        boolean first(UUID player, HubReactorNotice notice) {
            if (!notice.sameShow(show)) {
                seen.clear();
                signalAt.clear();
                show = notice;
            }
            Phase before = seen.get(player);
            if (before != null && before.compareTo(notice.phase) >= 0) return false;
            seen.put(player, notice.phase);
            return true;
        }

        // Start on receipt, so even a delayed remote poll leaves time to read the ending.
        boolean signal(UUID player, HubReactorNotice notice, long now) {
            if (notice.phase != Phase.ONLINE || !notice.sameShow(show)
                    || seen.get(player) != Phase.ONLINE || !notice.live(show.run, now)) return false;
            long age = now - (notice.expires - RESULT_MS);
            if (age < 0 || age > 25_000) return false;
            Long at = signalAt.get(player);
            if (at == null) {
                if (age <= 15_000) signalAt.put(player, now + 6_000);
                return false;
            }
            if (now < at) return false;
            signalAt.put(player, Long.MAX_VALUE);
            return true;
        }
    }
}
