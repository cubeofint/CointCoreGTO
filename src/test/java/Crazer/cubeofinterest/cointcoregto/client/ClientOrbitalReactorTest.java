package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientOrbitalReactor.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientOrbitalReactorTest {
    @Test void fullAndPartialHullsStayInsideThePadAndDismantlingLeavesNoGhosts() {
        for (var parts : List.of(HubReactorBlueprint.PARTS, HubReactorAurora.preview())) {
            var model = new ClientOrbitalReactor(parts);
            var installed = new BitSet();
            for (var part : parts) {
                assertTrue(x(part) - LEFT >= 2 && x(part) - LEFT < WIDTH - 2);
                assertTrue(y(part) - TOP >= 2 && y(part) - TOP < HEIGHT - 2);
            }
            assertEquals(0, size(model.paint(installed)));
            installed.set(0, parts.size() / 4);
            var foundation = model.paint(installed).clone();
            assertTrue(size(foundation) > 0);
            installed.set(0, parts.size());
            assertTrue(size(model.paint(installed)) > size(foundation));
            installed.clear(parts.size() / 4, parts.size());
            assertArrayEquals(foundation, model.paint(installed));
            installed.clear();
            assertEquals(0, size(model.paint(installed)));
        }
    }

    @Test void twoHalvesWithEqualCountsAppearOnDifferentSides() {
        var parts = List.of(new Part(-17, 26, 0, "minecraft:sea_lantern", 0, 0),
                new Part(17, 26, 0, "minecraft:ochre_froglight", 1, 0));
        var model = new ClientOrbitalReactor(parts);
        for (int i = 0; i < 2; i++) {
            var mask = new BitSet();
            mask.set(i);
            var pixels = model.paint(mask);
            assertTrue(size(pixels) > 0);
            for (int j = 0; j < pixels.length; j++)
                if (pixels[j] != 0) assertEquals(i == 0, j % WIDTH < WIDTH / 2);
        }
    }

    private static long size(int[] image) {
        return Arrays.stream(image).filter(pixel -> pixel != 0).count();
    }
}
