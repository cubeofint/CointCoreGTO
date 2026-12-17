package Crazer.cubeofinterest.cointcoregto.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientOrbitalFreightTest {
    @Test void bothPathsStayAlignedWithTheMovingSceneThroughoutTheDay() {
        for (var ground : new ClientHubSky[]{ClientHubSky.NORMAL, ClientHubSky.EXPERT}) {
            for (int tick = 0; tick < ClientHubSky.PERIOD; tick += 250) {
                var view = ground.at(tick, .5f);
                var station = new Matrix4f().rotateY(view.stationYaw()).rotateX(view.stationElevation())
                        .translate(0, 0, -16).rotateZ(view.bank()).scale(16 * ClientHubSky.STATION_WIDTH)
                        .scale(1/1280f, -1/1280f, 1).translate(-640, -320, 0);
                var planet = new Matrix4f().rotateY(view.planetYaw()).rotateX(view.planetElevation())
                        .translate(0, 0, -16).scale(16 * ClientHubSky.PLANET_RADIUS).invert();
                for (var lane : ClientOrbitalFreight.values()) {
                    var route = lane.route(ground, view);
                    var start = route.point(0, new Vector3f());
                    boolean local = (lane == ClientOrbitalFreight.NORMAL) == (ground == ClientHubSky.NORMAL);
                    if (local) assertEquals(.01f, start.y, .001f);
                    else assertEquals(1, planet.transformPosition(start.mul(16)).length(), .02f);

                    var arrival = route.point(1, new Vector3f()).mul(16);
                    var light = station.transformPosition(lane.x, lane.y, 0, new Vector3f());
                    assertTrue(arrival.distance(light) < .00001f);
                    // Every point needs a non-degenerate screen tangent for the plume and capsule.
                    var a = route.point(0, new Vector3f());
                    for (int i = 1; i <= 100; i++) {
                        var b = route.point(i * .01f, new Vector3f());
                        assertTrue(b.y > 0 && b.z < 0);
                        assertTrue(a.cross(b).length() > .0001f);
                        a = b;
                    }
                }
            }
        }
    }
}
