package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class StructureLibraryTest {
    static final String PRESS="project_press", SLOT="project_custom_01";
    private static StructureForm form(String id,String row) {
        return new StructureForm(id,"Орбитальная матрица",row.length(),1,1,new String[][]{{row}},
                Map.of('A',"minecraft:iron_block"),Map.of());
    }

    @Test void transformsAreInverseAtAllFacings() {
        for (var dir:Direction.Plane.HORIZONTAL) {
            var offset=new BlockPos(-7,-3,14);
            var controller=new BlockPos(-27,20,-90);
            var world=StructureForm.world(controller,dir,offset);
            assertEquals(offset,StructureForm.local(world.subtract(controller),dir));
        }
    }

    @Test void liftAxisSurvivesTransferAndRotationWithoutDuplicatingThePattern() {
        String id="project_zenith";
        var base=form(id,"AXAA");
        var moved=new StructureForm(id,base.name(),4,1,1,base.aisles(),base.blocks(),base.facing(),new StructureForm.Cabin(3,0,0));
        assertEquals(new BlockPos(2,0,0),base.liftOrigin());
        var book=StructureLibrary.EMPTY.change(0,id,base).change(1,id,moved);
        var loaded=StructureLibrary.decode(StructureLibrary.encode(book),StructureLibrary.class);
        assertEquals(1,loaded.history().get(id).size());
        var f=loaded.active(id);
        assertEquals(moved,f);
        for (var front:Direction.Plane.HORIZONTAL)
            assertEquals(BlockPos.ZERO.relative(front.getCounterClockWise(),2),
                    StructureForm.world(BlockPos.ZERO,front,f.liftOrigin().subtract(f.anchor())));
        assertThrows(IllegalArgumentException.class,()->new StructureForm(id,base.name(),4,1,1,base.aisles(),
                base.blocks(),base.facing(),new StructureForm.Cabin(4,0,0)));
        assertThrows(IllegalArgumentException.class,()->new StructureForm(PRESS,base.name(),4,1,1,base.aisles(),
                base.blocks(),base.facing(),moved.cabin()));
    }

    @Test void constraintsRejectBrokenFramesAndOversizedSelection() {
        assertDoesNotThrow(()->StructureForm.dimensions(49,64,49));
        assertDoesNotThrow(()->StructureForm.dimensions(64,64,64));
        assertThrows(IllegalArgumentException.class,()->StructureForm.dimensions(1,97,1));
        assertThrows(IllegalArgumentException.class,()->StructureForm.dimensions(64,65,64));
        assertThrows(IllegalArgumentException.class,()->form(PRESS,"XA X"));
        assertThrows(IllegalArgumentException.class,()->form(PRESS,"AAA"));
        assertThrows(IllegalArgumentException.class,()->form(PRESS,"XAB"));
        assertThrows(IllegalArgumentException.class,()->form(PRESS,"XA").named("§kHidden"));
        assertThrows(IllegalArgumentException.class,()->form(PRESS,"XA").named(" "));
    }

    @Test void portAndCoreSymbolsNeverBecomeOrdinaryParts() {
        var all=new HashSet<Integer>();
        for (int c:StructureForm.MATERIALS.chars().toArray()) {
            assertTrue(c>32 && c<128);
            assertTrue(all.add(c));
            assertEquals(-1,"#XREIOio0123456789".indexOf(c));
        }
    }

    @Test void reselectingAndRestoringKeepsOldDesigns(@TempDir Path temp) throws IOException {
        var a=form(PRESS,"AX");
        var b=form(PRESS,"AXA");
        var start=StructureLibrary.EMPTY.change(0,PRESS,a);
        var second=start.change(1,PRESS,b);
        assertThrows(IllegalArgumentException.class,()->second.change(1,PRESS,null));
        var reset=second.change(2,PRESS,null);
        assertNull(reset.active(PRESS));
        assertEquals(List.of(b,a),reset.history().get(PRESS));
        var selected=reset.change(3,PRESS,a);
        assertEquals(List.of(a,b),selected.history().get(PRESS));
        var path=temp.resolve("serverconfig/project_forms.json");
        selected.write(path);
        assertEquals(selected,StructureLibrary.read(path));
        assertEquals(selected,StructureLibrary.decode(StructureLibrary.encode(selected),StructureLibrary.class));
    }

    @Test void retiringASlotMustNotEnableItsFormerShell() {
        var book=StructureLibrary.EMPTY.change(0,SLOT,form(SLOT,"AX"));
        assertSame(book,book.change(1,SLOT,form(SLOT,"AX")));
        var cleared=book.change(1,SLOT,null);
        assertNull(cleared.active(SLOT));
        assertFalse(cleared.history().containsKey(SLOT));
        assertEquals(1,cleared.change(2,SLOT,form(SLOT,"XA")).history().get(SLOT).size());
    }

    @Test void noSilentEvictionOnHistoryOverflow() {
        var book=StructureLibrary.EMPTY;
        for(int i=1;i<=12;i++) book=book.change(i-1,PRESS,form(PRESS,"X"+"A".repeat(i)));
        var full=book;
        assertThrows(IllegalArgumentException.class,()->full.change(12,PRESS,form(PRESS,"AXAAA")));
        assertEquals(12,full.history().get(PRESS).size());
    }
}
