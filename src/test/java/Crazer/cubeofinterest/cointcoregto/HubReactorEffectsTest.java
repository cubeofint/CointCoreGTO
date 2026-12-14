package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorEffectNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorEffects.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorEffectsTest {
    private final HubReactorTemplate.Layout size=new HubReactorTemplate.Layout(4,5,7);
    private final BlockPos base=new BlockPos(-76,-59,10);
    private final UUID id=UUID.randomUUID();
    private final Layer star=new Layer(Style.STAR,3,4,6,9,-12,50,0x55ccff);
    private final Layer portal=new Layer(Style.GATE,1,3,0,64,30,100,0xaaaaaa);
    private final HubReactorEffects draft=new HubReactorEffects(0,List.of(star,portal));

    @Test void positionsAndAimMatchEveryBlockAfterAllRotations() {
        for(int t=0;t<4;t++) {
            for(int i=0;i<size.volume();i++) {
                var cell=size.position(base,t,i);
                var l=star.at(size,base,t,cell);
                assertEquals(i/size.depth()%size.width()*2,l.x2());
                assertEquals(i/size.depth()/size.width()*2,l.y2());
                assertEquals(i%size.depth()*2,l.z2());
                assertEquals(Vec3.atCenterOf(cell),l.world(size,base,t));
            }
            var expected=Vec3.atCenterOf(size.min(base,t)).add(Vec3.atCenterOf(size.max(base,t))).scale(.5);
            assertEquals(expected,star.world(size,base,t));
        }
    }

    @Test void activationUsesExactSharedProgress() {
        assertFalse(star.visible(4999));
        assertTrue(star.visible(5000));
        assertFalse(portal.visible(9999));
        assertTrue(portal.visible(10000));
        assertTrue(new Layer(Style.HOLE,0,0,0,1,0,0,0).visible(0));
    }

    @Test void rejectsConflictsEvenAfterRemovingLastLayerAndReloading() {
        var first=HubReactorEffects.EMPTY.replace(size,draft);
        var second=first.replace(size,new HubReactorEffects(1,List.of()));
        var recovered=HubReactorEffects.load(second.save());
        assertEquals(2,recovered.revision());
        assertTrue(recovered.layers().isEmpty());
        assertThrows(IllegalArgumentException.class,()->recovered.replace(size,draft));
    }

    @Test void allPresetsAndSignedCoordinatesSurviveNbt() {
        var effects=new ArrayList<Layer>();
        for (var style:Style.values()) effects.add(new Layer(style,-32,40,44,3,-30,42,style.color));
        var s=new HubReactorEffects(5,effects).validate(size);
        effects.clear();
        assertEquals(5,s.layers().size());
        assertEquals(s,HubReactorEffects.load(s.save()).validate(size));
        var bad=s.save();
        bad.getList("Layers",10).getCompound(0).putIntArray("Settings",new int[]{1,2});
        assertThrows(IllegalArgumentException.class,()->HubReactorEffects.load(bad));
    }

    @Test void enforcesDataAndDrawingLimits() {
        assertThrows(IllegalArgumentException.class,()->new HubReactorEffects(0,Collections.nCopies(9,star)));
        assertThrows(IllegalArgumentException.class,()->new Layer(Style.BEAM,0,0,0,0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Layer(Style.BEAM,0,0,0,65,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Layer(Style.BEAM,0,0,0,4,31,0,0));
        assertThrows(IllegalArgumentException.class,()->new Layer(Style.BEAM,0,0,0,4,0,101,0));
        assertThrows(IllegalArgumentException.class,()->new Layer(Style.BEAM,0,0,0,4,0,0,-1));
        var outside=new Layer(Style.STAR,39,0,0,8,1,1,0);
        assertThrows(IllegalArgumentException.class,()->HubReactorEffects.EMPTY.replace(size,new HubReactorEffects(0,List.of(outside))));
    }

    @Test void boundedEditorAndViewerPacketsRoundTripSeparately() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var edit=new Edit(id,draft);
            edit.encode(b);
            assertEquals(edit,Edit.decode(b));
            var site=new Site(id,size,base,3,draft.layers());
            var snap=new Snapshot(List.of(site));
            snap.encode(b);
            assertEquals(snap,Snapshot.decode(b));
            var reply=new Reply(id,"Готово",site,true,7,new int[]{0,7,30});
            reply.encode(b);
            var decoded=Reply.decode(b);
            assertEquals(site,decoded.site());
            assertEquals(7,decoded.revision());
            assertArrayEquals(reply.cells(),decoded.cells());
            b.writeUUID(id).writeBoolean(true).writeLong(2).writeByte(9);
            assertThrows(DecoderException.class,()->Edit.decode(b));
            b.clear();
            new Edit(id,null).encode(b);
            b.writeInt(5);
            assertThrows(DecoderException.class,()->Edit.decode(b));
            b.clear();
            new Reply(id,"",site,false,0,new int[]{size.volume()}).encode(b);
            assertThrows(DecoderException.class,()->Reply.decode(b));
        } finally { b.release(); }
    }
}
