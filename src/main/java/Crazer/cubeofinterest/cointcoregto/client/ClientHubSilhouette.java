package Crazer.cubeofinterest.cointcoregto.client;

import java.util.ArrayList;
import java.util.Arrays;

import static java.lang.Math.*;

/** Local geometry for the shuttle approach and the distant, fractured reflection of Horizon. */
final class ClientHubSilhouette extends ClientHubTransitMesh {
    enum Shape { HORIZON, ECHO, SEAM }
    interface Plot {
        void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color);
    }
    interface DepthPlot extends Plot {
        void hullVertex(float x,float y,float z,int color);
    }
    private static final int PANEL=0x102e5d, BRACE=0x607a97, EDGE=0xd5e2e8, HOT=0xff9951;
    private static final class Face {
        final float[] xyz=new float[12], view=new float[8];
        int color,circuit;
    }
    private final ArrayList<Face> faces=new ArrayList<>();
    private final long[] order;
    private int vertex,circuit;
    private Face face;

    ClientHubSilhouette(Shape shape) {
        if (shape==Shape.SEAM) ship();
        else station(shape==Shape.ECHO);
        order=new long[faces.size()];
    }

    @Override boolean visible(double x,double y,double z,double size) { return true; }
    @Override void sign(double x,double y,double z,int stop,int wait) {}
    @Override void vertex(float x,float y,float z,int argb) {
        if (vertex==0) {
            face=new Face();
            faces.add(face);
            face.color=argb;
            face.circuit=circuit;
        }
        face.xyz[vertex++]=x;
        face.xyz[vertex++]=y;
        face.xyz[vertex++]=z;
        if (vertex==12) vertex=0;
    }

    private void station(boolean damaged) {
        // Offset sections expose the ribs and the broken rim of the second station.
        for (int i=0;i<80;i++) {
            double a=TAU*i/80;
            if (damaged && (i>=5 && i<=14 || i>=43 && i<=47 || i>=60 && i<=62)) {
                if (i%2==0) {
                    frame(sin(a)*109,cos(i)*8,cos(a)*109,a+i,1);
                    box(0,0,0,1.8,2.1,5,STEEL);
                    box(3,-2,3,.8,.9,1.4,HOT);
                }
                continue;
            }
            double offset=damaged && i>47 && i<60 ? 8:0;
            frame(sin(a)*(95+offset),-offset*.68,cos(a)*(95+offset),a,1);
            box(0,0,0,8.05,9,13,damaged?FRAME:STEEL);
            box(0,4.9,0,7.88,1.8,15,damaged?STEEL:EDGE);
            box(0,-4.8,0,7.88,1.6,14,BRACE);
            box(0,5.91,-2.8,7.7,.26,2.1,FRAME);
            box(0,5.92,4,7.6,.25,.85,damaged?DARK:BRACE);
            if ((i&1)==0) box(0,6.2,-2.8,3.8,.56,1.45,STEEL);
            box(0,-2.1,6.7,7.66,.35,.4,i%5==1?HOT:BRACE);
            if (i%2==0) box(3.83,-.2,6.95,.41,8,.52,BRACE);
            box(0,1.2,6.65,7.8,3.7,.58,DARK);
            circuit=7;
            box(0,1.5,7.01,6.75,.71,.18,damaged?HOT:i%4==0?GOLD:CYAN);
            circuit=0;
            if (i%5==0) {
                box(0,1.6,0,1.9,10,16,FRAME);
                box(0,7.6,0,.8,4,.8,EDGE);
                box(0,9.7,0,1.25,1.25,1.25,damaged?GOLD:RED);
            }
            if (i%10==0) {
                box(0,.1,-48,8.8,4.5,84,STEEL);
                box(0,2.7,-48,8,.95,84,EDGE);
                circuit=3;
                for (int s:new int[]{-1,1}) box(s*3.1,3.3,-48,.56,.45,82,damaged?HOT:CYAN);
                circuit=0;
                if (!damaged) {
                    for (int j=0;j<5;j++) box(0,3.39,-14-j*11,2.55,.19,7.8,BRACE);
                }
                box(0,1,1,14,13,19,DARK);
                box(0,7.7,1,17,1.8,20,EDGE);
                box(0,1,11,11,8,2,STEEL);
                box(0,1,12.1,9,7,.4,FRAME);
                for (int s:new int[]{-1,1}) {
                    box(s*5,1,12,1,9,2,EDGE);
                    box(s*3.9,1,12.4,.46,6,.45,damaged?RED:ICE);
                }
                box(0,4.3,12.5,7,.42,.3,damaged?RED:CYAN);
                box(0,.8,12.45,.28,6,.32,DARK);
                if (i==0 && !damaged) port();
            }
        }
        for (int k=0;k<4;k++) {
            if (damaged && k==1) continue;
            double a=TAU*(k+.37)/4;
            frame(0,0,0,a,1);
            box(0,-1,116,1,1.4,29,BRACE);
            for (int j=0;j<4;j++) {
                double d=107+j*6.2;
                box(0,0,d,33,.8,5.6,PANEL);
                for (int s=-2;s<=2;s++) box(7*s,.47,d,.53,.2,5.6,SEA);
                box(0,.4,d-2.8,33,.23,.33,SILVER);
            }
        }
        for (int i=0;i<24;i++) {
            double a=TAU*i/24;
            frame(0,0,0,a,1);
            box(0,-2,15,4.7,13,6,STEEL);
            box(0,5,14,5,1.6,10,damaged?FRAME:EDGE);
            box(0,-10,12,4,3.5,5,FRAME);
            circuit=9;
            box(0,1,18.1,4.1,.85,.7,damaged?HOT:CYAN);
            circuit=0;
            if (i%3==0) {
                box(0,-15,10,1,8+i%7,1,SILVER);
                box(0,-14,8,.6,11+i%11,.6,STEEL);
            }
        }
        frame(0,0,0,0,1);
        box(0,0,0,24,10,24,FRAME);
        if (!damaged) for (int i=0;i<9;i++) {
            circuit=i+1;
            box(0,6+i*2.35,0,14+i%3,2.45,14+i%3,i%2==0?BRACE:ICE);
            box(0,6+i*2.35,0,18,.48,18,i%3==0?GOLD:CYAN);
        }
        circuit=0;
    }

    /** Arrival lock, viewed at short range during the last two seconds of the approach. */
    private void port() {
        for (int s:new int[]{-1,1}) {
            box(6.6*s,.6,11.6,1.35,7,.8,FRAME);
            box(5.2*s,1,13,.4,8,.5,DARK);
            box(4.5*s,1,13,.4,7.8,.5,BRACE);
            box(3.7*s,1,12.77,.28,6,.4,SEA);
            box(2*s,1,12.45,3.3,5.6,.26,STEEL);
            box(2*s,1,12.65,2.97,5.3,.24,FRAME);
            for (int j=-1;j<=1;j++) {
                box(2*s,1+j*1.72,12.8,2.71,1.51,.1,BRACE);
                box(2*s,1+j*1.72,12.86,2.5,1.32,.1,STEEL);
                box(4.9*s,1+j*2.7,13.43,1.3,1,.65,FRAME);
                box(4.9*s,1+j*2.7,13.8,.84,.29,.12,j==1?CYAN:HOT);
                box(6.6*s,1+j*1.45,12.12,.8,.42,.3,DARK);
            }
            box(.4*s,1,13,.36,5.2,.3,DARK);
            box(.36*s,1,13.25,.1,4.7,.2,ICE);
            for (int k=0;k<8;k++)
                strip(s*(.55+k*.43),3.7,13,s*(.75+k*.43),3.99,13,.07,k%2==0?HOT:DARK);
            strip(1.82*s,.99,13.11,2.35*s,1.42,13.11,.064,ICE);
            strip(1.82*s,.99,13.11,2.35*s,.56,13.11,.064,ICE);
        }
        box(0,5.47,12.3,8.35,1.3,1.4,FRAME);
        for (int j=-5;j<=5;j++) box(j*.69,5.47,13.16,.5,.5,.42,j==0?CYAN:BRACE);
    }

    private void ship() {
        frame(0,0,0,0,1);
        box(1,0,0,101,12,18,STEEL);
        box(52,1,0,17,9,14,EDGE);
        box(61,1,0,2,3,13,ICE);
        box(35,8,0,23,5,13,FRAME);
        box(40,11,0,12,1,12,BRACE);
        for (int s:new int[]{-1,1}) {
            box(-18,-1,s*16,52,5,19,FRAME);
            box(-24,-2,s*25,53,9,8,STEEL);
            box(-46,-2,s*25,16,12,10,DARK);
            box(-55,-2,s*25,2,7,5,HOT);
            box(-30,-1,s*29,45,1.2,.7,ICE);
            for (int j=0;j<9;j++) box(-45+j*4,1.2,s*29,2.5,1,.8,j%3==0?HOT:FRAME);
            box(3,0,s*21,14,2,4,BRACE);
            box(34,8,s*6.8,16,.9,.6,ICE);
            for (int i=0;i<6;i++) box(i*9-24,3,s*10,8,11,5,i%3==0?BRACE:DARK);
            box(-3,17,s*20,34,1,31,PANEL);
            for (int i=-2;i<=2;i++) box(i*8,17.7,s*20,.6,.4,31,BRACE);
            box(0,13,s*9,2,8,1,STEEL);
        }
        for (int j=0;j<5;j++) box(-41+j*2,9,0,.54,11+j*4,.57,SILVER);
        box(-33,23,0,1.2,1.2,1.2,RED);
        box(3,-9,0,49,6,9,FRAME);
    }

    // The cockpit is at GUI z=250, the sky at zero. Reciprocal distance is linear across
    // a projected triangle, including the long spokes which cross several different decks.
    static float depth(double range,double distance) {
        double far=1/(range+150), near=1/max(12,range-140);
        return (float)(-240+230*(1/distance-far)/(near-far));
    }

    /** The distant echoes retain painter order because their sky pass has no depth buffer. */
    void draw(Plot plot,float cx,float cy,float radius,double range,double yaw,double pitch,
              int stage,float alpha,boolean echo,double time) {
        if (alpha<=0) return;
        double c=cos(yaw),s=sin(yaw),a=cos(pitch),b=sin(pitch);
        DepthPlot solid=!echo && alpha>=1 && plot instanceof DepthPlot d ? d : null;
        int size=0;
        for (int i=0;i<faces.size();i++) {
            Face f=faces.get(i);
            if (f.circuit>stage && !echo && f.xyz[1]>5) continue;
            double depth=0;
            for (int k=0;k<4;k++) {
                double x=f.xyz[k*3],y=f.xyz[k*3+1],z=f.xyz[k*3+2];
                double u=x*c-z*s, v=x*s+z*c, w=v*a+y*b;
                double distance=max(12,range-w);
                double ratio=radius*.01*range/distance;
                f.view[2*k]=(float)(cx+u*ratio);
                f.view[2*k+1]=(float)(cy+(v*b-y*a)*ratio);
                if (solid!=null) solid.hullVertex(f.view[2*k],f.view[2*k+1],depth(range,distance),
                        0xff000000 | (f.circuit>stage ? FRAME : f.color));
                depth+=w;
            }
            if (solid==null) order[size++]=((long)(depth*2048)<<32)|i;
        }
        Arrays.sort(order,0,size);
        for (int j=0;j<size;j++) {
            Face f=faces.get((int)order[j]);
            float[] p=f.view;
            int color=f.circuit>stage && !echo ? FRAME : f.color;
            float dx=0;
            if (echo) {
                int r=color>>16&255,g=color>>8&255,bl=color&255;
                int value=(2*r+3*g+bl)/6;
                color=r>g*1.35?0xff9358:((value*3/4+19)<<16)|((value*3/4+24)<<8)|min(255,value+47);
                double l=sin((p[1]-cy)/radius*20+time*3);
                if (l>.978) dx=radius*.022f;
            }
            int opacity=(int)(255*min(1,alpha));
            plot.quad(p[0]+dx,p[1],p[2]+dx,p[3],p[4]+dx,p[5],p[6]+dx,p[7],(opacity<<24)|(color&0xffffff));
        }
    }
}
