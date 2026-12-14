package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlockbench;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionCodec;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorSequence.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorBlendTest {
    @Test void shortestRotationAndLocalBlendCarryChild() {
        var scene=new HubReactorMotion(List.of(new Part("Main",-1,ZERO,ZERO,List.of()),
                new Part("Child",0,ONE,ZERO,List.of())),List.of(),List.of(),List.of(
                new Clip("A",500,false,List.of(new Key(0,Track.ROTATION,500,new Vec(0,0,350),Ease.LINEAR))),
                new Clip("B",500,true,List.of(new Key(0,Track.ROTATION,0,new Vec(0,0,10),Ease.LINEAR),
                        new Key(0,Track.SCALE,0,ONE.mul(3),Ease.LINEAR),
                        new Key(0,Track.POSITION,0,new Vec(2,0,0),Ease.LINEAR)))),0,100,
                List.of(new Cue(100,0,0),new Cue(100,1,1000)));
        var pose=ClientHubReactorMotionModel.matrices(scene,sample(scene,0,1000));
        var point=pose[1].transformPosition(new Vector3f(1,0,0));
        assertEquals(3,point.x,.0001);
        assertEquals(0,point.y,.0001);
    }

    @Test void bundledGateKeepsItsScheduleOnPublishAndFurtherImport() throws Exception {
        String json=Files.readString(Path.of("docs/examples/Horizon-Launch.bbmodel"));
        var gate=HubReactorBlockbench.read(json,"Gate",ZERO,EMPTY).scene()
                .schedule(List.of(new Cue(50,0,0),new Cue(100,1,0),new Cue(100,2,350)));
        var copy=HubReactorMotionCodec.decode(HubReactorMotionCodec.encode(gate));
        assertEquals(338,copy.cubes().size());
        assertEquals(3,copy.clips().size());
        assertEquals(17,copy.parts().size());
        assertEquals("Вращение",copy.clips().get(sample(copy,1,3550).clip()).name());
        assertEquals(gate.cues(),HubReactorBlockbench.read(json,"Second",ZERO,copy).scene().cues());
        for(int p:List.of(5000,10000)){
            var phase=HubReactorSequence.phase(copy,p);
            for(int t=0;t<=10000;t+=50){
                for(var transform:ClientHubReactorMotionModel.matrices(copy,sample(copy,phase,t)))assertTrue(transform.isFinite());
            }
        }
    }
}
