package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch;
import com.mojang.blaze3d.vertex.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientOrbitalSky.glow;

/** Both sky routes are relative to the moving planet and the banked station, never to a player's base. */
enum ClientOrbitalFreight {
    NORMAL(449, 363, 0x21baff), EXPERT(854, 336, 0xff9631);

    // Dock centres in station.png, also used to draw the permanent landing lights.
    final int x, y;
    private final int tint;

    ClientOrbitalFreight(int x, int y, int tint) {
        this.x = x;
        this.y = y;
        this.tint = tint;
    }

    void beacon(BufferBuilder out, Matrix4f lights) {
        glow(out, lights, x, y, 68, 0x78000000 | tint);
    }

    record Route(Vector3f origin, Vector3f climb, Vector3f approach, Vector3f dock) {
        Vector3f point(float t, Vector3f dest) {
            float u = 1 - t;
            return dest.set(origin).mul(u*u*u).fma(3*u*u*t, climb).fma(3*u*t*t, approach).fma(t*t*t, dock);
        }
    }

    private boolean local(ClientHubSky ground) {
        return (ground == ClientHubSky.NORMAL) == (this == NORMAL);
    }

    Route route(ClientHubSky ground, ClientHubSky.View view) {
        float side = this == NORMAL ? -1 : 1;
        var station = new Matrix4f().rotateY(view.stationYaw()).rotateX(view.stationElevation())
                .translate(0, 0, -1).rotateZ(view.bank());
        float pixel = ClientHubSky.STATION_WIDTH / 1280;
        var dock = station.transformPosition((x - 640) * pixel, (320 - y) * pixel, 0, new Vector3f());
        boolean local = local(ground);
        var approach = station.transformDirection(.19f * side, local ? -.17f : .155f, .04f, new Vector3f()).add(dock);
        if (local) {
            var start = new Vector3f(side * .18f, .01f, -1);
            return new Route(start, new Vector3f(start).add(side * .5f, .1f, 0), approach, dock);
        }
        var start = new Matrix4f().rotateY(view.planetYaw()).rotateX(view.planetElevation())
                .translate(0, 0, -1).scale(ClientHubSky.PLANET_RADIUS)
                .transformPosition(-side * .72f, .71f, 0, new Vector3f());
        return new Route(start, new Vector3f(start).add(-side * .1f, .19f, .06f), approach, dock);
    }

    void draw(BufferBuilder out, Matrix4f sky, ClientHubSky ground, ClientHubSky.View view, int elapsed) {
        var route = route(ground, view);
        float time = Math.min(1, elapsed / (float)HubReactorDispatch.LAND);
        float t = time * (1.35f - .35f * time);
        var centre = route.point(t, new Vector3f());
        var eye = new Vector3f(centre).negate().normalize();
        var tangent = route.point(Math.min(1, t + .002f), new Vector3f())
                .sub(route.point(Math.max(0, t - .002f), new Vector3f()));
        var up = eye.cross(tangent, new Vector3f()).normalize();
        var frame = new Matrix4f(sky).translate(centre).rotateTowards(eye, up);
        float arrival = (elapsed - HubReactorDispatch.LAND) / (float)(HubReactorDispatch.Flights.FADE - HubReactorDispatch.LAND);
        if (arrival >= 0) {
            float fade = 1 - arrival;
            frame.scale(.001f);
            glow(out, frame, 0, 0, (int)(42 + 36 * arrival), alpha(tint, .85f * fade));
            glow(out, frame, 0, 0, (int)(19 * fade), alpha(0xffffff, fade));
            return;
        }

        float size = (local(ground) ? .014f - .007f * t : .0065f + .0035f * (float)Math.sin(t * Math.PI))
                * Math.min(1, .2f + elapsed / 350f) * Math.min(1, .25f - arrival);
        trail(out, sky, route, t, size);
        frame.scale(size);
        glow(out, frame, -2, 0, 5, 0xb0000000 | tint);
        glow(out, frame, -2, 0, 2, 0xffffffff);
        // Faceted pressure vessel, armoured collars and docking cone.
        band(out, frame, -2.05f, -1.72f, .52f, .74f, tint);
        band(out, frame, -1.72f, -1.36f, .96f, .96f, 0x576880);
        band(out, frame, -1.36f, -1.1f, .94f, .94f, tint);
        band(out, frame, -1.1f, 1.1f, .83f, .83f, 0xe9f3ff);
        band(out, frame, -.24f, .24f, .91f, .91f, 0x566981);
        band(out, frame, 1.1f, 1.38f, .95f, .95f, tint);
        band(out, frame, 1.38f, 1.72f, .97f, .97f, 0x576880);
        band(out, frame, 1.72f, 2.25f, .8f, .3f, 0xe9f3ff);
    }

