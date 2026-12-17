package Crazer.cubeofinterest.cointcoregto.client;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;
import static Crazer.cubeofinterest.cointcoregto.HubStationSystems.*;
import static java.lang.Math.*;

/** The track follows the open annulus between the trees and the outer habitat's roof. */
abstract class ClientHubTransitArt extends ClientHubTraffic {
    // Account for vanilla vehicle interpolation and network latency inside the passenger's own car.
    double riderAngle=Double.NaN;
    boolean parked;

    final void scene(long ticks,float partial,double px,double py,double pz,ClientHubCircuits.Frame power) {
        int stage=power.circuits();
        boolean running=rail(stage);
        boolean lights=running && power.power(4,RADIUS)>.35;
        double seconds=(floorMod(ticks,20*3600)+partial)/20;
        // If power arrives between stops, keep the parked cars in place until the first
        // boarding window on the shared timetable. Never displace an existing passenger.
        double phase=floorMod(ticks,PERIOD)+partial;
        parked=parked(parked,running,ticks) && Double.isNaN(riderAngle);
        if (parked) phase=0;
        track(seconds,lights);
        for (int i=0;i<COUNT;i++) {
            double at=i*STEP;
            if (near(x(at),116,z(at),8,148)) {
                frame(x(at),DECK,z(at),at,1);
                platform(seconds,lights);
                if (hypot(eyeX-x(at),eyeZ-z(at))<24) sign(x(at),DECK+3.45,z(at),i,running?waitTicks(ticks):-1);
            }
            double a=at+progress(phase)*STEP;
            if (running && cos(a-riderAngle)>cos(STEP*.45)) a=riderAngle;
            if (near(x(a),FLOOR+1,z(a),8,190)) {
                frame(x(a),FLOOR,z(a),a,1);
                double door=doorOpening(phase);
                capsule(seconds,door,hypot(eyeX-x(a),eyeZ-z(a))<65,lights);
            }
        }
        drones(seconds,px,py,pz,stage>=DRONES,power.blackout()<.6);
        shipping(seconds,stage,power.launch());
    }

    private void track(double t,boolean lights) {
        final int parts=256;
        frame(.5,FLOOR,.5,0,1);
        for (int i=0;i<parts;i++) {
            double a=i*TAU/parts,b=(i+1)*TAU/parts;
            if (!near(x(a),FLOOR-1,z(a),7,172)) continue;
            double u=sin(a),v=cos(a),p=sin(b),q=cos(b);
            strip(u*RADIUS,-.92,v*RADIUS,p*RADIUS,-.92,q*RADIUS,.49,FRAME);
            strip(u*RADIUS,-.46,v*RADIUS,p*RADIUS,-.46,q*RADIUS,.18,SILVER);
            for (int side=-1;side<=1;side+=2) {
                double r=RADIUS+.5*side;
                strip(u*r,-.97,v*r,p*r,-.97,q*r,.058,!lights?STEEL:((i+256-(int)(t*3))&15)<2?WHITE:MINT);
            }
            strip(u*(RADIUS-1),-.74,v*(RADIUS-1),u*(RADIUS+1),-.74,v*(RADIUS+1),.14,STEEL);
            if ((i&3)==0) {
                strip(u*RADIUS,-1.62,v*RADIUS,p*RADIUS,-1.62,q*RADIUS,.22,DARK);
                strip(u*RADIUS,-1.86,v*RADIUS,p*RADIUS,-1.86,q*RADIUS,.028,lights?CYAN:DARK);
            }
        }
    }

