package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Fixed to the port side of the arrival hall. No blocks or saved data in the lobby world. */
public final class HubArchiveTerminal {
    public static final double X=-3.5, Y=HubOrbitLift.DECK, Z=139.5;
    public static final int YAW=30;
    public static final float ANGLE=(float)Math.toRadians(YAW);
    public static final AABB BOUNDS=new AABB(X-1.6,Y,Z-1.2,X+1.6,Y+2.55,Z+1.2);
    private static final BlockPos FLOOR=BlockPos.containing(X,Y-1,Z);
    private static final BlockPos SCREEN=FLOOR.above(2);

    private HubArchiveTerminal() {}

    public static boolean present(Level level) {
        return HubOrbitLift.station(level) && level.hasChunkAt(FLOOR)
                && !level.getBlockState(FLOOR).isAir() && level.getBlockState(SCREEN).isAir();
    }

    // Orient the solid volumes exactly like the display, with a shallower upper section.
    private static final AABB[] HULL=hull();
    private static AABB[] hull() {
        var boxes=new ArrayList<AABB>();
        double c=Math.cos(ANGLE), s=Math.sin(ANGLE);
        for (int i=0;i<24;i++) {
            for (int j=0;j<2;j++) {
                double half=(j==0?1.4:1.5)/24, u=(2*i-23)*half;
                double d=j==0?.45:.17;
                double dx=c*half+d*s, dz=s*half+d*c;
                double x=X+c*u,z=Z-s*u;
                boxes.add(new AABB(x-dx,Y+(j==0?0:.89),z-dz,x+dx,Y+(j==0?.89:2.52),z+dz));
            }
        }
        return boxes.toArray(AABB[]::new);
    }

    public static boolean obstructs(int x,int z) {
        for (var b : HULL)
            if (b.intersects(x+.19,Y,z+.19,x+.81,Y+1.8,z+.81)) return true;
        return false;
    }

    private static final class Solid {
        static final VoxelShape[] PARTS=java.util.Arrays.stream(HULL).map(Shapes::create).toArray(VoxelShape[]::new);
    }

    static List<VoxelShape> collide(List<VoxelShape> original,Level level,AABB area) {
        if (!BOUNDS.intersects(area) || !present(level)) return original;
        List<VoxelShape> out=original;
        for (int i=0;i<HULL.length;i++) if (HULL[i].intersects(area)) {
            if (out==original) out=new ArrayList<>(original);
            out.add(Solid.PARTS[i]);
        }
        return out;
    }
}
