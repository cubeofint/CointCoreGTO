package Crazer.cubeofinterest.cointcoregto;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.*;

class HubReactorMotionTest {
    private static final String V5="""
            {"meta":{"format_version":"5.0","model_format":"free"},
             "elements":[{"uuid":"e","type":"cube","from":[0,0,0],"to":[16,32,8]}],
             "groups":[{"uuid":"bone","name":"Root","origin":[8,0,0]}],
             "outliner":[{"uuid":"bone","children":["e"]}],
             "animations":[{"name":"Loop","length":2,"loop":"loop","animators":{"bone":{"keyframes":[
              {"channel":"rotation","time":0,"data_points":[{"x":0,"y":0,"z":0}]},
              {"channel":"rotation","time":2,"data_points":[{"x":90,"y":45,"z":360}]},
              {"channel":"position","time":1,"data_points":[{"x":"16","y":"32","z":0}]},
              {"channel":"scale","time":1,"data_points":[{"x":"2"}]}
             ]}}}]}
            """;
    private static HubReactorMotion parse(String source) {
        return HubReactorBlockbench.read(source,"Gate",ZERO,EMPTY).scene();
    }

    @Test void importsV5GroupPivotAndNumericStrings(){
        var m=parse(V5);
        assertEquals(2,m.parts().size());
        assertEquals(new Vec(.5f,0,0),m.parts().get(1).pivot());
        assertEquals(0,m.parts().get(1).parent());
        assertEquals(1,m.cubes().get(0).part());
        assertEquals(new Vec(1,2,.5f),m.cubes().get(0).to());
        assertEquals(new Vec(45,22.5f,180),m.clip().sample(1,Track.ROTATION,1000));
        assertEquals(new Vec(1,2,0),m.clip().sample(1,Track.POSITION,500));
        assertEquals(ONE.mul(2),m.clip().sample(1,Track.SCALE,2000));
        assertEquals(ONE,m.clip().sample(0,Track.SCALE,50));
        assertEquals(1,m.clip().at(4001));
    }
    @Test void matchesLegacyAxisConventionAndNestedOutliner(){
        String old=V5.replace("5.0","4.10").replace("\"groups\"","\"ignored\"")
                .replace("\"children\"","\"name\":\"Root\",\"origin\":[8,0,0],\"children\"")
                .replace("90","-90").replace("45","-45").replace("\"16\"","\"-16\"");
        assertEquals(parse(V5),parse(old));
    }
    @Test void correctStepEaseEndpointsAndDeletion(){
        var c=EMPTY.clip().key(0,Track.POSITION,10,ZERO,Ease.STEP).key(0,Track.POSITION,110,ONE,Ease.LINEAR);
        assertEquals(ZERO,c.sample(0,Track.POSITION,109));
        assertEquals(ONE,c.sample(0,Track.POSITION,110));
        c=c.key(0,Track.POSITION,10,ZERO,Ease.SMOOTH);
        assertEquals(ONE.mul(.15625f),c.sample(0,Track.POSITION,35));
        assertEquals(2,c.keys().size());
        assertEquals(ONE,c.key(0,Track.POSITION,10,null,Ease.LINEAR).sample(0,Track.POSITION,0));
        assertEquals(50,new Clip("one",50,false,List.of()).at(300));
    }
    @Test void rejectsUnsupportedDataBeforeReplacingDraft(){
        for(String bad:List.of(V5.replace("cube","mesh"),V5.replace("5.0","6.0"),
                V5.replace("\"32\"","\"query.life_time\""),V5.replace("\"32\"","\"NaN\""),
                V5.replace("\"children\":[\"e\"]","\"children\":[\"e\",\"e\"]"),
                V5.replace("\"elements\":","\"textures\":[{\"path\":\"test.png\"}],\"elements\":"),
                V5.replace("\"channel\":\"scale\"","\"channel\":\"position\""))){
            assertThrows(IllegalArgumentException.class,()->parse(bad));
        }
    }
    @Test void strictBinaryRoundTripAndTruncation(){
        var scene=parse(V5).change(2,new Part("Камень",1,ONE,ZERO,List.of(3,5,21))).choose(0,70);
        var bytes=HubReactorMotionCodec.encode(scene);
        assertEquals(scene,HubReactorMotionCodec.decode(bytes));
        assertEquals(3,scene.cells().cardinality());
        assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(Arrays.copyOf(bytes,bytes.length-1)));
        assertThrows(IllegalArgumentException.class,()->HubReactorMotionCodec.decode(Arrays.copyOf(bytes,bytes.length+1)));
        assertThrows(IllegalArgumentException.class,()->scene.change(3,new Part("bad",0,ZERO,ZERO,List.of(5))));
        assertThrows(IllegalArgumentException.class,()->scene.change(3,new Part("bad",3,ZERO,ZERO,List.of())));
    }
    @Test void reassemblesOnlyMatchingContiguousChunks(){
        var id=UUID.randomUUID();
        var a=new Request(id,3,24256,0,new byte[24000]);
        var b=new Request(id,3,24256,24000,new byte[256]);
        var upload=new Upload(a);
        assertThrows(IllegalArgumentException.class,()->upload.append(b));
        assertFalse(upload.append(a));
        assertThrows(IllegalArgumentException.class,()->upload.append(a));
        assertThrows(IllegalArgumentException.class,()->upload.append(new Request(id,2,24256,24000,new byte[256])));
        assertTrue(upload.append(b));
        assertThrows(IllegalArgumentException.class,()->new Upload(new Request(id,1,BYTES+1,0,new byte[0])));
    }

    @Test void removingAnImportedRootKeepsOtherTracksAndChildren(){
        var m=HubReactorBlockbench.read(V5,"Second",ZERO,parse(V5)).scene().without(0);
        assertEquals(2,m.parts().size());
        assertEquals("Second",m.parts().get(0).name());
        assertEquals(0,m.parts().get(1).parent());
        assertEquals(1,m.cubes().get(0).part());
        assertTrue(m.clips().get(0).keys().isEmpty());
        assertEquals(4,m.clip().keys().size());
        assertEquals(1,m.clip().keys().get(0).part());
        assertEquals(EMPTY,m.without(0));
    }
    @Test void versionAndPerFaceTextureCoordinates(){
        String src=V5.replace("\"elements\":","\"textures\":[{\"uv_width\":32,\"uv_height\":16,\"source\":\"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFgAI/ScL1WQAAAABJRU5ErkJggg==\"}],\"elements\":")
            .replace("\"type\":\"cube\"","\"type\":\"cube\",\"faces\":{\"east\":{\"uv\":[0,4,8,12],\"rotation\":90,\"texture\":0}}");
        var m=parse(src);
        var blob=HubReactorMotionCodec.encode(m);
        var copy=HubReactorMotionCodec.decode(blob);
        assertArrayEquals(m.skins().get(0).png(),copy.skins().get(0).png());
        assertEquals(new Face(0,0,.25f,.25f,.75f,1),copy.cubes().get(0).faces().get(1));
        assertEquals(-2,copy.cubes().get(0).faces().get(0).skin());
    }
}
