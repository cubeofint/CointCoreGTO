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
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;
import static org.junit.jupiter.api.Assertions.*;

class ProjectReceiverTest {
    @Test void seriesSurvivesOnlyAsAnUnsentOwnerBudget() {
        var owner=UUID.randomUUID();
        var project=UUID.randomUUID();
        var iron=new HubReactorMaterial("minecraft:iron_ingot","forge:ingots/iron",100000,100000);
        var water=new HubReactorMaterial("fluid@minecraft:water","",50000000,50000000);
        var a=new ZenithSeries.Parcel(iron,iron.id(),project,100000,10000);
        var b=new ZenithSeries.Parcel(water,water.id(),project,50000000,5000000);
        var series=new ZenithSeries(UUID.randomUUID(),ZenithTier.UEV,List.of(a,b));
        var saved=series.save(owner);
        assertEquals(series,ZenithSeries.load(saved.copy(),owner));
        assertNull(ZenithSeries.load(saved,UUID.randomUUID()));
        assertNull(ZenithSeries.load(saved,null));
        assertThrows(IllegalArgumentException.class,()->new ZenithSeries(UUID.randomUUID(),ZenithTier.MAX,List.of(a,a)));
        assertThrows(IllegalArgumentException.class,()->new ZenithSeries(UUID.randomUUID(),ZenithTier.LUV,List.of(a)));
        var truncated=saved.copy();
        truncated.getList("Lines",10).getCompound(0).putInt("Left",0);
        assertThrows(IllegalArgumentException.class,()->ZenithSeries.load(truncated,owner));
        saved.putInt("Tier",100);
        assertThrows(IllegalArgumentException.class,()->ZenithSeries.load(saved,owner));
    }

    @Test void onlyActualDebitsReduceRemainingCargoAndNewQuotaCapsLastFlight() {
        var iron=new HubReactorMaterial("minecraft:iron_ingot","",100000,100000);
        var copper=new HubReactorMaterial("minecraft:copper_ingot","",15000,15000);
        var target=UUID.randomUUID();
        var a=new ZenithSeries.Parcel(iron,iron.id(),target,100000,10000);
        var b=new ZenithSeries.Parcel(copper,copper.id(),target,15000,8000);
        var next=ZenithSeries.outstanding(List.of(a,b),Map.of(iron.id(),3200));
        assertEquals(96800,next.get(0).left());
        assertEquals(b,next.get(1));
        var last=b.remainder(9050,8000);
        assertEquals(1050,last.left());
        assertEquals(1050,last.rate());
        assertTrue(ZenithSeries.outstanding(List.of(last),Map.of(copper.id(),1050)).isEmpty());
        assertThrows(IllegalArgumentException.class,()->a.remainder(100001,0));
        assertThrows(IllegalArgumentException.class,()->a.remainder(100000,10001));
    }

    @Test void pausedSeriesAndPendingFlightLimitsRoundTrip() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        var lines=List.of(new Pending("minecraft:iron_ingot",100000,10000,2),
                new Pending("fluid@minecraft:water",50000000,4000000,3,ZenithTier.UEV.ordinal()));
        try {
            for (var state:State.values()) {
                var manifest=new Manifest(state,ZenithTier.UEV,lines);
                assertEquals(13,manifest.flights());
                var panel=new Panel(BlockPos.ZERO,UUID.randomUUID(),"Серия",1,List.of(),"",false,"",0,
                        ZenithTier.UEV,60,true,manifest,"",UUID.randomUUID());
                panel.encode(buf);
                assertEquals(panel,Panel.decode(buf));
            }
            assertThrows(DecoderException.class,()->new Manifest(State.ACTIVE,ZenithTier.UHV,lines));
            assertThrows(DecoderException.class,()->new Manifest(State.ACTIVE,ZenithTier.UEV,
                    List.of(new Pending("minecraft:iron_ingot",2,1,1,ZenithTier.UIV.ordinal()))));
            assertThrows(DecoderException.class,()->new Pending("minecraft:iron_ingot",100,101));
            assertThrows(DecoderException.class,()->new Request(BlockPos.ZERO,UUID.randomUUID(),RESUME,1));
        } finally {buf.release();}
    }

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
        var a=new Row("fluid@minecraft:water",50000000,Long.MAX_VALUE,false,null,43,ZenithTier.UHV.ordinal());
        assertTrue(a.locked(ZenithTier.LUV));
        assertFalse(a.locked(ZenithTier.UHV));
        assertFalse(a.locked(ZenithTier.MAX));
        for (int tier: List.of(-2,9,127))
            assertThrows(DecoderException.class,()->new Row(a.id(),50,1,false,null,1,tier));
        assertThrows(DecoderException.class,()->new Row(a.id(),50,1,false,null,1025,0));
        assertThrows(DecoderException.class,()->new Row(a.id(),50,1,false,null,0));
        assertThrows(DecoderException.class,()->new Pending(a.id(),50,1,1025));
        var b=new Row("cointcoregto:project/matrix",1000000,500,true);
        assertEquals(50000000,a.limit());
        assertEquals(500,b.limit());
        var panel=new Panel(pos,token,"Реактор",0,List.of(a,b),"",false,a.id(),1000000,ZenithTier.LUV,0,true,null,"",null);
        assertFalse(panel.running());
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            panel.encode(buf);
            assertEquals(panel,Panel.decode(buf));
            for (var tier : ZenithTier.values()) for (int time : List.of(0,1,tier.ticks())) {
                var zenith=new Panel(pos,token,"Реактор",0,List.of(a,b),"",time==0,"",0,tier,time,true,null,"Ярус",token);
                zenith.encode(buf);
                assertEquals(zenith,Panel.decode(buf));
            }
            for (int time : List.of(-1,ZenithTier.LUV.ticks()+1))
                assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",false,"",0,ZenithTier.LUV,time,false,null,"",null));
            assertThrows(DecoderException.class,()->new Panel(pos,token,"",0,List.of(),"",true,"",0,ZenithTier.MAX,1,true,new Manifest(State.ACTIVE,ZenithTier.MAX,List.of(new Pending(a.id(),100,10))),"",null));
            var cargo=List.of(new Load(0,1000000,16000),new Load(1,100,10));
            var order=new Request(pos,token,cargo,true);
            order.encode(buf);
            assertEquals(order,Request.decode(buf));
            assertThrows(DecoderException.class,()->new Request(pos,token,cargo,false));
            assertThrows(DecoderException.class,()->new Request(pos,token,List.of(cargo.get(0),cargo.get(0)),true));
            assertThrows(DecoderException.class,()->new Request(pos,token,List.of(),true));
            assertThrows(DecoderException.class,()->new Load(0,10,11));
            for (int action:List.of(REFRESH,RETURN,STOP,PAUSE,RESUME,0,23)) {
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
