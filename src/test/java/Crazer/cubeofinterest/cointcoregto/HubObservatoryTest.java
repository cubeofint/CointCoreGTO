package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubEchoClock.*;
import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static org.junit.jupiter.api.Assertions.*;

class HubObservatoryTest {
    private static Aim aim(Target t,float phase) {
        var b=t.bearing(phase);
        return new Aim(b.yaw(),b.pitch(),3,t.mode);
    }
    @Test void countdownUsesTheRealSkyWindowAcrossTheBoundary() {
        for (var t:TARGETS) {
            if (t.echo==null) continue;
            for (long time=0;time<40_000;time+=213) {
                Window w=next(time,t.echo);
                long end=w.start()+t.echo.duration;
                assertTrue(end>time);
                assertEquals(w,at(w.start(),t.stage,false));
                assertEquals(-1,t.phase(w.start(),t.stage-1));
                assertEquals(1,t.waitTicks(w.start()-1));
                assertEquals(0,t.waitTicks(end-1));
                assertTrue(t.waitTicks(end)>0);
                assertEquals(-1,t.phase(end,t.stage));
                assertEquals(0,t.phase(w.start(),t.stage));
                assertTrue(t.ready(aim(t,.5f),t.phase(w.start()+t.echo.duration/2,t.stage)));
            }
        }
    }

    @Test void malformedDriveCommandsAndDistantOperatorsCannotScan() {
        for (float f:new float[]{Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NaN,200,-200}) {
            assertThrows(IllegalArgumentException.class,()->new Aim(f,0,1,Mode.HEAT));
            assertThrows(IllegalArgumentException.class,()->new Aim(0,f,2,Mode.HEAT));
        }
        assertThrows(IllegalArgumentException.class,()->new Aim(0,0,6,Mode.HEAT));
        assertTrue(atDesk(.5,112,231.5));
        assertFalse(atDesk(.5,111,231.5));
        assertFalse(atDesk(20.5,112,27.5));
        assertFalse(atDesk(.5,112,250));
        assertTrue(new Bearing(-179,15).centered(new Aim(179,15,2,Mode.RADIO)));
    }

    @Test void onlyOneContactPerCorrectlyTunedLens() {
        for (var t:TARGETS) {
            assertFalse(t.ready(aim(t,.5f),-1));
            var a=aim(t,.5f);
            assertFalse(t.ready(new Aim(a.yaw(),a.pitch(),1,a.mode()),.5f));
            assertFalse(t.ready(new Aim(a.yaw(),a.pitch(),3,Mode.values()[(a.mode().ordinal()+1)%3]),.5f));
            assertFalse(t.ready(new Aim(a.yaw()+9,a.pitch(),3,a.mode()),.5f));
            assertEquals(1,TARGETS.stream().filter(k->k.ready(a,.5f)).count());
        }
    }

    @Test void interruptedOrSwitchedExposuresMustStartOver() {
        var e=new Exposure();
        for (int i=0;i<32;i+=4) assertNull(e.sample(i,Target.NORMAL));
        assertNull(e.sample(32,null));
        assertNull(e.sample(36,Target.NORMAL));
        assertNull(e.sample(40,Target.EXPERT));
        assertEquals(0,e.elapsed(40));
        assertNull(e.sample(80,Target.EXPERT));
        assertEquals(0,e.elapsed(80));
        for (int i=84;i<112;i+=4) assertNull(e.sample(i,Target.EXPERT));
        assertEquals(Target.EXPERT,e.sample(112,Target.EXPERT));
        assertEquals(0,e.elapsed(112));
        e.stop();
        assertNull(e.sample(116,Target.EXPERT));
    }

    @Test void driveAndArchivePacketsHaveBoundedPayloadsAndRoundTrip() {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var a=aim(Target.SEAM,.35f);
            var point=new HubObservatoryNetwork.Point(a,true);
            point.encode(b);
            assertEquals(point,HubObservatoryNetwork.Point.decode(b));
            b.clear();
            point.encode(b);
            b.writeByte(0);
            assertThrows(DecoderException.class,()->HubObservatoryNetwork.Point.decode(b));
            var shots=TARGETS.stream().map(t->new Shot(t,"Observer",1,.2f,aim(t,.2f))).toList();
            var view=new HubObservatoryNetwork.View(7,a,shots,20);
            b.clear();
            view.encode(b);
            assertTrue(b.readableBytes()<300);
            assertEquals(view,HubObservatoryNetwork.View.decode(b));
            b.clear();
            view.encode(b);
            b.setByte(0,10);
            assertThrows(DecoderException.class,()->HubObservatoryNetwork.View.decode(b));
            b.clear();
            view.encode(b);
            b.writeByte(1);
            assertThrows(DecoderException.class,()->HubObservatoryNetwork.View.decode(b));
        } finally { b.release(); }
    }

    @Test void firstObserverAndCaptureSurviveAWorldSaveAndCorruptionIsIsolated() {
        var data=new HubObservatoryData();
        for (var t:TARGETS) {
            assertTrue(data.add(new Shot(t,"First",101,.4f,aim(t,.4f))));
            assertFalse(data.add(new Shot(t,"Second",102,.5f,aim(t,.5f))));
        }
        assertTrue(data.isDirty());
        var saved=data.save(new CompoundTag());
        assertEquals(data.shots(),HubObservatoryData.load(saved).shots());
        assertEquals("First",data.shots().get(0).observer());
        assertEquals(5,data.shots().size());
        saved.getCompound("TWIN").putFloat("Yaw",Float.NaN);
        assertEquals(4,HubObservatoryData.load(saved).shots().size());
        assertTrue(HubObservatoryData.load(new CompoundTag()).shots().isEmpty());
    }
}
