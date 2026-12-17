package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubRoster;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubSky.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubSkyTest {
    @Test void showsOnlyTheNeighbourOfTheCurrentNode() {
        assertTrue(node("gto-normal").showsExpert());
        assertEquals(NORMAL, node("gto-normal-test"));
        assertFalse(node("gto-expert").showsExpert());
        assertEquals(EXPERT, node("gto-expert-test"));
        assertEquals(NONE, node("gto-hub-lite-test"));
        assertEquals(NONE, node("gto-expertise"));
        assertEquals(NONE, node(""));
    }

    @Test void followsTheLocalPlayersRowInsteadOfColumnOrderOrDisplayNames() {
        UUID player = UUID.randomUUID();
        var me = new HubRoster.Row(player, "Me", "Me", 0, 5);
        var other = new HubRoster.Row(UUID.randomUUID(), "Other", "Other", 0, 5);
        var normal = new HubRoster.Node("gto-normal-test", "Expert", false, 75, List.of(other));
        var expert = new HubRoster.Node("gto-expert-test", "Normal", false, 40, List.of(me));
        var hub = new HubRoster.Node("gto-hub-lite-test", "Hub", true, 50, List.of(me));
        assertEquals(EXPERT, resolve(new HubRoster(List.of(normal, expert)), player, NORMAL));
        assertEquals(NONE, resolve(new HubRoster(List.of(normal, hub)), player, EXPERT));
        assertEquals(EXPERT, resolve(new HubRoster(List.of(normal)), player, EXPERT));
    }

    @Test void bothObjectsStayAboveTheHorizonAndApartThroughoutAnOrbit() {
        for (var side : List.of(NORMAL, EXPERT)) {
            for (int tick = 0; tick < PERIOD; tick += 20) {
                var view = side.at(tick, 0);
                assertTrue(view.planetElevation() > Math.asin(2.05 * PLANET_RADIUS));
                assertTrue(view.stationElevation() > Math.atan(.56 * STATION_WIDTH));
                double separation = Math.acos(Math.sin(view.planetElevation()) * Math.sin(view.stationElevation())
                        + Math.cos(view.planetElevation()) * Math.cos(view.stationElevation())
                        * Math.cos(view.stationYaw() - view.planetYaw()));
                assertTrue(separation > Math.asin(PLANET_RADIUS * (side.showsExpert() ? 2.05 : 1.24))
                        + Math.atan(.56 * STATION_WIDTH));
            }
            assertEquals(side.at(0, .5f), side.at(PERIOD, .5f));
        }
    }

    @Test void ringEndsMeetTheLimbEvenWhenThePlanetIsTranslucent() {
        for (float radius = 1.21f; radius <= 2.05f; radius += .01f) {
            double angle = arcStart(radius);
            double z = radius * Math.sin(angle) * Math.cos(RING_TILT);
            double projected = Math.sqrt(radius * radius - z * z) / (1 / PLANET_RADIUS - z);
            assertEquals(PLANET_RADIUS / Math.sqrt(1 - PLANET_RADIUS * PLANET_RADIUS), projected, .00001);
        }
    }

    @Test void shaderExposureTamesNightBloomWithoutDimmingDaylight() {
        assertEquals(.36f, shaderGain(.2f), .00001f);
        assertEquals(1f, shaderGain(1f), .00001f);
        assertEquals(shaderGain(.2f), shaderGain(0f));
        assertEquals(shaderGain(1f), shaderGain(1.2f));
        for (int step = 20; step < 100; step++) {
            float delta = shaderGain((step+1)/100f) - shaderGain(step/100f);
            assertTrue(delta > 0 && delta < .01f);
        }
    }

    @Test void weatherObscuresTheViewAndNightHasHigherContrast() {
        assertEquals(1, visibility(.2f, 0));
        assertTrue(visibility(1, 0) > .5f && visibility(1, 0) < 1);
        assertTrue(visibility(.2f, .5f) < visibility(1, 0));
        assertEquals(0, visibility(.2f, 1));
    }
}
