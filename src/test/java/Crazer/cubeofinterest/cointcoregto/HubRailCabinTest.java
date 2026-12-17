package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static org.junit.jupiter.api.Assertions.*;

class HubRailCabinTest {
    private static List<VoxelShape> at(double a,double along,double across,double y,int time,boolean power) {
        double x=x(a)+Math.cos(a)*along+Math.sin(a)*across;
        double z=z(a)-Math.sin(a)*along+Math.cos(a)*across;
        return HubRailCabin.shapes(List.of(),new AABB(x-.10,FLOOR+y-.05,z-.10,x+.10,FLOOR+y+.05,z+.10),time,power);
    }

    @Test void standingRoomRoofWindowsAndDoorsAtEveryStop() {
        for(int i=0;i<COUNT;i++) {
            var a=i*STEP;
            assertFalse(at(a,0,0,0,60,true).isEmpty());
            assertFalse(at(a,0,0,3.52,60,true).isEmpty());
            assertTrue(at(a,0,0,1.3,60,true).isEmpty());
            for(int side:new int[]{-1,1}) {
                assertFalse(at(a,3,side*1.77,1.6,60,true).isEmpty());
                assertTrue(at(a,0,side*1.77,1.6,60,true).isEmpty());
                assertFalse(at(a,0,side*1.77,1.6,DWELL,true).isEmpty());
                assertTrue(at(a,4,side*2.35,0,60,true).isEmpty());
            }
        }
    }

    @Test void returningPowerKeepsSupportUntilTheNextBoardingWindow() {
        assertTrue(parked(false,false,45));
        assertTrue(parked(true,true,184));
        assertFalse(parked(true,true,PERIOD));
        assertFalse(parked(false,true,PERIOD+184));
    }

    @Test void powerAndMotionFollowTheActualCars() {
        for(int phase=0;phase<PERIOD;phase+=7) {
            double a=STEP*(5+progress(phase));
            assertFalse(at(a,0,0,0,phase,true).isEmpty());
            assertFalse(at(0,0,0,0,phase,false).isEmpty());
        }
        assertTrue(at(0,0,0,0,240,true).isEmpty());
    }
}
