package Crazer.cubeofinterest.cointcoregto.client;

import static java.lang.Math.*;

/** Civilian traffic never emits a project delivery or modifies the real Zenith manifests. */
abstract class ClientHubTraffic extends ClientHubDrones {
    final void shipping(double seconds) {
        for (int i=0;i<10;i++) {
            double radius=72+41*(i%5);
            double dir=i%2==0?1:-1;
            double a=seconds*TAU*(i%5==0?60:30)/3600*dir+i*2.39;
            double x=.5+sin(a)*radius,z=.5+cos(a)*radius;
            double y=160+sin(a*3)*6+12*(i%3)+(radius>220?12:0);
            double size=i%3==0?1.44:.76;
            if (!near(x,y,z,10*size,300)) continue;
            frame(x,y,z,dir>0?a:a+PI,size);
            shuttle(i%2==0?CYAN:GOLD,i%3==0);
        }
        carrier(seconds%120);
    }

    private void shuttle(int light,boolean cargo) {
        box(0,0,0,6.6,1.08,1.61,FRAME);
        box(2.56,.39,0,2.38,.94,1.54,SILVER);
        box(3.43,.44,0,1.02,.52,1.62,SEA);
        box(3.92,.17,0,.24,.18,1.5,light);
        box(-.4,.74,0,3.8,.46,1.37,ICE);
        if (cargo) for (int i=-1;i<=1;i++) crate(i*1.68,-.93,0,1.58,GOLD);
        for (int s=-1;s<=1;s+=2) {
            strip(1.6,.01,s*.6,-1.7,.32,s*2.54,.27,SILVER);
            box(-1.9,.26,s*2.38,2.66,.61,.66,STEEL);
            box(-3.3,.25,s*2.38,.25,.35,.47,CYAN);
            box(-2.39,.16,s*.93,2.3,.81,.41,ICE);
            box(-2.47,.15,s*1.15,1.77,.16,.08,light);
            strip(-3.28,.25,s*2.38,-9,.25,s*2.38,.072,0x5359dfff);
            glow(-3.48,.25,s*2.38,.67,CYAN);
        }
    }

