package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.server.level.ServerPlayer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One cache per node. The server alone observes milestones, even if a player never opens the terminal. */
final class HubGuideService {
    private final Map<UUID,Entry> players = new LinkedHashMap<>();
    private final HubGuideStore store = new HubGuideStore();
    private UUID run;
    private boolean busy;
    private long retry;

    private static final class Entry {
        int flags, pending;
        long refresh, quests;
        HubGuide.Progress last;
        HubGateStore.Board board;
        ServerPlayer recipient;
        void visit(HubGuide page) { pending |= page.bit() & ~flags; }
    }

    void refresh(UUID id, HubGuide page) {
        var entry = players.get(id);
        if (entry != null && (entry.flags & page.bit()) == 0) entry.refresh = 0;
    }

    void inspect(HubReactor service, ServerPlayer player, HubGuide page) {
        var plan = service.progress();
        if (plan == null || !plan.phased() || !service.fresh()) return;
        season(plan.run);
        players.computeIfAbsent(player.getUUID(), id -> new Entry()).visit(page);
    }

    private void season(UUID current) {
        if (current.equals(run)) return;
        players.clear();
        run = current;
    }

    void tick(HubReactor service) {
        var plan = service.progress();
        var online = service.server.getPlayerList();
        if (plan == null || !plan.phased() || !service.fresh()) {
            players.entrySet().removeIf(pair -> online.getPlayer(pair.getKey()) == null
                    && pair.getValue().pending == 0);
            for (var p : online.getPlayers()) {
                var entry = players.get(p.getUUID());
                if (entry != null && entry.last != null) {
                    HubGuideNetwork.send(p, null);
                    entry.last = null;
                }
                if (entry!=null && entry.board!=null) {
                    HubGuideNetwork.repair(p,null);
                    entry.board=null;
                }
            }
            return;
        }
        season(plan.run);
        long now = service.clock();
        int phase = plan.phase();
        boolean live = phase == 9 && plan.complete() && plan.launch != null && !plan.launching();
        for (var p : online.getPlayers()) {
            var e = players.computeIfAbsent(p.getUUID(), id -> new Entry());
            if (service.settings.lobby()) {
                var board=plan.site.demo()?null:service.gate.board();
                if (p!=e.recipient || e.board!=board) {
                    HubGuideNetwork.repair(p,board);
                    e.board=board;
                }
            }
            if (p != e.recipient) {
                e.recipient = p;
                e.last = null;
                e.refresh = 0;
            }
            if (!p.isSpectator()) {
                if (!plan.site.demo() && service.gate.repaired(plan)) e.visit(HubGuide.REPAIR);
                if (!service.settings.lobby()) e.visit(HubGuide.PLANET);
                else if (HubOrbitLift.station(p.level())) {
                    e.visit(HubGuide.ARRIVAL);
                    if ((e.flags & HubGuide.ARCHIVE.bit()) == 0 && HubStationBoardData.get(p.serverLevel())
                            .near(HubStationBoard.HELIOS, p.getEyePosition(), 9)) e.visit(HubGuide.ARCHIVE);
                }
            }
            if (e.refresh == 0 && e.last == null) continue;
            var progress = HubGuide.progress(e.flags, phase, live, plan.site.demo());
            boolean changed = !progress.equals(e.last);
            if (changed) {
                HubGuideNetwork.send(p, progress);
                e.last = progress;
            }
            if (!service.settings.lobby() && !progress.demo() && (changed || now >= e.quests)) {
                e.quests = now + 600;
                GuideQuestBridge.apply(p, progress);
            }
        }
        // A transfer can happen between observing a visit and writing it. Keep dirty records until commit.
        players.entrySet().removeIf(pair -> {
            if (online.getPlayer(pair.getKey()) != null) return false;
            pair.getValue().recipient = null;
            return pair.getValue().pending == 0;
        });
        if (busy || now < retry) return;
        var batch = new HashMap<UUID,Integer>();
        for (var pair : players.entrySet()) {
            var e = pair.getValue();
            if (e.pending != 0 || now >= e.refresh) batch.put(pair.getKey(), e.pending);
            if (batch.size() == 64) break;
        }
        if (batch.isEmpty()) return;
        UUID expected = run;
        busy = true;
        service.async(() -> store.sync(service.store, expected, batch), saved -> {
            busy = false;
            if (!expected.equals(run)) return;
            saved.forEach((id, bits) -> {
                var e = players.get(id);
                if (e == null) return;
                e.flags |= bits;
                e.pending &= ~bits;
                e.refresh = now + 600;
            });
        }, () -> { busy = false; retry = now + 200; });
    }
}
