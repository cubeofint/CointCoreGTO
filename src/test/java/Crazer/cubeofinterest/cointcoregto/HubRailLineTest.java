package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

class HubRailLineTest {
    @Test void boardOnlyOnDeckAtTheEightMarkedStops() {
        assertEquals(COUNT,NAMES.size());
        for (int i=0;i<COUNT;i++) {
            double x=X(i)+.5,z=Z(i)+.5;
            assertEquals(i,pad(x,DECK,z));
            assertEquals(i,pad(x+2,DECK,z));
            assertEquals(-1,pad(x+3,DECK,z));
            assertEquals(-1,pad(x,FLOOR,z));
            assertEquals(-1,pad(x,DECK-1,z));
        }
        assertEquals(-1,pad(.5,DECK,136.5));
        assertThrows(IllegalArgumentException.class,()->plan(4,4,0));
        assertThrows(IllegalArgumentException.class,()->plan(-1,4,0));
        assertThrows(IllegalArgumentException.class,()->plan(0,8,0));
    }

    @Test void boardingCutoffAndAllConnectionsIncludingMidnightAndWrap() {
        long base=PERIOD*1_000_000_000L;
        assertEquals(0,waitTicks(base+CLOSE-1));
        assertEquals(PERIOD-CLOSE,waitTicks(base+CLOSE));
        assertEquals(1,waitTicks(base+PERIOD-1));
        for (int i=0;i<COUNT;i++) for (int j=0;j<COUNT;j++) if (i!=j) {
            for (int phase=0;phase<PERIOD;phase++) {
                long t=base+phase;
                var trip=plan(i,j,t);
                assertEquals(t+waitTicks(t),trip.board());
                assertEquals(i,trip.stop(t));
                assertEquals(i*STEP,trip.angle(trip.board()),1e-8);
                assertEquals(0,trip.arrival()%PERIOD);
                assertEquals(j,trip.stop(trip.arrival()));
                assertEquals(j*STEP,trip.angle(trip.arrival()),1e-8);
                assertEquals(floorMod(j-1,COUNT),trip.stop(trip.arrival()-1));
                assertEquals((phase<CLOSE?base:base+PERIOD)+floorMod(j-i,COUNT)*PERIOD,trip.arrival());
            }
        }
    }

    @Test void passengerAndVisibleTrainFollowSameContinuousPath() {
        var trip=plan(7,6,0);
        double prev=trip.angle(0);
        for (long tick=1;tick<=trip.arrival();tick++) {
            double a=trip.angle(tick);
            double distance=hypot(x(a)-x(prev),z(a)-z(prev));
            assertTrue(distance<1);
            if (tick%PERIOD>0 && tick%PERIOD<=DWELL) assertEquals(0,distance,1e-9);
            assertEquals(RADIUS,hypot(x(a)-.5,z(a)-.5),1e-8);
            assertEquals(0,sin((a/STEP-progress(tick%PERIOD))*PI),1e-8);
            prev=a;
        }
    }

    @Test void passengersJoiningFromTheNextStopShareTheCarAndHaveRoom() {
        var trip=plan(7,3,100);
        assertEquals(trip.car(),plan(0,5,PERIOD+1).car());
        assertNotEquals(trip.car(),trip.nextCar().car());
        assertEquals(PERIOD,trip.nextCar().board());
        for (long t=0;t<trip.arrival();t+=5) {
            double a=trip.angle(t);
            for (int i=0;i<PLACES;i++) {
                assertTrue(abs(hypot(seatX(a,i)-.5,seatZ(a,i)-.5)-RADIUS)<1);
                for (int j=0;j<i;j++)
                    assertTrue(hypot(seatX(a,i)-seatX(a,j),seatZ(a,i)-seatZ(a,j))>.8);
            }
        }
    }
}
