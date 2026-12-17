package Crazer.cubeofinterest.cointcoregto.client;

import static java.lang.Math.*;

/** Local +X is forward. A single reusable transform per vehicle, no per-vertex allocations. */
abstract class ClientHubTransitMesh {
    static final int DARK=0x101b2c, FRAME=0x283952, STEEL=0x536d86, SILVER=0xa9c4d2, ICE=0xe6f6fc,
            SEA=0x197c93, CYAN=0x48f5ff, MINT=0x54fbbb, GOLD=0xffae41, WHITE=0xf5ffff, RED=0xff5448;
    static final double TAU=2*PI;
    private double ox,oy,oz,c,s,scale;
    double eyeX,eyeY,eyeZ;

    abstract void vertex(float x,float y,float z,int argb);
    void skinVertex(float x,float y,float z,int argb,float u,float v) { vertex(x,y,z,argb); }
    abstract boolean visible(double x,double y,double z,double size);
    abstract void sign(double x,double y,double z,int stop,int wait);

    static double ease(double u) {
        u=max(0,min(1,u));
        return u*u*(3-2*u);
    }

    boolean near(double x,double y,double z,double size,double range) {
        double a=eyeX-x,b=eyeY-y,d=eyeZ-z;
        return a*a+b*b+d*d<range*range && visible(x,y,z,size);
    }

    void frame(double x,double y,double z,double angle,double zoom) {
        ox=x; oy=y; oz=z;
        scale=zoom;
        c=cos(angle)*zoom; s=sin(angle)*zoom;
    }

    void v(double x,double y,double z,int color) {
        vertex((float)(ox+c*x+s*z),(float)(oy+scale*y),(float)(oz-s*x+c*z),
                color>>>24==0 ? 0xff000000|color : color);
    }

    final void skin(double x,double y,double z,int tint,double u,double v) {
        skinVertex((float)(ox+c*x+s*z),(float)(oy+scale*y),(float)(oz-s*x+c*z),
                0xff000000 | tint,(float)u,(float)v);
    }

    static int shade(int rgb,int n) {
        if (rgb>>>24!=0 || rgb==CYAN || rgb==GOLD || rgb==WHITE || rgb==MINT || rgb==RED) return rgb;
        return (((rgb&0xff00ff)*n>>>8)&0xff00ff) | (((rgb&0xff00)*n>>>8)&0xff00);
    }

    void box(double x,double y,double z,double dx,double dy,double dz,int color) {
        double l=x-dx/2,r=x+dx/2,b=y-dy/2,t=y+dy/2,f=z-dz/2,a=z+dz/2;
        plane(l,t,f,r,a,color);
        plane(l,b,f,r,a,shade(color,105));
        for (int i=0;i<2;i++) {
            double q=i==0?l:r,p=i==0?f:a;
            int side=shade(color,i==0?153:206),end=shade(color,i==0?203:173);
            v(q,b,f,side); v(q,t,f,side); v(q,t,a,side); v(q,b,a,side);
            v(l,b,p,end); v(l,t,p,end); v(r,t,p,end); v(r,b,p,end);
        }
    }

    void plane(double l,double y,double f,double r,double a,int color) {
        v(l,y,f,color); v(l,y,a,color); v(r,y,a,color); v(r,y,f,color);
    }

    void strip(double x,double y,double z,double a,double b,double d,double w,int color) {
        double dx=a-x,dy=b-y,dz=d-z;
        double h=hypot(dx,dz),len=hypot(h,dy);
        if (len<1e-5) return;
        double u=h<1e-5?1:dx/h, q=h<1e-5?0:dz/h;
        double i=-q*w,j=u*w,k=-u*dy/len*w,l=h/len*w,m=-q*dy/len*w;
        for (int side=-1;side<=1;side+=2) {
            double e=side*i,g=side*j;
            int tint=shade(color,side==1?163:208);
            v(x+e-k,y-l,z+g-m,tint); v(x+e+k,y+l,z+g+m,tint);
            v(a+e+k,b+l,d+g+m,tint); v(a+e-k,b-l,d+g-m,tint);
            tint=side==1?color:shade(color,116);
            v(x-i+side*k,y+side*l,z-j+side*m,tint); v(x+i+side*k,y+side*l,z+j+side*m,tint);
            v(a+i+side*k,b+side*l,d+j+side*m,tint); v(a-i+side*k,b+side*l,d-j+side*m,tint);
        }
    }

    void band(double x,double y,double z,double radius,double w,int n,int color) {
        for (int i=0;i<n;i++) {
            double a=TAU*i/n,b=TAU*(i+1)/n;
            v(x+sin(a)*radius,y,z+cos(a)*radius,color); v(x+sin(b)*radius,y,z+cos(b)*radius,color);
            v(x+sin(b)*(radius-w),y,z+cos(b)*(radius-w),color);
            v(x+sin(a)*(radius-w),y,z+cos(a)*(radius-w),color);
        }
    }

    void glow(double x,double y,double z,double size,int color) {
        double dx=eyeX-(ox+c*x+s*z),dz=eyeZ-(oz-s*x+c*z);
        double h=max(1e-5,hypot(dx,dz));
        double u=(dz*c-dx*s)/(h*scale),q=(-dx*c-dz*s)/(h*scale);
        double dy=eyeY-oy-y*scale,len=hypot(h,dy);
        double k=q*dy/len,l=h/len,m=-u*dy/len;
        for (int i=0;i<12;i++) {
            double a=TAU*i/12,b=TAU*(i+1)/12;
            double r=size*cos(a),h1=size*sin(a),d=size*cos(b),h2=size*sin(b);
            v(x,y,z,0xbc000000|color);
            v(x+r*u+h1*k,y+h1*l,z+r*q+h1*m,0x01000000|color);
            v(x+d*u+h2*k,y+h2*l,z+d*q+h2*m,0x01000000|color);
            v(x,y,z,0xbc000000|color);
        }
    }
}
