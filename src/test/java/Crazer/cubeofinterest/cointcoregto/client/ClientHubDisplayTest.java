package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubGuide;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard.Pose;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubDisplayTest {
    @Test void arrivalsBackingIsOpaqueBehindBothFacesAndLeavesTheCornersOpen() {
        var display=new ClientHubDisplay(new AABB(-6.75,-3,-.1,6.75,3,.1),1/32f,Pose.DEFAULT);
        var mesh=new BufferBuilder(256);
        var format=DefaultVertexFormat.POSITION_COLOR;
        for (int side : new int[]{-1,1}) {
            var plane=display.plane(new Matrix4f(),new Vec3(0,0,10*side));
            mesh.begin(VertexFormat.Mode.QUADS,format);
            ClientHubBoard.backing(mesh,plane,display,true);
            var rendered=mesh.end();
            try {
                var vertices=rendered.vertexBuffer();
                assertEquals(12,rendered.drawState().vertexCount());
                for (int i=0;i<12;i++) {
                    int offset=i*format.getVertexSize();
                    float y=vertices.getFloat(offset+4);
                    assertEquals(Math.abs(y)==3f?6.5f:6.75f,Math.abs(vertices.getFloat(offset)));
                    assertEquals(-9.9f-.5f/32,side*vertices.getFloat(offset+8),1e-5);
                    assertEquals(255,vertices.get(offset+15)&255);
                }
            } finally { rendered.release(); }
        }
    }

    @Test void arrivalArchiveIsInReachButDoesNotInterceptTheCentralAisle() {
        var eye=new Vec3(.5,113.62,145.5);
        var center=new Vec3(-3.5,113.65,139.5);
        var forward=new Vec3(0,0,-1);
        assertFalse(Double.isFinite(ClientHubArchiveTerminal.distance(eye,forward)));
        assertTrue(ClientHubArchiveTerminal.distance(eye,center.subtract(eye).normalize())<8);
        assertTrue(ClientHubArchiveTerminal.distance(eye,center.add(0,-.8,0).subtract(eye).normalize())<8);
        assertTrue(ClientHubArchiveTerminal.distance(center.add(0,0,-4),forward.reverse())<4);
        assertFalse(Double.isFinite(ClientHubArchiveTerminal.distance(center.add(0,0,9),forward)));
    }

    @Test void liftGuideKeepsTextAboveExpertPassAndDepartureControls() {
        for (boolean expert : new boolean[]{false,true})
        for (int height : new int[]{200,240,270,350}) for (int rows=3;rows<=12;rows++) {
            int h=ClientHubLiftGuide.panelHeight(rows,height,expert);
            float s=ClientHubLiftGuide.fitText(rows,h,expert);
            int controlsTop=h-45-10-(expert?23:0);
            assertTrue(h<=height-16);
            assertTrue(s>0 && s<=1);
            assertTrue(70+(12*rows+6)*s<=controlsTop-(expert?8:0));
            if (132+12*rows+(expert?31:0)<=h) assertEquals(1f,s);
        }
    }

    @Test void terminalOnlyPromptsForRepairInASeasonBeforeRestoration() {
        int visited=HubGuide.ARRIVAL.bit()|HubGuide.ARCHIVE.bit()|HubGuide.PLANET.bit();
        assertEquals(HubGuide.ARRIVAL,ClientHubGuide.nextPage(null));
        assertEquals(HubGuide.REPAIR,ClientHubGuide.nextPage(new HubGuide.Progress(visited,0,false)));
        assertEquals(HubGuide.UMBRA,ClientHubGuide.nextPage(new HubGuide.Progress(visited,0,true)));
        assertEquals(HubGuide.UMBRA,ClientHubGuide.nextPage(new HubGuide.Progress(visited|HubGuide.REPAIR.bit(),0,false)));
    }

    @Test void archivesKeepMarginsAtEveryGuiScale() {
        for (int[] dim:new int[][]{{1887,1005},{683,384},{480,270},{320,240},{1280,350}}) {
            float s=ClientHubDisplay.inspectorScale(dim[0],dim[1],448,238);
            assertTrue(s*448<=dim[0]*.75 && s*238<=dim[1]*.75);
            assertEquals(.74,Math.max(s*448/dim[0],s*238/dim[1]),.001);
        }
    }

    @Test void rotatedHitAndRenderShareTheSameCenterOnEitherSide() {
        var id=ClientHubDestination.DEEP;
        var view=new ClientHubDisplay(id.panel,ClientHubDestination.UNIT,new Pose(24,7,-500,150,90));
        assertTrue(view.bounds.getXsize()<.1);
        assertEquals(30,view.bounds.getZsize(),.001);
        assertEquals(0,view.center.distanceTo(new Pose(24,7,-500,150,90).move(HubStationBoard.EXPERT.center)),1e-4);
        for (int side : new int[]{1,-1}) {
            var eye=view.center.add(8*side,0,0);
            assertEquals(7.96,view.hit(eye,new Vec3(-side,0,0),10),.001);
            assertFalse(Double.isFinite(view.hit(eye,new Vec3(0,0,side),10)));
            var matrix=view.plane(new Matrix4f(),eye);
            var p=matrix.transformPosition(new Vector3f(270,70,0));
            assertEquals(-side*7.96,p.x,.001);
            assertEquals(0,p.z,.001);
            assertEquals(0,p.y,.001);
        }
    }

    @Test void trailMovesToAnOpenTileByTheRelocatedArchive() {
        // The original X coordinate here would put the archive over the void, east of the bridge.
        assertEquals(-1,ClientHubRoute.destination(ClientHubRoute.Target.HELIOS,new Pose(0,0,400,125,0)));
        var offset=new Pose(-200,0,400,125,0);
        int goal=ClientHubRoute.destination(ClientHubRoute.Target.HELIOS,offset);
        assertTrue(ClientHubRoute.walkable(goal));
        assertTrue(Math.hypot(ClientHubRoute.x(goal),ClientHubRoute.z(goal)-67)<=8);
        var preview=new ClientHubRoute().find(ClientHubRoute.cell(0,136),goal);
        assertNotNull(preview);
        var guide=new ClientHubGuidance(ClientHubRoute.Target.HELIOS);
        guide.destination(goal);
        assertEquals(ClientHubGuidance.Status.READY,guide.update(0,136,0,(x,z)->ClientHubGuidance.Tile.CLEAR));
        assertEquals(preview.cell(preview.last()),guide.goal());
        assertEquals(guide.goal(),guide.path().cell(guide.path().last()));
    }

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
