package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static Crazer.cubeofinterest.cointcoregto.HubEchoClock.next;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubScopeTest {
    @Test void countdownAndTrackingAreDifferentFromExposure() {
        for (var t:TARGETS) {
            var s=new ClientHubScope();
            s.connected=true;
            long time=t.echo==null?100:next(0,t.echo).start();
            s.update(time-1,t.stage);
            s.select(t);
            s.mode(t.mode);
            if (t.echo!=null) assertFalse(s.begin());
            for (int i=0;i<80;i++) {
                s.update(time+i,t.stage);
                s.follow();
                assertSame(t,s.centered());
                assertEquals(211,s.plate().px(t.bearing(s.phase(t))),.01);
                assertEquals(159.5,s.plate().py(t.bearing(s.phase(t))),.01);
            }
            assertFalse(s.exposing);
            assertTrue(s.begin());
            var lens=s.lens;
            s.pan(15,0);
            assertFalse(s.exposing);
            assertFalse(s.following);
            s.shots=List.of(new Shot(t,"Test",1,s.phase(t),lens));
            s.archive=true;
            assertEquals(lens,s.plate().aim());
            assertFalse(s.begin());
            s.archive=false;
            s.select(t);
            assertFalse(s.begin());
        }
    }

    @Test void scrollAndDragStayOnTextureAndViewWrapsAtSouth() {
        var s=new ClientHubScope();
        for (int z=1;z<=5;z++) for (int i=-1;i<=1;i+=2) {
            s.point(181*i,150*i,z);
            var p=s.plate();
            assertTrue(p.top()>=0 && p.top()+p.height()<=2048);
            assertEquals(-179*i,s.lens.yaw());
        }
        s.flights[0]=new Bearing(73,25);
        s.freight=0;
        s.follow();
        assertEquals(73,s.lens.yaw());
        s.flights[0]=null;
        s.follow();
        assertEquals(-1,s.freight);
    }

    @Test void decodeRequiresAllFivePlatesAndTheRecordedRhythm() {
        var s=new ClientHubScope();
        s.archive=true;
        assertFalse(s.key(ClientHubScope.CIPHER));
        s.shots=TARGETS.stream().map(t->new Shot(t,"Test",10,0,
                new Aim(t.origin.yaw(),t.origin.pitch(),3,t.mode))).toList();
        assertTrue(s.key(s.hit(240,20)));
        for (int i=0;i<4;i++) assertTrue(s.key(s.hit(100,245)));
        assertFalse(s.decoded());
        assertFalse(s.key(ClientHubScope.HOLD));
        assertTrue(s.key(s.hit(400,245)));
        for (int i=0;i<3;i++) assertTrue(s.key(s.hit(100,245)));
        assertTrue(s.key(s.hit(250,245)));
        assertTrue(s.decoded());
        assertTrue(s.key(ClientHubScope.CIPHER));
        assertFalse(s.cipher);
    }

    @Test void telescopeClearsTheDeckAndThePanoramicWindow() {
        var mount=new ClientHubTelescope() {
            int count;
            @Override void vertex(float x,float y,float z,int color) {
                count++;
                assertTrue(y>=DECK && y<128);
                assertTrue(z<249);
                assertTrue(x>-10 && x<11);
            }
            @Override boolean visible(double x,double y,double z,double s) { return true; }
            @Override void sign(double x,double y,double z,int a,int b) { fail(); }
        };
        mount.eyeY=DECK+2; mount.eyeZ=231;
        for (int a=-180;a<180;a+=30) for (int p=-80;p<=80;p+=20)
            mount.telescope(2,a,p,5,Mode.SPECTRUM);
        assertTrue(mount.count>1000);
    }
}
