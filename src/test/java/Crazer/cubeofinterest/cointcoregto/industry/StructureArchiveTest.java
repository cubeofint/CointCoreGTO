package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class StructureArchiveTest {
    private static final String SLOT="project_custom_01", PRESS="project_press", LIFT="project_zenith";
    private static StructureForm form(String id,String name) {
        return new StructureForm(id,name,5,1,1,new String[][]{{"XIAOE"}},
                Map.of('A',"minecraft:iron_block",'I',"test:in",'O',"test:out",'E',"test:power"),
                Map.of('I',Direction.WEST,'E',Direction.UP,'O',Direction.EAST));
    }

    @Test void comparesRelativeToTheControllerRatherThanArrayIndicesOrCodes() {
        var a=new StructureForm(PRESS,"Пресс",3,1,1,new String[][]{{"XAB"}},
                Map.of('A',"test:one",'B',"test:two"),Map.of());
        var b=new StructureForm(PRESS,"Пресс",4,1,1,new String[][]{{"BXBB"}},
                Map.of('B',"test:one"),Map.of());
        assertEquals(new StructureForm.Changes(1,0,1),b.changesFrom(a));
        assertEquals(new StructureForm.Changes(0,1,1),a.changesFrom(b));
    }

    @Test void transferIsPortableAndNeverOverwrites(@TempDir Path temp) throws IOException {
        var a=form(SLOT,"Матрица");
        var schema=StructureBlueprint.of(SLOT,a);
        var one=StructureFiles.export(temp,schema);
        var two=StructureFiles.export(temp,schema);
        assertNotEquals(one,two);
        assertEquals(2,StructureFiles.list(temp).size());
        assertEquals(schema,StructureFiles.read(one));
        assertEquals(a,StructureFiles.read(two).forMachine(SLOT));
        var b=schema.forMachine("project_custom_02");
        assertEquals(form("project_custom_02",a.name()),b);
        assertThrows(IllegalArgumentException.class,()->schema.forMachine(PRESS));
        assertThrows(IllegalArgumentException.class,()->StructureBlueprint.of(PRESS,form(PRESS,"Пресс")).forMachine(SLOT));
        assertThrows(IllegalArgumentException.class,()->StructureBlueprint.of(SLOT,null));
        var stock=StructureBlueprint.of(PRESS,null);
        assertEquals(stock,StructureBlueprint.parse(stock.bytes()));
        var base=new StructureForm(LIFT,"Шахта",2,1,1,new String[][]{{"XR"}},
                Map.of('R',"cointcoregto:project_receiver"),Map.of(),new StructureForm.Cabin(1,0,0));
        assertEquals(base,StructureBlueprint.parse(StructureBlueprint.of(LIFT,base).bytes()).form());
    }

    @Test void malformedFilesCannotResetOrInjectData() {
        var schema=StructureBlueprint.of(PRESS,form(PRESS,"Пресс"));
        String json=new String(schema.bytes(),StandardCharsets.UTF_8);
        for (String invalid:List.of("", "null", "[]","{}", "{", json+"{}",json.replace("XIAOE","XIAOX"),
                json.replace("\"version\": 1","\"version\": 2"),
                json.replace("\"version\": 1","\"version\": 1, \"version\": 1"),
                json.replace("\"kind\": \"shape\"","\"kind\": \"stock\""),
                json.replace("\"width\": 5","\"width\": 97"),
                json.replace("\"WEST\"","\"east\""),
                json.replace("\"name\":","\"nbt\": {},\"name\":"),
                json.replace("\"form\": {","\"form\": null, \"extra\": {"),
                "{\"format\":"+"[".repeat(50000))) {
            assertNotEquals(json,invalid);
            assertThrows(IllegalArgumentException.class,()->StructureBlueprint.parse(invalid.getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(IllegalArgumentException.class,()->StructureBlueprint.parse(new byte[]{(byte)0xff}));
        assertThrows(IllegalArgumentException.class,()->StructureBlueprint.parse(new byte[StructureBlueprint.MAX_BYTES+1]));
        assertThrows(IllegalArgumentException.class,()->StructureBlueprint.of("../escape",null));
    }

    @Test void largeUploadIsBoundedAndOrdered() {
        var grid=new String[64][64];
        for (var layer:grid) Arrays.fill(layer,"A".repeat(64));
        grid[0][0]="X"+"A".repeat(63);
        var form=new StructureForm(SLOT,"Схема",64,64,64,grid,Map.of('A',"minecraft:stone"),Map.of());
        var schema=StructureBlueprint.of(SLOT,form);
        var bytes=schema.bytes();
        int len=bytes.length, chunk=StructureUpload.CHUNK;
        assertTrue(len>chunk);
        var upload=new StructureUpload(SLOT,7,len);
        var part=Arrays.copyOf(bytes,chunk);
        assertThrows(IllegalArgumentException.class,()->new StructureUpload(SLOT,7,StructureBlueprint.MAX_BYTES+1));
        assertThrows(IllegalArgumentException.class,()->upload.append(SLOT,7,len,chunk,part));
        assertThrows(IllegalArgumentException.class,()->upload.append(SLOT,8,len,0,part));
        assertThrows(IllegalArgumentException.class,()->upload.append(PRESS,7,len,0,part));
        for (int i=0;i<len;i+=chunk) {
            var result=upload.append(SLOT,7,len,i,Arrays.copyOfRange(bytes,i,Math.min(i+chunk,len)));
            if (i+chunk<len) assertNull(result); else assertEquals(schema,result);
        }
    }

    @Test void archiveSurvivesDisableRenameRestoreAndRestart(@TempDir Path temp) throws IOException {
        var original=form(SLOT,"Матрица");
        var renamed=original.named("Орбита");
        var a=StructureLibrary.EMPTY.change(0,SLOT,original,"Alice","Редактор");
        var b=a.change(1,SLOT,renamed,"Bob","Импорт JSON");
        assertEquals(1,b.history().get(SLOT).size());
        var c=b.change(2,SLOT,null,"Alice","Отключение");
        assertNull(c.active(SLOT));
        assertTrue(c.history().isEmpty());
        assertEquals(4,c.timeline(SLOT).size());
        assertTrue(c.forPlayers().versions().isEmpty());
        assertFalse(StructureLibrary.JSON.toJson(c.forPlayers()).contains("Bob"));
        var file=temp.resolve("project_forms.json");
        c.write(file);
        var loaded=StructureLibrary.read(file);
        assertEquals(c,loaded);
        assertThrows(IllegalArgumentException.class,()->loaded.version(SLOT,2,2));
        assertThrows(IllegalArgumentException.class,()->loaded.version(SLOT,4,3));
        var saved=loaded.version(SLOT,2,3);
        assertEquals(original,saved.form());
        assertEquals("Alice",saved.author());
        var restored=loaded.change(3,SLOT,saved.form(),"Bob","Откат");
        assertEquals(4,restored.revision());
        assertEquals(original,restored.active(SLOT));
        assertNull(restored.timeline(SLOT).get(1).form());
        assertEquals(renamed,restored.timeline(SLOT).get(2).form());
        assertSame(restored,restored.change(4,SLOT,original));
        assertEquals(StructureVersion.index(restored,SLOT),
                StructureLibrary.decode(StructureLibrary.encode(StructureVersion.index(restored,SLOT)),StructureVersion.Index.class));
    }

    @Test void migrateOldFileAndKeepRecentChanges(@TempDir Path temp) throws IOException {
        var file=temp.resolve("project_forms.json");
        var press=form(PRESS,"Пресс");
        var old=Map.of("revision",7,"history",Map.of(PRESS,List.of(press)),"stock",Set.of(PRESS));
        Files.writeString(file,StructureLibrary.JSON.toJson(old));
        var book=StructureLibrary.read(file);
        assertNull(book.active(PRESS));
        assertEquals(press,book.version(PRESS,1,7).form());
        for (int i=0;i<36;i++) book=book.change(book.revision(),PRESS,press.named("Пресс "+i));
        assertEquals(StructureVersion.LIMIT,book.timeline(PRESS).size());
        assertEquals(43,book.timeline(PRESS).get(0).revision());
        assertEquals(1,book.history().get(PRESS).size());
        assertThrows(IllegalArgumentException.class,()->StructureLibrary.EMPTY.change(0,PRESS,form(SLOT,"Чужая")));
    }
}
