package Crazer.cubeofinterest.cointcoregto.client;

import static java.lang.Math.*;

/** Chamfered nacelles and service shell. Local +X looks through the scanner. */
final class ClientHubDroneSkin {
    // Opaque atlas. Inset the coordinates by half a texel for linear filtering.
    private record Tile(int x,int y,int width,int height) {
        double u(double s) { return (x+.5+s*(width-1))/512; }
        double v(double t) { return (y+.5+t*(height-1))/512; }
    }

    private static final Tile LID=new Tile(0,0,192,192), BELLY=new Tile(384,0,128,112),
            FLANK=new Tile(192,0,192,112), VISOR=new Tile(0,192,192,112),
            VENT=new Tile(192,224,192,112), DUCT=new Tile(192,128,320,80),
            STEEL=new Tile(0,320,192,32), ARM=new Tile(384,224,128,112), FAN=new Tile(0,384,128,128),
            JET=new Tile(128,384,128,128), EYE=new Tile(256,384,128,128);
    private static final int WHITE=0xffffff;
    private static final double[] SIN=new double[12],COS=new double[12];
    static {
        for (int i=0;i<12;i++) {
            SIN[i]=sin(i*PI/6);
            COS[i]=cos(i*PI/6);
        }
    }

    // Cross sections in the YZ plane, proceeding from the cooling fins to the visor.
    private record Section(double x,double height,double width) {
        double y(int k) { return height*switch(k){ case 0,1 -> 1; case 2,7 -> .68; case 3,6 -> -.68; default -> -1; }; }
        double z(int k) { return width*switch(k){ case 0,5 -> -.76; case 1,4 -> .76; case 2,3 -> 1; default -> -1; }; }
    }
    private static final Section REAR=new Section(-.414,.178,.276), BACK=new Section(-.315,.266,.331),
            FRONT=new Section(.245,.266,.331), NOSE=new Section(.384,.178,.276);
    private static final int[] SHADE={WHITE,0xe6ecff,0xb6c1d9,0x697995,0x526581,0x597293,0xc3cee1,WHITE};

    static void draw(ClientHubTransitMesh m,double time,int light,boolean close,double lift) {
        for (int k=0;k<8;k++) {
            int n=(k+1)%8;
            Tile tile=switch(k) { case 0 -> LID; case 2,6 -> FLANK; case 4 -> BELLY; default -> STEEL; };
            panel(m,REAR,BACK,k,n,STEEL,SHADE[k]);
            panel(m,BACK,FRONT,k,n,tile,SHADE[k]);
            panel(m,FRONT,NOSE,k,n,STEEL,SHADE[k]);
            end(m,NOSE,VISOR,k,n,WHITE);
            end(m,REAR,VENT,k,n,0xc6d4e4);
        }
        if (close) for (int s=-1;s<=1;s+=2) {
            double z=s*.53;
            m.skin(-.135,.104,z-.057,WHITE,ARM.u(0),ARM.v(0));
            m.skin(.105,.104,z-.057,WHITE,ARM.u(1),ARM.v(0));
            m.skin(.105,.104,z+.057,WHITE,ARM.u(1),ARM.v(1));
            m.skin(-.135,.104,z+.057,WHITE,ARM.u(0),ARM.v(1));
        }
        int step=close?1:2;
        double spin=time*3+lift*1.1;
        double u=cos(spin),v=sin(spin);
        for (int i=0;i<12;i+=step) {
            int j=(i+step)%12;
            // Black-chrome focus collar and a tinted glass iris.
            rim(m,true,0,.063,0,.379,.135,.48,.116,i,j,STEEL,0x9caec9);
            rim(m,true,0,.063,0,.48,.116,.51,.092,i,j,STEEL,WHITE);
            disk(m,true,.51,.063,0,.092,i,j,EYE,light,1,0);
            for (int s=-1;s<=1;s+=2) for (int k=-1;k<=1;k+=2) {
                double x=k*.25-.015,z=s*.515;
                rim(m,false,x,0,z,.17,.126,.118,.165,i,j,STEEL,WHITE);
                rim(m,false,x,0,z,.118,.165,-.092,.165,i,j,DUCT,WHITE);
                rim(m,false,x,0,z,-.092,.165,-.17,.119,i,j,STEEL,0x8292ae);
                disk(m,false,x,.17,z,.126,i,j,FAN,WHITE,u,v*s*k);
                disk(m,false,x,-.17,z,.119,i,j,JET,WHITE,1,0);
            }
        }
    }

    private static void panel(ClientHubTransitMesh m,Section a,Section b,int k,int n,Tile tile,int color) {
        boolean flat=tile==LID || tile==BELLY || a==REAR || b==NOSE;
        m.skin(a.x,a.y(k),a.z(k),color,tile.u(0),tile.v(flat?1:0));
        m.skin(a.x,a.y(n),a.z(n),color,tile.u(flat?1:0),tile.v(1));
        m.skin(b.x,b.y(n),b.z(n),color,tile.u(1),tile.v(flat?0:1));
        m.skin(b.x,b.y(k),b.z(k),color,tile.u(flat?0:1),tile.v(0));
    }

    private static void end(ClientHubTransitMesh m,Section f,Tile tile,int i,int j,int color) {
        m.skin(f.x,0,0,color,tile.u(.5),tile.v(.5));
        m.skin(f.x,f.y(i),f.z(i),color,tile.u(.5-.5*f.z(i)/f.width),tile.v(.5-.5*f.y(i)/f.height));
        m.skin(f.x,f.y(j),f.z(j),color,tile.u(.5-.5*f.z(j)/f.width),tile.v(.5-.5*f.y(j)/f.height));
        m.skin(f.x,0,0,color,tile.u(.5),tile.v(.5));
    }

    private static void rim(ClientHubTransitMesh m,boolean axial,double x,double y,double z,
                            double a,double outer,double b,double inner,int i,int j,Tile tile,int tint) {
        double u=tile.u(i/12d),v=tile.u(j==0?1:j/12d);
        int c=ClientHubTransitMesh.shade(tint,(int)(212+42*COS[i]));
        int d=ClientHubTransitMesh.shade(tint,(int)(212+42*COS[j]));
        point(m,axial,x,y,z,a,outer,i,c,u,tile.v(0));
        point(m,axial,x,y,z,a,outer,j,d,v,tile.v(0));
        point(m,axial,x,y,z,b,inner,j,d,v,tile.v(1));
        point(m,axial,x,y,z,b,inner,i,c,u,tile.v(1));
    }

    private static void disk(ClientHubTransitMesh m,boolean axial,double x,double y,double z,double r,
                             int i,int j,Tile tile,int tint,double cos,double sin) {
        m.skin(x,y,z,tint,tile.u(.5),tile.v(.5));
        point(m,axial,x,y,z,0,r,i,tint,tile.u(.5+.5*(SIN[i]*cos+COS[i]*sin)),tile.v(.5-.5*(COS[i]*cos-SIN[i]*sin)));
        point(m,axial,x,y,z,0,r,j,tint,tile.u(.5+.5*(SIN[j]*cos+COS[j]*sin)),tile.v(.5-.5*(COS[j]*cos-SIN[j]*sin)));
        m.skin(x,y,z,tint,tile.u(.5),tile.v(.5));
    }

    private static void point(ClientHubTransitMesh m,boolean axial,double x,double y,double z,
                              double offset,double r,int i,int tint,double u,double v) {
        double p=r*COS[i];
        m.skin(x+(axial?offset:p),y+(axial?p:offset),z+r*SIN[i],tint,u,v);
    }
}