    // Berth on the north edge of the Normal quay. Hull runs along X, away from the crane on Z+.
    private void carrier(double t) {
        double join=ease((t-21)/5)-ease((t-61)/5);
        if (near(-96,119,-30,18,166)) {
            frame(-96,112,-27,0,1);
            for (int s=-1;s<=1;s+=2) {
                box(s*3,4,0,.96,8,1.27,FRAME);
                box(s*3,4,.68,.23,7.7,.09,GOLD);
                strip(s*3,1,.1,s*3,7,-4,.37,STEEL);
                box(s*3,8.5,-1.7,1.48,1.66,5.08,SILVER);
                box(s*3,9.5,-2,.68,.21,4.2,join>.98?MINT:GOLD);
                box(s*3,8.5,-4-4.8*join,.94,1.03,1+9.6*join,STEEL);
                box(s*3,8.5,-4.43-9.6*join,1.6,2,.66,SEA);
            }
            for (int j=-1;j<=1;j+=2) {
                box(2*j,7.69,-1,1.02,.35,4.22,DARK);
                for (int k=0;k<6;k++) box(3*j,8.52,-.65*k,1.6,1.83,.16,STEEL);
            }
            if (t>=26 && t<61) {
                double f=((t-26)%7)/7;
                double z=-15+16.5*ease(f*2);
                double y=8.87-9.9*ease((f-.52)*2.1);
                for (int j=-1;j<=1;j+=2) strip(j*1.52,9.69,-15,j*1.52,9.69,1.5,.12,MINT);
                box(0,9.94,z,3.3,.37,1.34,SILVER);
                for (int j=-1;j<=1;j+=2) strip(j*.72,9.8,z,j*.72,y+.42,z,.055,STEEL);
                crate(0,y,z,2.25,GOLD);
            }
        }
        if (t>=82) return;
        double approach=1-ease(t/21),leave=ease((t-66)/16);
        double x=-96-147*approach+84*leave,y=129+40*approach+101*leave,z=-44-40*leave;
        if (!near(x,y,z,47,355)) return;
        frame(x,y,z,0,1);
        boolean detail=hypot(eyeX-x,eyeZ-z)<152;
        box(0,0,0,57,6,9,FRAME);
        box(-1,-3.3,0,43,2.27,6.52,DARK);
        box(4,3.4,0,42,1.72,7.8,SILVER);
        box(26,0,0,12,5,7.6,STEEL);
        box(32,.58,0,4,3.36,5.9,ICE);
        box(34,1,0,.16,.43,5.5,CYAN);
        box(20,4.83,0,9,2.42,5.83,FRAME);
        box(22,5.49,0,7.5,1.27,6.05,SEA);
        box(22,6.31,0,8.5,.51,6.46,ICE);
        box(-18,5,0,9,6.45,3.97,STEEL);
        box(-18,8.22,0,10.2,.57,4.45,ICE);
        for (int s=-1;s<=1;s+=2) {
            box(-18,11,s*1.36,.27,6,.29,SILVER);
            box(-18,14,s*1.36,.49,.5,.5,sin(t*4)>0?RED:WHITE);
            box(26,-.64,4.12*s,14,2.6,.88,SILVER);
            box(26,1.4,4.17*s,13,.4,.51,CYAN);
            strip(21,2.05,s*4.45,32,1.82,s*3,.64,ICE);
            box(-16,.6,s*6.6,24,5.3,4.7,STEEL);
            box(-17,3.45,s*6.7,21,.78,4.2,ICE);
            box(-16,.8,s*9,22,.55,.31,GOLD);
            box(-16,-1.38,s*8.75,23,.74,1.05,FRAME);
            box(26,-2.16,s*3.67,11,.33,1.1,DARK);
            box(-18,6.86,s*2.08,8.4,.74,.38,DARK);
            box(-18,6.92,s*2.32,7.98,.2,.17,CYAN);
            if (detail) {
                for (int k=0;k<12;k++) {
                    double m=-26+k*1.83;
                    box(m,-.52,s*9.02,1.58,1.34,.4,FRAME);
                    box(m,-.47,s*9.3,1.26,1.07,.26,STEEL);
                    box(m,-.39,s*9.46,.86,.12,.1,k%3==0?CYAN:DARK);
                    box(m,3.98,s*6.66,1.56,.36,3.82,STEEL);
                    box(m,4.17,s*6.51,.97,.16,3.14,FRAME);
                    box(m,4.26,s*6.33,.16,.1,2.61,SILVER);
                    box(-12+k*2.97,-4.08,s*3.28,.47,.86,.55,STEEL);
                }
                for (int k=0;k<8;k++) {
                    double m=20.56+k*1.5;
                    box(m,-.54,s*4.6,1.32,2.04,.24,STEEL);
                    box(m,-.5,s*4.77,1.16,1.62,.21,FRAME);
                    box(m,-.29,s*4.91,.73,.42,.13,SEA);
                    box(m,-.96,s*4.91,.88,.12,.13,WHITE);
                    box(18.5+k,5.51,s*3.1,.78,.72,.28,DARK);
                    box(18.5+k,5.62,s*3.27,.64,.27,.11,CYAN);
                    box(-21.82+k,5.06,s*2.08,.22,2.38,.55,SILVER);
                }
                for (int k=0;k<4;k++) {
                    double m=-27+k*5.7;
                    strip(m,3.2,s*5.1,m+1.6,5.18,s*3.2,.25,STEEL);
                    box(m,3.84,s*8.72,.24,.18,.28,GOLD);
                    glow(m,3.95,s*8.9,.45,GOLD);
                }
            }
            for (int j=-1;j<=1;j+=2) {
                double h=j*2+.43;
                box(-28,h,s*6.45,7,3.1,3.25,DARK);
                box(-31.59,h,s*6.45,.42,2.2,2.18,SEA);
                box(-31.87,h,s*6.45,.2,1.56,1.56,CYAN);
                glow(-32,h,s*6.45,2.4,CYAN);
                if (approach+leave>.01) strip(-32,h,s*6.45,-33-22*(approach+leave),h,s*6.45,.49,0x7136dcff);
            }
            for (int j=0;j<6;j++) {
                double q=-4+j*4.28;
                box(q,1.58,s*4.88,3.97,2.35,1.47,j%3==0?SEA:ICE);
                box(q,-1.42,s*4.91,3.84,3.16,1.55,j%2==0?STEEL:FRAME);
                if (detail) {
                    box(q,-1.2,s*5.73,3.1,.19,.09,GOLD);
                    box(q,-2.31,s*5.72,3.38,.57,.17,DARK);
                    for (int k=-2;k<=2;k++) box(q+k*.53,-2.31,s*5.85,.25,.31,.16,STEEL);
                    box(q,2.11,s*5.67,3.31,.45,.16,SILVER);
                    for (int edge=-1;edge<=1;edge+=2) {
                        box(q+edge*1.56,-.39,s*5.72,.23,1.34,.44,SILVER);
                        box(q+edge*1.56,-.32,s*5.98,.13,.73,.11,FRAME);
                        box(q+edge*1.03,4.67,s*2.2,.34,.26,3.02,FRAME);
                    }
                    for (int k=-1;k<=1;k++) box(q+k,.93,s*5.63,.66,.28,.09,DARK);
                    box(q,4.37,s*2.16,3.77,.44,2.86,STEEL);
                }
            }
            for (int j=0;j<9;j++) {
                box(-26+j*2.32,2.4,s*9,.32,1.78,.44,FRAME);
                if (detail) box(-25+j*2.32,1.9,s*9.01,.92,.19,.13,WHITE);
            }
        }
        box(0,-5,0,12,1.29,5.8,STEEL);
        box(0,-6,0,9,1.34,4.91,FRAME);
        box(0,-7.35,0,8,1.81,5.92,DARK);
        for (int j=-3;j<=3;j++) box(j,-7,3,.57,.17,.1,MINT);
        double warp=max(0,1-min(t,82-t)/4);
        if (warp>0) {
            for (int i=0;i<72;i++) {
                double a=i*TAU/72,b=(i+1)*TAU/72,r=18+18*(1-warp);
                strip(-26,r*sin(a),r*cos(a),-26,r*sin(b),r*cos(b),warp*.5,CYAN);
                strip(-26,r*sin(a),r*cos(a),-26-26*warp,r*.64*sin(a),r*.64*cos(a),.18*warp,0x744defff);
            }
            glow(-26,0,0,24*warp,CYAN);
        }
    }
}
