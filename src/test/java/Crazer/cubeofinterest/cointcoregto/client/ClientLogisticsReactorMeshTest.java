package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsReactorMesh.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientLogisticsReactorMeshTest {
    @Test void cameraAndOcclusionMatchBothHulls() {
        check(HubReactorBlueprint.PARTS,15,40,19);
        check(HubReactorAurora.build(),24,60,29);
    }

    private static void check(List<Part> parts,int radius,int height,int coreY) {
        var mesh=new ClientLogisticsReactorMesh(parts,radius,height,coreY);
        var preview=new ClientLogisticsReactorMesh(parts);
        assertEquals(radius,preview.radius);
        assertEquals(height,preview.height);
        assertEquals(coreY,preview.coreY);
        for (var p:parts) {
            double radiusToCorner=Math.hypot(Math.abs(p.x())+.5,Math.abs(p.z())+.5);
            assertTrue(radiusToCorner<mesh.frameWidth/2);
            assertTrue(Math.hypot(radiusToCorner,Math.abs(p.y()-mesh.centerY)+.5)<mesh.frameHeight/2);
        }
        var installed=new BitSet();
        for (int n:new int[]{0,parts.size()/2,parts.size()}) {
            installed.set(0,n);
            for (int flags=0;flags<8;flags++) {
                int sx=(flags&X)==0?-1:1,sy=(flags&Y)==0?-1:1,sz=(flags&Z)==0?-1:1;
                mesh.update(installed,sx,sy,sz);
                assertTrue(mesh.center>0 && mesh.center<mesh.size);
                var seen=new BitSet();
                int last=Integer.MIN_VALUE;
                for (int i=0;i<mesh.size;i++) {
                    int entry=mesh.order[i],id=entry>>>5;
                    assertFalse(seen.get(id));
                    seen.set(id);
                    assertEquals(!installed.get(id),(entry&GHOST)!=0);
                    Part part=parts.get(id);
                    int depth=sx*part.x()+sy*(part.y()-coreY)+sz*part.z();
                    assertTrue(depth>=last);
                    assertEquals(i<mesh.center,depth<0);
                    last=depth;
                }
            }
        }
    }

    @Test void oppositeEdgesDoNotWrapOrHideEachOther() {
        var parts=List.of(new Part(-24,0,-24,"minecraft:smooth_stone",0,1),
                new Part(24,59,24,"minecraft:smooth_stone",1,10000));
        var mesh=new ClientLogisticsReactorMesh(parts,24,60,29);
        for (int sign:new int[]{-1,1}) {
            mesh.update(new BitSet(),sign,sign,sign);
            assertEquals(2,mesh.size);
            assertEquals(X|Y|Z|GHOST,mesh.order[0]&31);
            assertEquals(X|Y|Z|GHOST,mesh.order[1]&31);
        }
    }
}
