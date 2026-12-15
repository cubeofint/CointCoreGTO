package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class ProjectReceiverTest {
    @Test void freightReceiptsSurviveReloadWithoutReplayingOtherLines() {
        var saved=new CompoundTag();
        int lines=ZenithTier.MAX.slots();
        for (int i=0;i<lines;i++) {
            var line=new CompoundTag();
            line.putInt("Line",i);
            line.putInt("Units",50_000_000-i);
            HubReactorEscrow.append(saved,"Pending",line);
        }
        for (int i=0;i<lines;i++) {
            saved=saved.copy();
            var receipt=saved.getCompound("Pending");
            assertEquals(i,receipt.getInt("Line"));
            assertEquals(50_000_000-i,receipt.getInt("Units"));
            if (i%2==0) {
                var refund=receipt.copy();
                refund.remove("Following");
                refund.putInt("Units",500+i);
                HubReactorEscrow.append(saved,"Returns",refund);
            }
            HubReactorEscrow.advance(saved,"Pending");
        }
        assertFalse(saved.contains("Pending"));
        for (int i=0;i<lines;i+=2) {
            var refund=saved.getCompound("Returns");
            assertEquals(i,refund.getInt("Line"));
            assertEquals(500+i,refund.getInt("Units"));
            HubReactorEscrow.advance(saved,"Returns");
        }
        assertTrue(saved.isEmpty());
    }

    @Test void catalogUsesStableRegistryIdsAndMatchingSprites(@TempDir Path root) throws IOException {
        var dir=root.resolve("project_items");
        assertTrue(ProjectItemDefinition.read(dir).isEmpty());
        Files.createDirectory(dir);
        var first=dir.resolve("01.json");
        Files.writeString(first,"{\"id\":\"matrix\",\"name\":\"Матрица\"}");
        var def=ProjectItemDefinition.read(dir).get(0);
        assertEquals("project/matrix",def.path());
        assertEquals(dir.resolve("matrix.png"),def.texture());
        assertEquals("",def.description());
        var next=dir.resolve("02.json");
        for (String id:List.of("matrix","../escape","a:b","UpperCase","","a".repeat(64))) {
            Files.writeString(next,"{\"id\":\""+id+"\",\"name\":\"Ещё\"}");
            assertThrows(IOException.class,()->ProjectItemDefinition.read(dir));
        }
        Files.writeString(next,"{\"id\":\"ring_1\",\"name\":\"Контур\",\"description\":\"Для врат\"}");
        assertEquals("Для врат",ProjectItemDefinition.read(dir).get(1).description());
    }

    @Test void quotesBoundedByAvailableStockAndRemainingTarget() {
        var token=UUID.randomUUID();
        var pos=new BlockPos(-37,54,10);
        var a=new Row("fluid@minecraft:water",50000000,Long.MAX_VALUE,false);
        var b=new Row("cointcoregto:project/matrix",1000000,500,true);
        assertEquals(50000000,a.limit());
        assertEquals(500,b.limit());
        var panel=new Panel(pos,token,"Реактор",0,List.of(a,b),"",false,a.id(),1000000,ZenithTier.LUV,0,true,0,"");
        assertFalse(panel.running());
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            panel.encode(buf);
            assertEquals(panel,Panel.decode(buf));
            for (var tier : ZenithTier.values()) for (int time : List.of(0,1,tier.ticks())) {
                var zenith=new Panel(pos,token,"Реактор",0,List.of(a,b),"",time==0,"",0,tier,time,true,0,"Ярус");
                zenith.encode(buf);
                assertEquals(zenith,Panel.decode(buf));
            }
            for (int time : List.of(-1,ZenithTier.LUV.ticks()+1))
                assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",false,"",0,ZenithTier.LUV,time,false,0,""));
            assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",true,"",0,ZenithTier.MAX,1,true,2,""));
            var cargo=List.of(new Load(0,1000000,16000),new Load(1,100,10));
            var order=new Request(pos,token,cargo,true);
            order.encode(buf);
            assertEquals(order,Request.decode(buf));
            assertThrows(DecoderException.class,()->new Request(pos,token,cargo,false));
            assertThrows(DecoderException.class,()->new Request(pos,token,List.of(cargo.get(0),cargo.get(0)),true));
            assertThrows(DecoderException.class,()->new Request(pos,token,List.of(),true));
            assertThrows(DecoderException.class,()->new Load(0,10,11));
            for (int action:List.of(REFRESH,RETURN,STOP,0,23)) {
                var request=new Request(pos,token,action,action<0?0:50000000);
                request.encode(buf);
                assertEquals(request,Request.decode(buf));
            }
            assertThrows(DecoderException.class,()->new Request(pos,token,RETURN,1));
            assertThrows(DecoderException.class,()->new Request(pos,token,24,1));
            assertThrows(DecoderException.class,()->new Request(pos,token,0,0));
            assertThrows(DecoderException.class,()->new Request(pos,token,0,50000001));
            new Request(pos,token,0,123).encode(buf);
            buf.writeByte(9);
            assertThrows(DecoderException.class,()->Request.decode(buf));
        } finally {buf.release();}
    }
}
