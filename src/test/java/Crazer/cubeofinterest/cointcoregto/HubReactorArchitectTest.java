package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorArchitectTest {
    private final UUID run=UUID.randomUUID(), id=UUID.randomUUID(), token=UUID.randomUUID();
    private final BlockPos base=new BlockPos(-21,-59,37);

    @Test void approvalIsSpecificToThisTargetBlueprintRotationAndSeason() {
        var permit=new HubReactorArchitect.Permit(token,id,run,base,1,100);
        var bind=new Request(Action.BIND,id,"",GATE,base,1,token);
        assertTrue(permit.matches(bind,run,100));
        assertFalse(permit.matches(bind,run,101));
        assertFalse(permit.matches(bind,UUID.randomUUID(),0));
        assertFalse(permit.matches(new Request(Action.CHECK,id,"",GATE,base,1,token),run,0));
        assertFalse(permit.matches(new Request(Action.BIND,id,"",GATE,base.above(),1,token),run,0));
        assertFalse(permit.matches(new Request(Action.BIND,id,"",GATE,base,2,token),run,0));
        assertFalse(permit.matches(new Request(Action.BIND,id,"",GATE,base,1,null),run,0));
        assertFalse(permit.matches(new Request(Action.BIND,UUID.randomUUID(),"",GATE,base,1,token),run,0));
    }

    @Test void namesAllowCyrillicWithoutFormattingOrPaths() {
        assertEquals("Горизонт Ё-1",HubReactorLibrary.normalize("  Горизонт    Ё-1  "));
        for (String bad : List.of("","    ","/a","a/b","a§4","Горизонт\n1","a".repeat(41)))
            assertThrows(IllegalArgumentException.class,()->HubReactorLibrary.normalize(bad));
    }

    @Test void validatesBeforePackingCoordinatesIntoNbt() {
        assertTrue(HubReactorMount.validLocation(base,3));
        assertFalse(HubReactorMount.validLocation(base,4));
        assertFalse(HubReactorMount.validLocation(new BlockPos(Integer.MIN_VALUE,0,0),0));
        assertFalse(HubReactorMount.validLocation(new BlockPos(0,-2049,10),0));
    }

    @Test void futureStageWaitsAndPastStageKeepsItsOwnContributions() {
        var plan=new HubReactorPlan(HubReactorPlan.Site.gui(run,true,false),"normal","expert");
        assertNull(HubReactorMount.stage(plan,run,GATE));
        for (String node:List.of("normal","expert"))
            for (var material:HubReactorPlan.Material.values()) plan.credit(node,material,plan.goal(material));
        var gate=plan.successor(UUID.randomUUID(),GATE.key);
        assertSame(gate,HubReactorMount.stage(gate,run,GATE));
        assertSame(plan,HubReactorMount.stage(gate,run,REACTOR));
        assertNull(HubReactorMount.stage(gate,UUID.randomUUID(),REACTOR));
        assertNull(HubReactorMount.stage(gate,run,PORTAL));
        assertNull(HubReactorMount.stage(null,run,GATE));
    }

    @Test void passesOnlyMetadataAndRejectsTrailingBytesOrInvalidTurns() {
        var card=new Card(id,"Горизонт",GATE,5,4,3,40,true,true,false,base,1,"Пауза");
        var panel=new Panel(null,null,base,List.of(card),id,token,"Сохранено",false);
        var mark=new Selection(base,base.above(),false);
        var save=new Request(Action.SAVE,null,"Горизонт",GATE,BlockPos.ZERO,0,token);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            panel.encode(buf);
            assertEquals(panel,Panel.decode(buf));
            mark.encode(buf);
            assertEquals(mark,Selection.decode(buf));
            save.encode(buf);
            assertEquals(save,Request.decode(buf));
            mark.encode(buf);
            buf.writeByte(0);
            assertThrows(DecoderException.class,()->Selection.decode(buf));
            buf.clear();
            new Request(Action.BIND,id,"",GATE,base,4,token).encode(buf);
            assertThrows(DecoderException.class,()->Request.decode(buf));
            buf.clear();
            buf.writeBoolean(false).writeBoolean(false).writeBoolean(false);
            buf.writeVarInt(CAPACITY+1);
            assertThrows(DecoderException.class,()->Panel.decode(buf));
        } finally { buf.release(); }
    }
}