    private static int alpha(int rgb, float a) {
        return (int)(255 * a) << 24 | rgb;
    }

    // Follow the same cubic backwards. Taper both the luminous centre and the diffuse plume.
    private void trail(BufferBuilder out, Matrix4f sky, Route route, float t, float size) {
        var a = route.point(t, new Vector3f());
        var b = new Vector3f();
        var axis = new Vector3f();
        var left = new Vector3f();
        var right = new Vector3f();
        var nextLeft = new Vector3f();
        var nextRight = new Vector3f();
        float length = Math.min(t, .26f);
        if (length <= 0) return;
        for (int layer = 0; layer < 3; layer++) {
            route.point(t, a);
            float width = size * (layer == 0 ? 2.45f : layer == 1 ? 1.05f : .36f);
            float strength = layer == 0 ? .40f : layer == 1 ? .96f : 1;
            int color = layer == 2 ? 0xf3ffff : tint;
            int prev = alpha(color, strength);
            for (int i = 1; i <= 24; i++) {
                float u = i / 24f;
                route.point(t - u * length, b);
                a.cross(b, axis).normalize(width);
                if (i == 1) {
                    a.add(axis, left);
                    a.sub(axis, right);
                }
                b.fma(1 - u, axis, nextLeft);
                b.fma(u - 1, axis, nextRight);
                int next = alpha(color, strength * (1 - u));
                vertex(out, sky, left, color);
                vertex(out, sky, a, prev);
                vertex(out, sky, b, next);
                vertex(out, sky, nextLeft, color);
                vertex(out, sky, a, prev);
                vertex(out, sky, right, color);
                vertex(out, sky, nextRight, color);
                vertex(out, sky, b, next);
                a.set(b);
                left.set(nextLeft);
                right.set(nextRight);
                prev = next;
            }
        }
    }

    private static void vertex(BufferBuilder out, Matrix4f frame, Vector3f p, int color) {
        out.vertex(frame, p.x, p.y, p.z).color(color).endVertex();
    }

    // The local Z axis points at the eye. Emit only the visible half without writing sky depth.
    private static final float[] Y = {-1, -.82f, -.34f, .34f, .82f, 1};
    private static final float[] Z = {0, .57f, .94f, .94f, .57f, 0};
    private static final int[] LIGHT = {48, 107, 197, 255, 142};

    private static void band(BufferBuilder out, Matrix4f frame, float x0, float x1, float r0, float r1, int rgb) {
        for (int i = 0; i < LIGHT.length; i++) {
            int light = LIGHT[i];
            int color = 0xff000000 | ((rgb >> 16) * light / 255) << 16
                    | (((rgb >> 8) & 255) * light / 255) << 8 | (rgb & 255) * light / 255;
            out.vertex(frame, x0, r0 * Y[i], r0 * Z[i]).color(color).endVertex();
            out.vertex(frame, x1, r1 * Y[i], r1 * Z[i]).color(color).endVertex();
            out.vertex(frame, x1, r1 * Y[i+1], r1 * Z[i+1]).color(color).endVertex();
            out.vertex(frame, x0, r0 * Y[i+1], r0 * Z[i+1]).color(color).endVertex();
        }
    }
}
