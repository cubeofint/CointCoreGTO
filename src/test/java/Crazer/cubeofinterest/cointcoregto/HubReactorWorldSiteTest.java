package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorWorldSiteTest {
    private final BlockPos base=new BlockPos(-351,-59,489);
    private final UUID id=UUID.randomUUID();

    @Test void rotatesRelativeToTheChosenFoundationWithoutChangingItsElevation() {
        var p=new Part(-4,7,9,"minecraft:stone",0,10);
        assertEquals(base.offset(-4,7,9), HubReactorWorldSite.position(base,0,p));
        assertEquals(base.offset(-9,7,-4), HubReactorWorldSite.position(base,1,p));
        assertEquals(base.offset(4,7,-9), HubReactorWorldSite.position(base,2,p));
        assertEquals(base.offset(9,7,4), HubReactorWorldSite.position(base,3,p));
        assertThrows(IllegalArgumentException.class,()->HubReactorWorldSite.position(base,4,p));
    }

    @Test void resolvesOnlyTheBoundGuiReactorEvenWhenTheActiveStageIsDifferent() {
        var plan=new HubReactorPlan(HubReactorPlan.Site.gui(id,true,false),"normal","expert");
        assertSame(plan,HubReactorWorldSite.reactor(plan,id));
        assertNull(HubReactorWorldSite.reactor(null,id));
        assertNull(HubReactorWorldSite.reactor(plan,UUID.randomUUID()));
        var old=new HubReactorPlan(new HubReactorPlan.Site(id,0,45,0,true,false),"normal","expert");
        assertNull(HubReactorWorldSite.reactor(old,id));
        for (String node:new String[]{"normal","expert"})
            for (var m:HubReactorPlan.Material.values()) plan.credit(node,m,plan.goal(m));
        var gate=plan.successor(UUID.randomUUID(),HubReactorChain.GATE.key);
        assertSame(plan,HubReactorWorldSite.reactor(gate,id));
        assertNull(HubReactorWorldSite.reactor(gate,gate.site.id()));
    }

    @Test void persistsOwnershipAndLocksOnLayoutMismatch() {
        CompoundTag tag=new CompoundTag();
        tag.putUUID("Run",id);
        tag.putInt("Layout",PARTS.hashCode());
        tag.putLong("Center",base.asLong());
        tag.putInt("Turns",2);
        tag.putBoolean("Paused",false);
        tag.putBoolean("Removing",true);
        var mask=new BitSet();
        mask.set(0);
        mask.set(90);
        mask.set(PARTS.size()-1);
        tag.putLongArray("Owned",mask.toLongArray());
        var site=HubReactorWorldSite.load(tag);
        assertEquals(tag,site.save(new CompoundTag()));
        assertTrue(site.status().startsWith("Разборка · 3/"));
        assertTrue(site.contains(base.offset(-RADIUS,HEIGHT-1,RADIUS)));
        assertFalse(site.contains(base.above(HEIGHT)));
        assertFalse(site.contains(base.below()));
        assertFalse(site.contains(base.east(RADIUS+1)));
        assertFalse(HubReactorWorldSite.load(new CompoundTag()).contains(BlockPos.ZERO));
        tag.putInt("Layout",PARTS.hashCode()+1);
        var locked=HubReactorWorldSite.load(tag);
        assertTrue(locked.status().contains("заблокированы"));
        assertEquals(tag,locked.save(new CompoundTag()));
    }

    @Test void retainsPaletteAndPartOrderAcrossRestarts() {
        for(var shell:HubReactorShell.values()){
            assertSame(shell,HubReactorShell.saved(shell.layout));
            var tag=new CompoundTag();
            tag.putUUID("Run",id);
            tag.putInt("Layout",shell.layout);
            tag.putLong("Center",base.asLong());
            tag.putInt("Turns",1);
            tag.putBoolean("Paused",false);
            tag.putBoolean("Removing",false);
            var owned=new BitSet();
            owned.set(shell.parts.size()-1);
            tag.putLongArray("Owned",owned.toLongArray());
            var saved=HubReactorWorldSite.load(tag);
            assertEquals(tag,saved.save(new CompoundTag()));
            assertTrue(saved.status().contains(shell.title));
            boolean modern=shell==HubReactorShell.AURORA || shell==HubReactorShell.AURORA_INDUSTRIAL;
            int r=modern?24:15, h=modern?60:40;
            assertEquals(r,shell.radius);
            assertEquals(h,shell.height);
            assertEquals(modern?29:19,shell.coreY);
            assertEquals(base.west(r+15),saved.dock(id).center());
            assertNull(saved.dock(UUID.randomUUID()));
            for (var corner:new BlockPos[]{base.offset(-r,0,r),base.offset(r,h-1,-r)}) {
                assertTrue(saved.contains(corner));
                assertTrue(saved.overlaps(new AABB(corner)));
            }
            assertFalse(saved.overlaps(new AABB(base.east(r+1))));
            assertFalse(saved.contains(base.above(h)));
            assertFalse(saved.contains(base.west(r+1)));
            assertTrue(saved.nearPiston(base.offset(r+14,h+13,-r-14)));
            assertFalse(saved.nearPiston(base.offset(r+15,h+13,-r-14)));
            tag.putBoolean("Removing",true);
            var removing=HubReactorWorldSite.load(tag);
            assertTrue(removing.contains(base.offset(r,h-1,-r)));
            assertNull(removing.dock(id));
            assertEquals(tag,removing.save(new CompoundTag()));
        }
    }

    @Test void siteAndAdminPreviewAgreeOnSavedGeometryAndRejectUnknownLayouts() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var hull:HubReactorShell.values()) {
                b.clear();
                var data=new State(true,base,2,10000,8300,false,-1,false,false,hull.layout);
                data.encode(b);
                var state=State.decode(b);
                assertEquals(data,state);
                assertEquals(hull.radius,state.radius());
                assertEquals(hull.height,state.height());
                assertEquals(hull.coreY,state.coreY());
                b.clear();
                var check=new Reply(false,false,base,2,id,hull.title,hull.layout);
                check.encode(b);
                var reply=Reply.decode(b);
                assertEquals(check,reply);
                assertSame(hull.parts,reply.previewParts());
                assertEquals(state.radius(),reply.radius());
                assertEquals(state.height(),reply.height());
                assertEquals(state.coreY(),reply.coreY());
            }
            b.clear();
            new Reply(true,false,base,0,id,"",0).encode(b);
            assertThrows(DecoderException.class,()->Reply.decode(b));
            b.clear();
            new State(true,base,1,0,0,false,-1,false,true,0).encode(b);
            assertThrows(DecoderException.class,()->State.decode(b));
        } finally { b.release(); }
    }

    @Test void siteProtocolRetainsSignedCoordinatesAndRejectsBadProgressAndTrailingData() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var action:Action.values()) {
                var request=new Request(action,new BlockPos(30000000,-4200,-1000000),3,action==Action.STATUS?null:id);
                request.encode(b);
                assertEquals(request,Request.decode(b));
            }
            var reply=new Reply(true,true,base,3,id,"Пауза монтажа");
            reply.encode(b);
            assertEquals(reply,Reply.decode(b));
            for (var s:new State[]{State.HIDDEN,new State(true,base,1,9967,234,false,-1,false,true),
                    new State(true,base,2,10000,10000,true,13000,false,false)}) {
                s.encode(b);
                assertEquals(s,State.decode(b));
            }
            new State(true,base,2,10001,42,false,0,false,false).encode(b);
            assertThrows(DecoderException.class,()->State.decode(b));
            new Request(Action.CHECK,base,4,null).encode(b);
            assertThrows(DecoderException.class,()->Request.decode(b));
            new Request(Action.REMOVE,base,0,id).encode(b);
            b.writeBoolean(true);
            assertThrows(DecoderException.class,()->Request.decode(b));
        } finally {
            b.release();
        }
    }
}
