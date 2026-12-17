package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.Connection;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** One sky snapshot per game node. The server tick shares the dispatcher's existing build feed. */
final class HubReactorOrbit {
    private final Set<Connection> delivered = Collections.newSetFromMap(new WeakHashMap<>());
    private UUID run;
    private HubReactorBuildView last;
    private long next;

    boolean due(HubReactor core) {
        if (core.installation != null || !core.fresh()) return false;
        var plan = core.progress();
        UUID current = plan == null || !plan.site.gui() ? null : plan.run;
        if (!Objects.equals(run, current)) {
            // Clear the previous season even for players currently visiting another dimension.
            if (last != null) {
                for (var player : core.server.getPlayerList().getPlayers()) {
                    if (HubReactorBuildNetwork.supportsSky(player)) {
                        HubReactorBuildNetwork.sendSky(player, null);
                        HubNetwork.power(player, HubOrbitPower.OFFLINE);
                    }
                }
            }
            run = current;
            last = null;
            next = 0;
            delivered.clear();
        }
        if (run == null || core.clock() < next) return false;
        if (core.server.overworld().players().stream().anyMatch(HubReactorBuildNetwork::supportsSky)) return true;
        next = core.clock() + 20;
        return false;
    }

    static boolean changed(HubReactorBuildView previous, HubReactorBuildView view) {
        return !view.sameHull(previous) || view.phase() != previous.phase()
                || !view.targets().equals(previous.targets());
    }

    void update(HubReactor core, HubReactorBuildStore.Sample sample) {
        // A missing heartbeat (for example during a hub restart) is not a dismantled reactor.
        if (sample == null || core.progress() == null || !core.progress().run.equals(run)) return;
        var view = sample.view();
        next = core.clock() + switch (view.phase()) {
            case BUILDING, REMOVING, IGNITION -> 20;
            default -> 60;
        };
        if (changed(last, view)) delivered.clear();
        last = view;
        HubOrbitPower power = null;
        for (var player : core.server.overworld().players()) {
            if (HubReactorBuildNetwork.supportsSky(player) && delivered.add(player.connection.connection)) {
                HubReactorBuildNetwork.sendSky(player, view);
                if (power == null) power = HubOrbitPower.orbit(view, core.progress().find(run));
                HubNetwork.power(player, power);
            }
        }
    }
}