    private void platform(double t,boolean lights) {
        band(0,.026,0,2.4,.35,64,DARK);
        band(0,.037,0,2.34,.10,64,lights?MINT:STEEL);
        band(0,.038,0,2.02,.04,64,SILVER);
        double pulse=t-floor(t);
        if (lights) band(0,.042,0,.7+pulse*1.25,.04,48,0x6454fbbb);
        for (int s=-1;s<=1;s+=2) {
            double x=s*4.65;
            box(x,3.54,0,.62,7.1,1.08,FRAME);
            for (int i=0;i<3;i++) {
                box(x,1.4+i*2,0,.82,1.84,1.25,SILVER);
                for (int j=-1;j<=1;j+=2) {
                    box(x,1.4+i*2,.64*j,.54,1.85,.08,DARK);
                    box(x,1.4+i*2,.7*j,.14,1.62,.04,lights?MINT:FRAME);
                }
            }
            box(x,.45,0,1.25,.9,1.62,STEEL);
            box(x,.99,0,1.12,.14,1.48,DARK);
            for (int j=-1;j<=1;j+=2) {
                box(x+s*.43,3.98,j*.49,.14,5.69,.13,FRAME);
                box(x+s*.33,3.98,j*.7,.09,5.69,.10,STEEL);
                for (int k=0;k<4;k++) box(x,.22+k*.162,j*.833,.83,.069,.08,DARK);
            }
            box(x,7.36,0,1.56,.64,2.55,STEEL);
            strip(x,5.6,0,s*2.7,7.85,0,.21,SILVER);
            for (int j=-1;j<=1;j+=2) {
                box(x,7.4,j*1.29,1.32,.16,.05,lights?GOLD:STEEL);
                box(s*2.72,.10,j*1.52,.62,.18,.62,STEEL);
                if (!lights) continue;
                box(s*2.72,.21,j*1.52,.38,.07,.38,CYAN);
                strip(s*2.72,.24,j*1.52,s*2.72,7.95,j*1.52,.025,0x6844eebb);
                double y=.28+((t*2.7)%7.5);
                box(s*2.72,y,j*1.52,.075,.36,.075,MINT);
            }
        }
    }

    static double doorOpening(double phase) {
        return opening(phase);
    }

    // Both sides are visible in the transit pass. A closed transparent cuboid would
    // tint each pixel twice, with a bright edge wherever the two panes overlap.
    void window(double x,double y,double z,double width,double height,boolean end,int color) {
        double u=end?0:width*.5,v=end?width*.5:0;
        v(x-u,y-height*.5,z-v,color); v(x+u,y-height*.5,z+v,color);
        v(x+u,y+height*.5,z+v,color); v(x-u,y+height*.5,z-v,color);
    }

    final void doorLeaf(int s,int j,double door,boolean lights) {
        // Measure from the meeting line. At rest the two gaskets touch at x=0,
        // and the glazing runs behind both the stile and the jamb at |x|=1.28.
        double edge=door*1.32;
        window(s*(edge+.68),1.86,j*1.884,1.24,2.08,false,0x5446bfd5);
        box(s*(edge+.68),.46,j*1.884,1.24,.84,.042,FRAME);
        box(s*(edge+.68),.79,j*1.884,1.19,.06,.058,lights?MINT:SEA);
        box(s*(edge+.064),1.47,j*1.884,.08,2.87,.084,!lights?STEEL:door>.5?MINT:ICE);
        box(s*(edge+.012),1.47,j*1.884,.024,2.88,.098,DARK);
    }

