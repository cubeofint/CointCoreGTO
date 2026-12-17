package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubStationSystems;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubBoardData.*;
import static java.lang.Math.*;

/** The board is a fixed plane in the arrival hall. Units below are local to the glass. */
abstract class ClientHubBoardArt {
    static final int WIDTH=432, HEIGHT=192;
    float interference=-1;
    boolean coordinates;
    private static final int WHITE=0xffeefaff, MUTED=0xffa6c1d9, ICE=0xff51e6ff, GOLD=0xffffb452,
            MINT=0xff63ffcb, VIOLET=0xffc7a2ff, LINE=0xff274765;

    abstract void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color);
    abstract void label(String text,int left,int top,int width,float size,int color,boolean bold,int align);
    abstract void planet(int x,int y,int radius,int side);

    private void rect(float x,float y,float w,float h,int color) {
        quad(x,y,x,y+h,x+w,y+h,x+w,y,color);
    }

    private void line(float x,float y,float a,float b,float weight,int color) {
        float s=weight*.5f/(float)hypot(a-x,b-y),dx=(y-b)*s,dy=(a-x)*s;
        quad(x-dx,y-dy,x+dx,y+dy,a+dx,b+dy,a-dx,b-dy,color);
    }

    private void arc(float x,float y,float rx,float ry,float start,float turn,float weight,int color) {
        int n=max(3,(int)ceil(40*turn));
        float a=x+rx*(float)cos(start),b=y+ry*(float)sin(start);
        for (int i=1;i<=n;i++) {
            double at=start+2*PI*i*turn/n;
            float u=x+rx*(float)cos(at),v=y+ry*(float)sin(at);
            line(a,b,u,v,weight,color);
            a=u;b=v;
        }
    }

    private void point(float x,float y,float r,int color) {
        quad(x-r,y,x,y+r,x+r,y,x,y-r,color);
    }

    private void signal(float x,float y,int tint,float phase) {
        float r=3+phase*6;
        arc(x,y,r,r,0,1,.65f,(tint&0xffffff)|((int)(155*(1-phase))<<24));
        point(x,y,3,tint);
        point(x,y,1.3f,WHITE);
    }

    void glass(Frame f,long now) {
        float t=now%600_000/1000f;
        int base=0xec040f21;
        // Chamfered corners and thin edge rails. Keep the centre clear of bright scan lines.
        rect(0,8,WIDTH,HEIGHT-16,base);
        quad(8,0,0,8,WIDTH,8,WIDTH-8,0,base);
        quad(0,HEIGHT-8,8,HEIGHT,WIDTH-8,HEIGHT,WIDTH,HEIGHT-8,base);
        for (int j=0;j<2;j++) {
            int x=j*WIDTH,k=1-2*j;
            rect(x-j,8,1,HEIGHT-16,0xba418db7);
            line(x,8,x+8*k,0,1.4f,ICE);
            line(x,HEIGHT-8,x+8*k,HEIGHT,1.4f,ICE);
            rect(x+7*k-j*52,0,52,1.7f,ICE);
            rect(x+7*k-j*52,HEIGHT-1.7f,52,1.7f,ICE);
            for (int i=0;i<5;i++) {
                float u=x+(64+5*i)*k;
                line(u,HEIGHT-1,u+2*k,HEIGHT-4,2,0xdb4887a9);
            }
        }
        rect(60,0,WIDTH-120,.8f,0x904ebdea);
        rect(88,HEIGHT-.9f,WIDTH-176,.9f,0x904ebdea);
        rect(11,28,410,.8f,0xae387598);
        float beam=111+(t%6)*33;
        rect(beam,HEIGHT-1.6f,12,1.6f,ICE);
        rect(beam-5,HEIGHT-3,22,4,0x235debff);
        // Orbital station insignia.
        arc(23,15,7,7,-.4f,1,1.3f,ICE);
        arc(23,15,12,3,0,1,1,WHITE);
        point(23,15,2.4f,WHITE);
        point(23+12*(float)cos(t*2),15+3*(float)sin(t*2),1.6f,ICE);
        if (f.installed()==0) {
            // A failing segment on the emergency bus. Keep the two departures and gate legible.
            int pulse=(int)(103+45*cos(t*2.35));
            rect(136,5,85,19,0x662a090c);
            rect(136,5,2,19,pulse<<24|0xff4933);
            rect(142,21,72,1,0xff653037);
            rect(142,21,72*HubStationSystems.RESERVE_PERCENT/100f,1,0xffff543c);
            if (now%5600<310) {
                rect(137,6+(now%310)*.05f,83,1.3f,0x85ff513a);
                rect(13,27,198,1,0x75ed4547);
            }
        }
        signal(315,15,f.demo()?GOLD:f.normal().slots()+f.expert().slots()>0?MINT:MUTED,t%2/2);
        node(10,f.normal(),false,t);
        node(273,f.expert(),true,t);
        rect(164,34,104,43,0xce142943);
        rect(164,34,104,1,0x904687aa);
        rect(10,82,248,49,0xe90c223a);
        rect(263,82,159,49,f.open()?0xdc0d3737:0xd31d2041);
        int color=f.open()?MINT:VIOLET;
        for (int i=0;i<9;i++) {
            int x=20+i*25;
            rect(x,120,23,4,LINE);
            if (i<f.index()) rect(x,120,23,4,MINT);
            if (i==f.index()) {
                float fill=23*f.percent()/100f;
                if (fill>0) rect(x,120,fill,4,ICE);
                rect(x+fill,119,1,6,WHITE);
            }
        }
        // Segmented Parallax ring with two independent rotating locks.
        arc(286,106,14,14,0,1,1.2f,0x773d93cd);
        for (int i=0;i<8;i++) arc(286,106,12,12,i*.7854f+t*.3f,.095f,1.8f,color);
        for (int i=0;i<2;i++) arc(286,106,8,8,-t*1.1f+i*3.1416f,.31f,1,WHITE);
        signal(286,106,color,t%2/2);
        lane(136,f.left(),ICE,now);
        lane(161,f.right(),GOLD,now);
        if (interference>=0) {
            // Restrict the ghost channel to the title strip. Preserve restart and delivery data.
            for (int j=0;j<7;j++) {
                float v=(interference*.047f+j*.347f)%1;
                float y=4+(j*17+interference*1.6f)%21;
                rect(18+v*310,y,36,1.1f,j%2==0?0x81b884f3:0x6889f2ff);
            }
            rect(41,5,92,19,0xe11b1733);
            rect(214,6,104,17,0xe1281b3c);
            float pulse=interference%40;
            rect(216+pulse*2.35f,22,6,1,VIOLET);
        }
    }

    private void node(int x,Population pop,boolean expert,float t) {
        int tint=expert?GOLD:ICE;
        rect(x,34,149,43,expert?0xd0382322:0xde0b304a);
        rect(x,34,149,1.1f,tint);
        rect(x+51,71,89,2,0x8044637b);
        float fill=pop.fill()*89;
        if (fill>0) rect(x+51,71,fill,2,tint);
        arc(x+25,55,18,18,t*.6f,.65f,1,tint);
        arc(x+25,55,19,19,t*.6f+4.4f,.12f,1.4f,WHITE);
        if (expert) line(x+3,63,x+47,47,1.3f,GOLD);
    }

    private void lane(int y,Cargo cargo,int color,long now) {
        rect(10,y,412,23,0xe60b1e36);
        rect(10,y,2,23,color);
        rect(73,y+11,55,1,LINE);
        if (!cargo.moving(now)) return;
        float dx=55*cargo.position(now);
        rect(73,y+11,dx,1,color);
        float x=73+dx;
        rect(x-6,y+6,12,11,0x3747cfff);
        rect(x-4,y+8,8,7,color);
        rect(x-2,y+9,4,5,0xff122540);
        rect(x-.5f,y+9,1,5,WHITE);
    }

    // Draw the two shared dispatch textures and typography after the glass batch.
    void content(Frame f,long now) {
        boolean echo=interference>=0;
        label(echo?"ГЕЛИОС":"ГОРИЗОНТ",43,9,95,1.5f,echo?VIOLET:WHITE,true,0);
        if (f.installed()==0) {
            label(HubStationSystems.system(0),140,10,78,1.1f,
                    now%5600<160?0xffbe5551:0xffff8777,true,1);
        } else {
            label(f.installed()==9?"Сеть в норме":"Сеть  "+f.installed()+" / 9",134,10,90,1.05f,MINT,true,1);
        }
        boolean fault=f.installed()==0 && now%5600<1100;
        if (echo) label(coordinates?"X 0   Z 0   Δ 17":"КАНАЛ ЗАКРЫТ",215,10,102,1.05f,VIOLET,true,1);
        else label(f.demo()?"ДЕМО":fault?"СБОЙ СЕТИ":"/stationnav",226,10,79,1.05f,f.demo()?GOLD:fault?0xffff8777:ICE,false,1);
        label(f.clock(),326,10,92,1.14f,WHITE,true,2);
        for (int side=0;side<2;side++) {
            int x=side==0?10:273;
            var pop=side==0?f.normal():f.expert();
            planet(x+25,55,side==0?15:13,side);
            label(side==0?"NORMAL":"EXPERT",x+51,40,89,1.28f,side==0?ICE:GOLD,true,0);
            label(pop.label(),x+51,54,89,1.56f,WHITE,true,0);
        }
        label(f.restartAt(),166,41,100,1.08f,MUTED,false,1);
        label(f.restart(),166,55,100,1.72f,WHITE,true,1);
        String n=f.index()<0?"":"  ·  "+min(f.index()+1,9)+" / 9";
        label("АВРОРА"+n,20,89,150,1.23f,ICE,true,0);
        if (f.index()>=0) label("Сбор "+f.percent()+"%",165,89,78,1.13f,WHITE,true,2);
        label(f.stage(),20,104,228,1.24f,WHITE,false,0);
        int tint=f.open()?MINT:VIOLET;
        label("ПАРАЛЛАКС",308,88,107,1.18f,tint,true,0);
        label(f.gate(),308,f.timer().isEmpty()?106:101,107,1.03f,MUTED,false,0);
        label(f.timer(),308,113,107,1.47f,WHITE,true,0);
        freight(136,"Normal",ICE,f.left(),now);
        freight(161,"Expert",GOLD,f.right(),now);
    }

    private void freight(int y,String title,int color,Cargo cargo,long now) {
        label(title,19,y+7,51,1.1f,color,true,0);
        boolean moving=cargo.moving(now);
        label(moving?cargo.payload():"Зенит",141,y+7,177,1.07f,moving?WHITE:MUTED,false,0);
        label(cargo.label(now),321,y+7,91,1.04f,moving?color:MUTED,false,2);
    }
}
