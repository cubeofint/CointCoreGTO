package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.BitSet;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubLightPatternTest {
    private static long at(int x, int y, int z) {
        for (var sample : ClientHubLightPattern.STRIPS)
            if (sample.offset().equals(new Vec3i(x, y, z))) return sample.flags();
        throw new AssertionError("Missing neighbour");
    }

    @Test void sixFacesUseTheirOwnTextureAxes() {
        assertEquals(6, ClientHubLightPattern.LAMPS.length);
        assertEquals(18, ClientHubLightPattern.STRIPS.length);
        assertEquals(1, ClientHubLightPattern.tile(at(0,0,-1), Direction.UP));
        assertEquals(4, ClientHubLightPattern.tile(at(0,0,-1), Direction.DOWN));
        assertEquals(2, ClientHubLightPattern.tile(at(1,0,0), Direction.SOUTH));
        assertEquals(8, ClientHubLightPattern.tile(at(1,0,0), Direction.NORTH));
        assertEquals(2, ClientHubLightPattern.tile(at(0,0,-1), Direction.EAST));
        assertEquals(8, ClientHubLightPattern.tile(at(0,0,-1), Direction.WEST));
        for (var side : Direction.values())
            assertEquals(side.getAxis().isVertical() ? 0 : 1, ClientHubLightPattern.tile(at(0,1,0), side));
    }

    @Test void diagonalLanesJoinAtCornersButDoNotShortCircuitAtElbows() throws IOException {
        var set = new BitSet();
        for (int i = 0; i < 256; i++) set.set(ClientHubLightPattern.tile(i, Direction.DOWN));
        assertEquals(47, set.cardinality());
        assertEquals(47, set.length());
        long ne = at(1,0,-1), sw = at(-1,0,1);
        assertEquals(3, ClientHubLightPattern.tile(ne | at(1,0,0) | at(0,0,-1), Direction.UP));
        int diagonal = ClientHubLightPattern.tile(ne | sw, Direction.UP);
        assertNotEquals(diagonal, ClientHubLightPattern.tile(at(-1,0,-1) | at(1,0,1), Direction.UP));
        for (String id : new String[]{"cyan","amber","white"}) {
            var strip = atlas(id, 8);
            int center = pixel(strip, diagonal, 32, 32);
            assertEquals(center, pixel(strip, diagonal, 63, 0));
            assertEquals(center, pixel(strip, diagonal, 0, 63));
            assertNotEquals(center, pixel(strip, diagonal, 0, 0));
            for (int i = 0; i < 64; i++) {
                assertEquals(pixel(strip, 10, i, 32), pixel(strip, 5, 32, i));
                assertEquals(pixel(strip, 10, 0, i), pixel(strip, 10, 63, i));
                assertEquals(pixel(strip, 5, i, 0), pixel(strip, 5, i, 63));
            }
        }
    }

    @Test void lampDiffusersHaveNoInternalRimsOnEitherAxis() throws IOException {
        for (String id : new String[]{"sea_lantern","ochre_froglight"}) {
            var lamp = atlas(id, 4);
            for (int i = 0; i < 64; i++) {
                assertEquals(pixel(lamp, 2, 63, i), pixel(lamp, 8, 0, i));
                assertEquals(pixel(lamp, 4, i, 63), pixel(lamp, 1, i, 0));
                assertEquals(pixel(lamp, 10, 32, i), pixel(lamp, 10, 0, i));
                assertEquals(pixel(lamp, 5, i, 32), pixel(lamp, 5, i, 0));
            }
        }
    }

    @Test void maskOnlyCoversTheFiveOldLetterRows() {
        for (int sign : new int[]{-1, 1}) {
            assertTrue(ClientHubConnectedLights.isLetter(new BlockPos(sign*39, 121, 112)));
            assertTrue(ClientHubConnectedLights.isLetter(new BlockPos(sign*13, 125, 112)));
            assertFalse(ClientHubConnectedLights.isLetter(new BlockPos(sign*24, 126, 112)));
            assertFalse(ClientHubConnectedLights.isLetter(new BlockPos(sign*24, 120, 112)));
            assertFalse(ClientHubConnectedLights.isLetter(new BlockPos(sign*24, 123, 111)));
        }
    }

    private static BufferedImage atlas(String id, int columns) throws IOException {
        var file = ClientHubLightPatternTest.class.getResource("/assets/cointcoregto/textures/block/orbit_ctm_" + id + ".png");
        assertNotNull(file);
        var image = ImageIO.read(file);
        assertEquals(64 * columns, image.getWidth());
        assertEquals(64 * columns, image.getHeight());
        return image;
    }

    private static int pixel(BufferedImage image, int tile, int x, int y) {
        int columns = image.getWidth() / 64;
        return image.getRGB((tile % columns) * 64 + x, (tile / columns) * 64 + y);
    }
}
