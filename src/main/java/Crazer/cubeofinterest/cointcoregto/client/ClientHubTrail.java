package Crazer.cubeofinterest.cointcoregto.client;

import static java.lang.Math.*;

/** Local to the deck, with X/Z at block centres. All elements share a single depth-tested quad batch. */
final class ClientHubTrail {
    interface Vertex {
        void add(float x,float y,float z,int argb);
    }

    private final Vertex out;
    private static final double BASE=.042;
    private final int tint,ice;

    private ClientHubTrail(Vertex out,int rgb) {
        this.out=out;
        tint=rgb;
        ice=rgb==ClientHubRoute.AMBER?0xffefb7:rgb==ClientHubRoute.VIOLET?0xf7deff:0xbeffff;
    }

    static void draw(ClientHubRoute.Path path,int start,int end,int rgb,double time,Vertex out) {
        new ClientHubTrail(out,rgb).draw(path,start,end,time);
    }

    private void draw(ClientHubRoute.Path p,int start,int end,double time) {
        // Anchor animation to distance from the goal, so advancing one cell never resets the pulse.
        double phase=p.at(p.last())+time*1.6;
        double next=phase+ceil((p.at(start)-phase)/2.4)*2.4;
        for (int i=start;i<end;i++) {
            double x=p.x(i),z=p.z(i),a=p.x(i+1),b=p.z(i+1);
            double len=p.at(i+1)-p.at(i),dx=(a-x)/len,dz=(b-z)/len;
            double fade=min(1,(p.at(end)-p.at(i))*.18);
            if (end==p.last()) fade=1;
            double pulse=.5+.5*cos((p.at(i)-phase)*PI/3.6);
            stroke(x,z,a,b,.30,BASE-.003,0x042038,fade*84);
            stroke(x,z,a,b,.56,BASE,tint,fade*(20+16*pulse));
            stroke(x,z,a,b,.24,BASE+.002,tint,fade*(46+24*pulse));
            stroke(x,z,a,b,.068,BASE+.004,tint,fade*(152+89*pulse));
            stroke(x,z,a,b,.024,BASE+.006,ice,fade*218);
            for (int side=-1;side<=1;side+=2) {
                double rx=x-.33*side*dz,rz=z+.33*side*dx;
                stroke(rx,rz,rx+dx*len*.66,rz+dz*len*.66,.033,BASE+.005,tint,fade*(85+93*pulse));
            }
            if (next<p.at(i+1)) {
                double s=next-p.at(i),cx=x+s*dx,cz=z+s*dz;
                if (p.at(p.last())-next>1) {
                    double y=BASE+.055+.024*sin(time*4-next);
                    for (int side=-1;side<=1;side+=2) {
                        double u=cx-.33*dx+side*.29*dz,v=cz-.33*dz-side*.29*dx;
                        stroke(u,v,cx,cz,.20,y-.002,0x05162a,fade*136);
                        stroke(u,v,cx,cz,.22,y,tint,fade*92);
                        stroke(u,v,cx,cz,.114,y+.002,tint,fade*248);
                        stroke(u,v,cx,cz,.048,y+.004,ice,fade*255);
                        stroke(u-.18*dx,v-.18*dz,cx-.18*dx,cz-.18*dz,.052,y,tint,fade*194);
                    }
                }
                next+=2.4;
            }
        }
        if (end==p.last()) beacon(p.x(end),p.z(end),time);
    }

    private void beacon(double x,double z,double time) {
        double wave=time*.7%1;
        for (int i=0;i<48;i++) {
            double a=PI*i/24+time*.64,b=a+PI/24;
            double u=cos(a),v=sin(a),s=cos(b),t=sin(b);
            if (i%12<9) {
                stroke(x+u*.88,z+v*.88,x+s*.88,z+t*.88,.12,BASE,tint,128);
                stroke(x+u*.88,z+v*.88,x+s*.88,z+t*.88,.046,BASE+.003,ice,235);
            }
            double r=.46+wave*.85;
            stroke(x+u*r,z+v*r,x+s*r,z+t*r,.042,BASE+.01,tint,(1-wave)*220);
            if (i%4==0) {
                int alpha=(int)(110+60*sin(a*3+time));
                vertex(x+s*.36,BASE,z+t*.36,tint|alpha<<24);
                vertex(x+u*.36,BASE,z+v*.36,tint|alpha<<24);
                vertex(x+u*.27,1.56,z+v*.27,tint);
                vertex(x+s*.27,1.56,z+t*.27,tint);
            }
        }
        // Floating, counter-rotating destination marker.
        double h=1.48+.10*sin(time*3);
        for (int side=-1;side<=1;side+=2) for (int i=0;i<4;i++) {
            double a=PI*i/2+side*time,b=a+PI/2,r=side<0?.29:.21;
            vertex(x,h+side*.34,z,ice|0xee000000);
            vertex(x+cos(a)*r,h,z+sin(a)*r,tint|0xd5000000);
            vertex(x+cos(b)*r,h,z+sin(b)*r,tint|0x65000000);
            vertex(x,h+side*.34,z,ice|0xee000000);
        }
    }

    private void stroke(double x,double z,double a,double b,double width,double y,int rgb,double alpha) {
        double f=width*.5/hypot(a-x,b-z),u=(z-b)*f,v=(a-x)*f;
        int color=rgb|((int)alpha<<24);
        vertex(x-u,y,z-v,color);
        vertex(x+u,y,z+v,color);
        vertex(a+u,y,b+v,color);
        vertex(a-u,y,b-v,color);
    }

    private void vertex(double x,double y,double z,int color) {
        out.add((float)x,(float)y,(float)z,color);
    }
}
