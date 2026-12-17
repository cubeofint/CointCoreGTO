package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorDispatch;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.*;
import static java.lang.Math.*;

/** From the two limbs in horizon/orbit.png to a world-space landing point. Times in seconds. */
final class ClientHubApproach implements ClientFreightTrail.Path {
    static final float LAND = HubReactorDispatch.LAND / 1000f;
    static final float VERTICAL = LAND * .63f;
    static final float ENGINES_OFF = LAND * .972f;
    private static final float HALF = (float)(PI / 2);
    private static final float CENTRE = DECK + 2.55f;
    private final int side, turns;
    private final Vector3f landing;
    private final float range;
    private final Vector3f ray;

    ClientHubApproach(int side, int turns, Vector3f pad, float range) {
        this.side = side;
        this.turns = turns;
        this.range = range;
        landing = new Vector3f(0, CENTRE, PAD).rotateY(-HALF * turns).add(pad);
        // Same equirectangular convention as UmbraSky. Depart from the upper, inward limb.
        double longitude = side == 0 ? -.545 : .550;
        double latitude = side == 0 ? .458 : .492;
        ray = new Vector3f((float)(sin(longitude) * cos(latitude)), (float)sin(latitude),
                (float)(-cos(longitude) * cos(latitude)));
    }

    static float lift(float seconds) {
        // Keep the original arc and clearance above Aurora, independent of flight duration.
        float remaining = max(0, 1 - seconds / LAND);
        return 158.75f * remaining * remaining;
    }

    // Inverse distance starts at zero on the celestial sphere. Both lateral velocity and
    // displacement vanish before the final vertical lowering, irrespective of dock orientation.
    float project(float seconds, Vector3f dest) {
        float k = min(1, max(0, seconds / VERTICAL));
        float bend = (1 - k) * (1 - k);
        dest.set(landing).add(side == 0 ? -22*bend : 22*bend, lift(seconds), 0).mul(k).fma(85*bend, ray);
        // Scale the model and its distance together beyond the far plane, retaining parallax.
        float factor = 1 / max(k, dest.length() / range);
        dest.mul(factor);
        return (k + .24f * bend) * factor;
    }

    @Override public Vector3f point(float seconds, Vector3f dest) {
        project(seconds, dest);
        return dest;
    }

    void vessel(PoseStack pose, VertexConsumer mesh, float seconds) {
        var p = new Vector3f();
        float scale = project(seconds, p);
        float bank = (side == 0 ? 1 : -1) * .32f * (1 - ease(seconds, LAND*.32f, VERTICAL));
        float pitch = -.24f * (1 - ease(seconds, LAND*.4f, VERTICAL));
        pose.pushPose();
        try {
            pose.last().pose().translate(p).scale(scale).rotateZ(bank).rotateX(pitch)
                    .rotateY(-HALF * turns).translate(0, -CENTRE, -PAD);
            incoming(pose, mesh, side, p.lengthSquared() < 66 * 66);
        } finally {
            pose.popPose();
        }
    }

    void wake(VertexConsumer mesh, Matrix4f frame, float seconds) {
        int tint = side == 0 ? 0x21baff : 0xff9631;
        float fade = 1 - ease(seconds, LAND*.51f, LAND*.69f);
        var p = new Vector3f();
        float size = project(seconds, p);
        if (seconds >= VERTICAL) {
            // Four retro jets on the cradle's corner brakes, clear of the landing bed.
            float thrust = ease(seconds, VERTICAL, LAND*.70f) * (1 - ease(seconds, LAND*.832f, ENGINES_OFF));
            if (thrust > 0) {
                var nozzle = new Vector3f();
                float length = min(lift(seconds), 2.7f * thrust) * size;
                for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
                    nozzle.set(x * 3.37f, .43f - 2.55f, z * 1.1f).rotateY(-HALF * turns).mul(size).add(p);
                    ClientFreightTrail.brake(mesh, frame, nozzle, length, tint, thrust);
                    glow(mesh, frame, nozzle, 1.28f * size, tint, thrust);
                }
            }
        }
        if (fade <= 0) return;
        ClientFreightTrail.draw(mesh, frame, this, seconds, min(seconds, LAND*.164f), 1.9f * size, tint, fade);
        float radius = 9 * size + p.length() * .035f * (1 - ease(seconds, 0, .66f));
        glow(mesh, frame, p, radius, tint, fade);
    }

    private static void glow(VertexConsumer mesh, Matrix4f frame, Vector3f p, float radius, int tint, float fade) {
        if (p.lengthSquared() < 1) return;
        // A brief flash at departure gives way to a small, soft drive glow.
        var normal = p.negate(new Vector3f()).normalize();
        var up = abs(normal.y) > .99f ? new Vector3f(1,0,0) : new Vector3f(0,1,0);
        var halo = new Matrix4f(frame).translate(p).rotateTowards(normal, up).scale(radius / 16);
        ClientOrbitalSky.glow(mesh, halo, 0, 0, 16, (int)(190 * fade) << 24 | tint);
        ClientOrbitalSky.glow(mesh, halo, 0, 0, 6, (int)(238 * fade) << 24 | 0xffffff);
    }
}
