package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ClientHubReactorPlacementTest {
    private final ClientHubReactorPlacement plan=new ClientHubReactorPlacement(new BlockPos(-6,-60,-24),0,24,60);

    @Test void includesTheReportedCornerAndTheOppositeExtremes() {
        var obstruction=new BlockPos(-30,-6,-48);
        var occupied=Set.of(obstruction,plan.center().above(29),new BlockPos(18,-1,0),
                new BlockPos(-31,-6,-48),new BlockPos(-30,-61,-48),new BlockPos(18,0,0));
        assertEquals(new BlockPos(-30,-60,-48),plan.min());
        assertEquals(new BlockPos(18,-1,0),plan.max());
        var result=plan.inspect((x,z)->occupied::contains);
        assertFalse(result.missing());
        assertEquals(3,result.count());
        assertEquals(obstruction,result.markers().get(0));
        assertTrue(result.markers().contains(plan.max()));
        assertEquals(2,plan.shift(Direction.EAST,1).inspect((x,z)->occupied::contains).count());
    }

    @Test void scanningSkipsUnloadedChunksAndBoundsTheNumberOfMarkers() {
        var partial=plan.inspect((x,z)->x<0?null:p->false);
        assertTrue(partial.missing());
        assertEquals(0,partial.count());
        var full=plan.inspect((x,z)->p->true);
        assertFalse(full.missing());
        assertEquals(49*49*60,full.count());
        assertEquals(128,full.markers().size());
        assertEquals(128,Set.copyOf(full.markers()).size());
    }

    @Test void movementAndRotationLeaveOriginalDraftIntact() {
        assertEquals(plan,plan.rotate().rotate().rotate().rotate());
        var next=plan.shift(Direction.UP,5).rotate().shift(Direction.WEST,1);
        assertEquals(new BlockPos(-7,-55,-24),next.center());
        assertEquals(1,next.turns());
        assertEquals(new BlockPos(-6,-60,-24),plan.center());
        assertEquals(0,plan.turns());
    }

    @Test void surfaceMasksMatchAllSixWorldNeighboursOfTheFullReactor() {
        var parts=HubReactorAurora.preview();
        var map=new HashMap<BlockPos,Part>();
        parts.forEach(p->map.put(pos(p),p));
        var masks=ClientHubReactorPlacement.surfaces(parts,24,60);
        for (int i=0;i<parts.size();i++) {
            var p=parts.get(i);
            for (var face:Direction.values()) {
                var other=map.get(pos(p).relative(face));
                boolean visible=other==null || other.block().contains("glass") && !other.block().equals(p.block());
                assertEquals(visible,(masks[i]&(1<<face.ordinal()))!=0);
            }
        }
        var glass=new Part(0,0,0,"minecraft:orange_stained_glass",1,100);
        var armor=new Part(1,0,0,"minecraft:white_concrete",1,100);
        var pair=ClientHubReactorPlacement.surfaces(List.of(glass,armor),1,1);
        assertEquals(5,Integer.bitCount(pair[0]));
        assertEquals(6,Integer.bitCount(pair[1]));
    }

    private static BlockPos pos(Part p) { return new BlockPos(p.x(),p.y(),p.z()); }

    @Test void texturedQuadUsesThePreviewVertexFormatWithoutAWindow() {
        var out=new BufferBuilder(256);
        var pose=new PoseStack();
        pose.translate(-.5,59,2.5);
        var data=new int[32];
        data[4]=Float.floatToIntBits(.375f);
        data[5]=Float.floatToIntBits(.25f);
        var face=new BakedQuad(data,-1,Direction.NORTH,null,true);
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
        ClientHubReactorPreviewMesh.emit(out,pose,face,.75f);
        var rendered=out.end();
        try {
            assertEquals(4,rendered.drawState().vertexCount());
            var buffer=rendered.vertexBuffer();
            assertEquals(-.5f,buffer.getFloat(0));
            assertEquals(59f,buffer.getFloat(4));
            assertEquals(2.5f,buffer.getFloat(8));
            assertEquals(.375f,buffer.getFloat(16));
            assertEquals(.25f,buffer.getFloat(20));
        } finally { rendered.release(); }
    }
}
