package Crazer.cubeofinterest.cointcoregto.client;

import java.util.ArrayList;
import java.util.Comparator;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubTransitArt.doorOpening;
import static org.junit.jupiter.api.Assertions.*;

class ClientHubDoorTest {
    private record Span(double left,double right) {}

    private static final class Door extends ClientHubTransitArt {
        final ArrayList<Span> spans=new ArrayList<>();
        @Override void box(double x,double y,double z,double w,double h,double d,int color) {
            if (y-h/2<=height && y+h/2>=height) spans.add(new Span(x-w/2,x+w/2));
        }
        double height;
        @Override void window(double x,double y,double z,double w,double h,boolean end,int color) {
            box(x,y,z,w,h,0,color);
        }
        @Override void vertex(float x,float y,float z,int argb) {}
        @Override boolean visible(double x,double y,double z,double size) { return true; }
        @Override void sign(double x,double y,double z,int stop,int wait) {}
    }

    @Test void sealedFromOneJambToTheOtherOnBothSides() {
        for (int face:new int[]{-1,1}) for(double y:new double[]{.08,.48,.84,1.55,2.81}) {
            var door=new Door();
            door.height=y;
            for (int s:new int[]{-1,1}) door.doorLeaf(s,face,doorOpening(DWELL),true);
            door.spans.sort(Comparator.comparingDouble(Span::left));
            double covered=-1.28;
            for (var span:door.spans) {
                assertTrue(span.left()<=covered+1e-8,"Gap before "+span);
                covered=Math.max(covered,span.right());
            }
            assertTrue(covered>=1.28);
        }
    }

    @Test void sealsBeforeDepartureAndStaysClosedInTransit() {
        assertEquals(1,doorOpening(CLOSE));
        assertEquals(.5,doorOpening((CLOSE+DWELL)/2.0));
        for (int phase=DWELL;phase<=PERIOD;phase++) assertEquals(0,doorOpening(phase));
    }
}