    private void capsule(double t,double door,boolean detail,boolean lights) {
        box(0,-.28,0,9.7,.32,3.54,FRAME);
        box(0,-.09,0,10.15,.18,3.64,SILVER);
        box(0,3.16,0,9.9,.26,3.68,ICE);
        box(0,3.4,0,8.36,.22,3.24,FRAME);
        for (int s=-1;s<=1;s+=2) {
            box(s*3.86,-.48,0,2.04,.42,2.36,DARK);
            window(s*4.82,1.54,0,3.48,3,true,0x494ed8ed);
            box(s*4.96,.28,0,.48,.64,3.58,STEEL);
            box(s*4.99,2.97,0,.28,.32,3.55,DARK);
            box(s*5.15,2.94,0,.08,.105,2.62,lights?(s==1?CYAN:RED):DARK);
            box(s*5.13,.14,0,.51,.51,2.19,FRAME);
            box(s*5.37,.1,0,.12,.19,1.79,SEA);
            box(s*5.42,.09,0,.08,.057,1.22,lights?MINT:STEEL);
            box(0,.027,s*1.77,2.62,.054,.33,STEEL);
            box(0,2.93,s*1.81,9.6,.24,.13,SEA);
            box(0,3.06,s*1.88,9.52,.065,.09,lights?CYAN:STEEL);
            for (int j=-1;j<=1;j+=2) {
                box(s*4.77,1.57,j*1.71,.26,3.06,.22,ICE);
                box(s*5.22,.39,j*1.18,.08,.17,.72,lights?(s==1?WHITE:RED):DARK);
                box(s*3.04,.22,j*1.75,3.48,.52,.20,FRAME);
                box(s*3.04,.25,j*1.75,3.38,.09,.22,lights?MINT:STEEL);
                window(s*3.05,1.67,j*1.75,3.37,2.41,false,0x343dc9ff);
                box(s*1.35,1.64,j*1.76,.14,2.52,.19,STEEL);
                doorLeaf(s,j,door,lights);
                if (detail) {
                    strip(s*5.19,.47,j*1.52,s*4.74,2.87,j*1.52,.083,STEEL);
                    strip(s*5.27,.52,j*1.55,s*4.83,2.89,j*1.55,.026,lights?CYAN:STEEL);
                    box(s*4.77,2.82,j*1.7,.54,.61,.41,SILVER);
                    box(s*4.78,.53,j*1.7,.56,.63,.44,ICE);
                    box(s*4.77,1.65,j*1.85,.061,1.7,.083,STEEL);
                    box(s*1.27,1.59,j*1.73,.06,2.46,.10,SILVER);
                    box(s*3,.02,j*1.86,3.21,.17,.13,STEEL);
                    box(s*.62,2.91,j*1.92,1.15,.075,.08,lights?(door>.5?MINT:GOLD):STEEL);
                    for (int k=0;k<4;k++) {
                        box(s*(1.9+k*.77),-.22,j*1.77,.67,.23,.17,STEEL);
                        box(s*(1.9+k*.77),-.21,j*1.87,.38,.085,.044,DARK);
                    }
                    box(s*3.01,.29,j*1.27,2.42,.56,.63,STEEL);
                    box(s*3.01,.625,j*1.27,2.50,.12,.67,SEA);
                    box(s*3.01,.97,j*1.57,2.48,.59,.14,FRAME);
                    box(s*3.01,1.26,j*1.57,2.5,.04,.16,lights?CYAN:STEEL);
                    for(int i=-1;i<=1;i++) {
                        double column=s*(3.01+i*.81);
                        box(column,.975,j*1.477,.755,.49,.06,SEA);
                        box(column,.62,j*.92,.714,.086,.055,FRAME);
                        box(column,2.64,j*1.08,.038,.49,.038,SILVER);
                        box(column,2.36,j*1.08,.29,.066,.059,lights?GOLD:STEEL);
                        for(int edge=-1;edge<=1;edge+=2)
                            box(column+.133*edge,2.27,j*1.08,.035,.16,.042,SILVER);
                        box(column,2.182,j*1.08,.295,.042,.044,FRAME);
                    }
                    box(s*3.12,3,j*1.18,2.84,.08,.10,lights?WHITE:STEEL);
                    for (int k=0;k<6;k++) box(s*(2.08+k*.34),3.51,j*1.12,.19,.1,.79,STEEL);
                }
            }
            if (lights) glow(s*5.25,.38,0,.52,s==1?CYAN:RED);
        }
        if (!detail) return;
        for (int k=-4;k<=4;k++) {
            box(k,.008,0,.96,.012,1.9,FRAME);
            box(k,3.02,0,.96,.044,1.75,STEEL);
        }
        for (int s=-1;s<=1;s+=2)
            box(0,.025,s*.84,9,.014,.05,!lights?STEEL:sin(t*4)>0&&door>.5?GOLD:MINT);
    }
}
