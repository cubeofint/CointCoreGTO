package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubObservatory;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static java.lang.Math.*;

/** Alt-az mount, folded optics, focus carriage and the operator's console. No world edits. */
abstract class ClientHubTelescope extends ClientHubTransitMesh {
    private double axisCos=1,axisSin;

    @Override void v(double x,double y,double z,int color) {
        if (axisSin==0) super.v(x,y,z,color);
        else super.v(x,y*axisCos+z*axisSin,z*axisCos-y*axisSin,color);
    }

    void telescope(double t,double yaw,double pitch,double focus,HubObservatory.Mode mode) {
        if (!near(X,116,Z-2,12,100)) return;
        int hot=switch (mode) { case HEAT -> GOLD; case RADIO -> 0xb88aff; default -> CYAN; };
        frame(X,DECK,DESK,0,1);
        box(0,.15,0,5,.3,1.35,DARK);
        for (int i=-1;i<=1;i+=2) {
            box(i*1.72,.59,0,.53,.9,.72,STEEL);
            box(i*1.72,.59,-.37,.17,.75,.03,hot);
            box(i*2.35,1.9,.05,.17,1.9,.2,FRAME);
            box(i*2.35,2.7,-.066,.08,.28,.04,hot);
            strip(i*2.38,.032,.6,i*2.38,.032,4.8,.022,0x9667deff);
        }
        box(0,1,0,4.88,.22,1.14,FRAME);
        box(0,1.12,-.38,4.56,.055,.16,hot);
        frame(X,DECK,Z,0,1);
        band(0,.04,0,4.15,.09,64,hot);
        band(0,.03,0,3.8,1.65,64,FRAME);
        for (int i=0;i<32;i++) {
            double a=TAU*i/32;
            frame(X,DECK,Z,a,1);
            box(0,.105,3.24,.57,.17,1.17,i%4==0?SILVER:STEEL);
            box(0,.21,3.5,.28,.04,.16,i%4==0?hot:DARK);
            if (i%4==0) strip(0,.1,2.95,0,2.9,1.3,.19,FRAME);
        }
        double az=PI-toRadians(yaw);
        frame(X,DECK,Z,az,1);
        box(0,1.42,0,3.15,2.84,3.15,DARK);
        for (int i=0;i<4;i++) {
            box(0,1.9+i*.31,0,3.6,.14,3.6,i==2?hot:STEEL);
        }
        box(0,3.1,0,5.25,.48,2.85,FRAME);
        for (int i=-1;i<=1;i+=2) {
            double a=i*2.23;
            box(a,5.26,0,.81,4.45,1.45,SILVER);
            box(a,5.33,0,.94,3.63,.88,STEEL);
            box(a+i*.48,5.4,0,.07,2.36,.27,hot);
            box(a,7,0,1.48,1.94,1.94,DARK);
            box(a+i*.76,7,0,.15,1.46,1.46,STEEL);
            box(a+i*.85,7,0,.09,1.23,1.23,hot);
            box(a+i*.91,7,0,.09,.93,.93,FRAME);
            for (int j=-1;j<=1;j+=2) strip(a,3.1,j*1.44,a,6.83,j*.65,.12,FRAME);
        }
        frame(X,PIVOT,Z,az,1);
        axisSin=sin(toRadians(pitch)); axisCos=cos(toRadians(pitch));
        try {
            double front=4.26+focus*.135;
            tube(-3.1,-2.52,1.31,0,DARK);
            tube(-2.51,-2.4,1.47,1.15,hot);
            tube(-2.4,1.66,1.58,0,SILVER);
            tube(-1.6,1.4,1.61,1.46,FRAME);
            for (int j=0;j<4;j++) tube(-2.3+j*.24,-2.17+j*.24,1.69,1.5,STEEL);
            tube(1.55,front,1.21,0,DARK);
            tube(1.47,1.76,1.68,1.16,STEEL);
            tube(1.77,1.83,1.5,1.14,hot);
            for (int j=0;j<8;j++) {
                double a=TAU*j/8,x=cos(a),y=sin(a);
                strip(x*1.57,y*1.57,1.76,x*1.6,y*1.6,front-.32,.08,SILVER);
                strip(x*1.59,y*1.59,front-.35,x*1.82,y*1.82,front,.09,FRAME);
                strip(x*1.3,y*1.3,1.76,x*1.3,y*1.3,front-.29,.028,hot);
                if (j%2!=0) {
                    strip(x*1.66,y*1.66,-2.4,x*1.66,y*1.66,1.46,.11,ICE);
                    strip(x*1.8,y*1.8,-1.3,x*1.8,y*1.8,1.41,.039,hot);
                }
            }
            tube(front-.39,front+.23,1.84,1.46,FRAME);
            tube(front+.23,front+.35,1.87,1.39,SILVER);
            tube(front+.36,front+.4,1.63,1.49,hot);
            tube(front+.36,front+.49,1.46,1.31,DARK);
            tube(front+.21,front+.26,1.4,0,0x16416a);
            for (int i=0;i<8;i++) {
                double r=1.28-i*.152;
                tube(front+.27,front+.28,r,r-.027,i%3==0?hot:SEA);
            }
            for (int i=0;i<3;i++) {
                double a=TAU*i/3+t*.12;
                strip(0,0,front+.78,1.41*cos(a),1.41*sin(a),front+.45,.036,STEEL);
            }
            tube(front+.54,front+.87,.33,0,DARK);
            tube(front+.87,front+.92,.19,0,hot);
        } finally { axisSin=0; axisCos=1; }
    }

    private void tube(double a,double b,double r,double inner,int color) {
        for (int i=0;i<24;i++) {
            double d=i*TAU/24,f=d+TAU/24;
            double x=cos(d),y=sin(d),u=cos(f),w=sin(f);
            int side=shade(color,(int)(188+62*y));
            v(x*r,y*r,a,side); v(u*r,w*r,a,side); v(u*r,w*r,b,side); v(x*r,y*r,b,side);
            if (inner>0) {
                int dark=shade(color,105);
                v(x*inner,y*inner,b,dark); v(u*inner,w*inner,b,dark);
                v(u*inner,w*inner,a,dark); v(x*inner,y*inner,a,dark);
            }
            for (int j=0;j<2;j++) {
                double z=j==0?a:b;
                int tint=j==0?shade(color,163):color;
                v(x*r,y*r,z,tint); v(u*r,w*r,z,tint);
                v(u*inner,w*inner,z,tint); v(x*inner,y*inner,z,tint);
            }
        }
    }
}
