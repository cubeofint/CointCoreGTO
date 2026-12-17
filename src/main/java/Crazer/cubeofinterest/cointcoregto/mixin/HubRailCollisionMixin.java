package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubRailCabin;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(Entity.class)
abstract class HubRailCollisionMixin {
    // Include the car in vanilla's swept movement and step-up tests on both logical sides.
    @ModifyVariable(method={"collideBoundingBox","m_198894_"}, at=@At("HEAD"), argsOnly=true,
            ordinal=0, remap=false, require=1)
    private static List<VoxelShape> coint$rail(List<VoxelShape> shapes, Entity entity, Vec3 delta,
                                              AABB box, Level level) {
        return entity instanceof Player p && !p.isPassenger() && !p.isSpectator() && !p.noPhysics
                ? HubRailCabin.collide(shapes,p,delta,box,level) : shapes;
    }
}
