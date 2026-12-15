package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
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
        var panel=new Panel(pos,token,"Реактор",0,List.of(a,b),"",false,a.id(),1000000,-1);
        assertFalse(panel.zenith());
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            panel.encode(buf);
            assertEquals(panel,Panel.decode(buf));
            for (int time : List.of(0,1,FLIGHT_TICKS)) {
                var zenith=new Panel(pos,token,"Реактор",0,List.of(a,b),"",time==0,"",0,time);
                assertTrue(zenith.zenith());
                zenith.encode(buf);
                assertEquals(zenith,Panel.decode(buf));
            }
            for (int time : List.of(-2,FLIGHT_TICKS+1))
                assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",false,"",0,time));
            assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",true,"",0,1));
            for (int action:List.of(REFRESH,RETURN,0,23)) {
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
