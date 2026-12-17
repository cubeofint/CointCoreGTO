package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Vertical station displays. Keep text upright, and positive local Z towards the reader on either face. */
final class ClientHubDisplay {
    private ClientHubDisplay() {}

    static Matrix4f plane(Matrix4f view, AABB bounds, Vec3 eye, float unit) {
        boolean front = eye.z >= bounds.minZ + (bounds.maxZ - bounds.minZ) * .5;
        double x = front ? bounds.minX : bounds.maxX;
        double z = front ? bounds.maxZ : bounds.minZ;
        float side = front ? unit : -unit;
        return new Matrix4f(view).translate((float)(x-eye.x), (float)(bounds.maxY-eye.y), (float)(z-eye.z))
                .scale(side, -unit, side);
    }
}
