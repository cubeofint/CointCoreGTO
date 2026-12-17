package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubDisplayTest {
    @Test void bothSidesOfTheDepartureBoardsAreUprightAndClearOfTheCabinRoof() {
        for (var destination : ClientHubDestination.values()) {
            var box = destination.panel;
            assertTrue(box.contains(destination.pad.x,121,121.5));
            // From the aisle the sightline to the subtitle has to clear the front edge of the roof.
            for (double z : new double[]{127,133,145.5}) {
                double height = 113.6 + (box.minY-113.6)*(z-122)/(z-box.maxZ);
                assertTrue(height>119);
            }
            for (int side : new int[]{1,-1}) {
                var eye = box.getCenter().add(0,0,20*side);
                var pose = ClientHubDisplay.plane(new Matrix4f(),box,eye,ClientHubDestination.UNIT);
                var p = pose.transformPosition(new Vector3f(0,0,0));
                var q = pose.transformPosition(new Vector3f(540,140,0));
                assertEquals(-box.getXsize()/2*side,p.x,1e-4);
                assertEquals(box.getXsize()/2*side,q.x,1e-4);
                assertEquals(box.getYsize()/2,p.y,1e-4);
                assertEquals(-box.getYsize()/2,q.y,1e-4);
                assertTrue(side*(eye.z+p.z-box.getCenter().z)>0);
                assertTrue(side*pose.transformDirection(new Vector3f(0,0,1)).z>0);
            }
        }
    }

    @Test void interactionFollowsTheVisiblePlanetRatherThanTheEntireCabin() {
        var look = new Vec3(0,0,-1);
        assertEquals(4,ClientHubOrbitLift.intersect(new Vec3(0,0,-5),look,1),1e-5);
        assertTrue(ClientHubOrbitLift.intersect(new Vec3(.9,0,-5),look,1.08)>0);
        assertTrue(ClientHubOrbitLift.intersect(new Vec3(.9,0,-5),look,.71)<0);
        assertTrue(ClientHubOrbitLift.intersect(new Vec3(0,0,5),look,1)<0);
        assertTrue(ClientHubOrbitLift.intersect(new Vec3(0,1.15,-3),look,1.08)<0);
    }
}
