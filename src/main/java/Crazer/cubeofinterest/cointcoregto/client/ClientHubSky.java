package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubRoster;

import java.util.Locale;
import java.util.UUID;

/** The view from a ground node. Angles are in radians, relative to north. */
enum ClientHubSky {
    NONE, NORMAL, EXPERT;

    static final float PLANET_RADIUS = .157f; // Radius / camera distance.
    static final float RING_TILT = .47f;
    static final float STATION_WIDTH = .56f;
    static final int PERIOD = 24000;

    static ClientHubSky node(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (key.equals("gto-normal") || key.startsWith("gto-normal-")) return NORMAL;
        if (key.equals("gto-expert") || key.startsWith("gto-expert-")) return EXPERT;
        return NONE;
    }

    // Roster snapshots already merge duplicate logins during a transfer. A vanished player
    // can be absent, so keep the last known node (initially the pack's configured profile).
    static ClientHubSky resolve(HubRoster roster, UUID player, ClientHubSky fallback) {
        for (var node : roster.nodes()) {
            for (var row : node.rows()) {
                if (row.uuid().equals(player)) return node.lobby() ? NONE : node(node.id());
            }
        }
        return fallback;
    }

    boolean showsExpert() { return this == NORMAL; }

    record View(float planetYaw, float planetElevation, float spin, float stationYaw,
                float stationElevation, float bank, float pulse) {}

    View at(long gameTime, float partial) {
        // Use server ticks, independent of the client's frame rate and /time set.
        float day = (Math.floorMod(gameTime, PERIOD) + partial) / PERIOD;
        double phase = day * (Math.PI * 2);
        float drift = (float)Math.sin(phase);
        float rise = (float)Math.cos(phase);
        float sign = showsExpert() ? 1 : -1;
        return new View(-sign * (.395f + .035f * drift), .515f + .045f * rise,
                day * (showsExpert() ? 3 : 4),
                sign * (.455f - .105f * drift), .68f - .085f * rise,
                sign * (-.16f + .055f * rise), (float)Math.pow(.5 + .5 * Math.cos(phase * 300), 6));
    }

    static float visibility(float skyLight, float rain) {
        float clear = 1 - rain;
        return (1 - .5f * (skyLight - .2f)) * clear * clear;
    }

    // The shader pack adapts exposure at night. Keep daylight at full strength and
    // use sky light directly so fading out in rain cannot increase the gain.
    static float shaderGain(float skyLight) {
        return Math.max(.36f, Math.min(1f, .36f + .8f * (skyLight - .2f)));
    }

    // At the tangent to the sphere the distance from the sight line to the centre is 1.
    // End the back of each belt there so it never shines through a translucent daytime globe.
    static double arcStart(float radius) {
        double h = PLANET_RADIUS;
        double sin = (h - Math.sqrt((radius * radius - 1) * (1 - h*h))) / (radius * Math.cos(RING_TILT));
        return Math.asin(Math.max(-1, sin));
    }
}
