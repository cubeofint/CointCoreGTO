package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Orthographic projection onto the central pad of the 1280 × 640 Horizon sky texture.
 * The camera matches the station bake (yaw -11°, elevation 23°, 590 blocks across). */
final class ClientOrbitalReactor {
    static final int LEFT = 560, TOP = 168, WIDTH = 160, HEIGHT = 192;
    static final double SCALE = 1280.0 / 590;
    static final double S = Math.sin(Math.toRadians(-11)), C = Math.cos(Math.toRadians(-11));
    static final double UP = Math.sin(Math.toRadians(23)), LEVEL = Math.cos(Math.toRadians(23));
    private static final double EX = S * LEVEL, EY = UP, EZ = C * LEVEL;
    private final ClientLogisticsReactorMesh mesh;
    private final int[] pixels = new int[WIDTH * HEIGHT];

    ClientOrbitalReactor(List<Part> parts) {
        mesh = new ClientLogisticsReactorMesh(parts);
    }

    static double x(Part p) { return x(p.x(),p.z()); }
    static double x(int x,int z) { return 640 + (C * x - S * z) * SCALE; }
    static double y(Part p) { return y(p.x(), p.y(), p.z()); }
    static double y(int x, int y, int z) {
        // The pad floor is at Y=0, so block centres start one and a half blocks above the origin.
        return 320 - (LEVEL * (y + 1.5) - UP * (S * x + C * z)) * SCALE;
    }

    // Only runs when the hub mask changes. Reuse the dispatcher's hidden-face removal
    // and back-to-front ordering so holes and independent halves survive projection.
    int[] paint(BitSet owned) {
        Arrays.fill(pixels, 0);
        mesh.update(owned, -1, 1, 1);
        for (int k = 0; k < mesh.size; k++) {
            int entry = mesh.order[k];
            if ((entry & ClientLogisticsReactorMesh.GHOST) != 0) continue;
            int index = entry >>> 5;
            Part part = mesh.parts.get(index);
            cube(x(part) - LEFT, y(part) - TOP, mesh.tint[index], index);
        }
        return pixels;
    }

    private void cube(double cx, double cy, int color, int index) {
        int left = (int)cx - 2, top = (int)cy - 2;
        boolean lamp = (color & 0x1000000) != 0;
        double variation = .94 + ((index * 31) & 7) * .017;
        // Project a pixel ray into the unit cube. The closest of the three visible
        // faces supplies its shade. The footprint is less than four pixels wide.
        for (int v = top; v <= top + 4; v++) {
            double sy = (cy - v - .5) / SCALE;
            double b = sy * LEVEL;
            for (int u = left; u <= left + 4; u++) {
                double sx = (u + .5 - cx) / SCALE;
                double a = C * sx - S * UP * sy;
                double c = -S * sx - C * UP * sy;
                double tx = (-.5 - a) / EX, ty = (.5 - b) / EY, tz = (.5 - c) / EZ;
                double near = Math.min(tx, Math.min(ty, tz));
                if (near < (.5 - a) / EX || near < (-.5 - b) / EY || near < (-.5 - c) / EZ) continue;
                double shade = lamp ? 1.35 : (near == ty ? 1.15 : near == tx ? .92 : .66) * variation;
                int r = Math.min(255, (int)((color >> 16 & 255) * shade));
                int g = Math.min(255, (int)((color >> 8 & 255) * shade));
                int blue = Math.min(255, (int)((color & 255) * (shade + .07)));
                pixels[v * WIDTH + u] = 0xff000000 | r << 16 | g << 8 | blue;
            }
        }
    }
}
