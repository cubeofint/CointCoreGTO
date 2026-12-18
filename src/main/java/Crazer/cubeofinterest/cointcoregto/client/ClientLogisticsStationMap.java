package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.client.gui.GuiGraphics;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorAtlas.mix;
import static java.lang.Math.*;

/** North-up electrical diagram in the same X/Z frame as the station deck. */
final class ClientLogisticsStationMap {
    private static final int CYAN=0xff4edbff, GOLD=0xffffbd62, WHITE=0xffe6faff, STEEL=0xff466281, INK=0xff0a1930;
    private final ClientHubReactorAtlas art;
    private final ClientHubCircuits.Frame power;
    private final int x,y,focus;
    private final float scale,time;
    private final boolean live;

    ClientLogisticsStationMap(GuiGraphics g,ClientLogisticsStationLayout layout,ClientHubCircuits.Frame frame,
                               int focus,boolean live,long now) {
        this.focus=focus;
        this.power=frame;
        this.live=live;
        x=layout.cx();
        y=layout.cy();
        scale=layout.radius()/250f;
        time=live?(now%3600000)/1000f:0;
        art=new ClientHubReactorAtlas(g,0,time,false);
    }

    private int light(int id,int radius,int tint) {
        float on=power.power(id,radius);
        int color=mix(0xff415976,tint,on);
        if (focus==id) color=mix(color,WHITE,.38f);
        return mix(color,WHITE,power.wave(radius));
    }

    private void ring(float radius,float width,int color,float start,float count) {
        art.ring(x,y,radius*scale,radius*scale,max(.65f,width*scale),0,color,start,count);
    }

    private void lamp(float px,float py,int id,int radius,int color) {
        float brightness=power.power(id,radius);
        float pulse=(float)(.5+.5*sin(time*2.35));
        int red=mix(0xff9f3c48,0xffff6e53,pulse);
        int rgb=mix(red,color,brightness);
        float r=max(1,scale*2.6f);
        float wave=power.wave(radius);
        int alpha=(int)(178*(1-power.blackout()));
        art.glow(px,py,r*(5+wave*6),r*(5+wave*6),alpha<<24|(rgb&0xffffff));
        art.rect(px-r,py-r,2*r,2*r,mix(rgb,WHITE,wave));
    }

    private void spoke(float dx,float dz,int from,int to,int id) {
        float u=x+dx*from*scale,v=y+dz*from*scale;
        float a=x+dx*to*scale,b=y+dz*to*scale;
        int tint=dx<-.01f?CYAN:dx>.01f?GOLD:0xff7aead4;
        int mid=(from+to)/2;
        int lit=light(id,mid,tint);
        if (focus==id) art.line(u,v,a,b,scale*30,0x514ac7ff);
        art.line(u,v,a,b,scale*21,focus==id?WHITE:STEEL);
        art.line(u,v,a,b,scale*17,INK);
        art.line(u,v,a,b,scale*11,mix(0xff23354a,lit,.28f));
        art.line(u,v,a,b,max(.8f,scale*3),lit);
        for (int j=from+13;j<to;j+=29) {
            float px=x+j*dx*scale,py=y+j*dz*scale;
            art.line(px-dz*7*scale,py+dx*7*scale,px+dz*7*scale,py-dx*7*scale,max(.7f,scale*3),STEEL);
        }
        if (live && power.power(id,mid)>.4f) {
            float t=(time*.52f+id*.23f)%1;
            float px=u+(a-u)*t,py=v+(b-v)*t;
            art.glow(px,py,6,6,0xb0000000|(tint&0xffffff));
            art.line(px,py,px+dx*3,py+dz*3,1.3f,WHITE);
        }
        lamp(x+dx*(to-10)*scale,y+dz*(to-10)*scale,id,to-10,tint);
    }

    private void module(int dx,int dz,int w,int h,int id,int tint) {
        float px=x+scale*dx,py=y+scale*dz;
        int lit=light(id,(int)hypot(dx,dz),tint);
        art.rect(px-(w+3)*scale,py-(h+3)*scale,(2*w+6)*scale,(2*h+6)*scale,focus==id?WHITE:STEEL);
        art.rect(px-w*scale,py-h*scale,2*w*scale,2*h*scale,INK);
        for (int s=-1;s<=1;s+=2) {
            art.rect(px-(w-2)*scale,py+(s*(h-5)-2)*scale,(2*w-4)*scale,4*scale,lit);
            art.rect(px+(s*(w-3)-1)*scale,py-(h-9)*scale,2*scale,(2*h-18)*scale,lit);
        }
        art.glow(px,py,w*scale,h*scale,0xb0000000|(lit&0xffffff));
    }

    void draw() {
        for (int i=1;i<=3;i++) ring(64*i,1,0x50335a80,0,1);
        for (int i=0;i<8;i++) {
            double angle=i*PI/4;
            float dx=(float)cos(angle), dz=(float)sin(angle);
            if (i==0 || i==4) {
                spoke(dx,dz,28,135,2);
                spoke(dx,dz,135,223,4);
            } else spoke(dx,dz,28,223,ClientHubCircuits.sector(round(120*dx),round(120*dz)));
        }
        for (int s=-1;s<=1;s+=2) {
            module(97*s,0,23,26,2,s<0?CYAN:GOLD);
            module(179*s,0,14,16,4,s<0?CYAN:GOLD);
        }
        module(0,123,36,21,1,0xff7aead4);
        ring(251,39,INK,0,1);
        ring(251,3,STEEL,0,1);
        ring(215,3,STEEL,0,1);
        for (int i=0;i<56;i++) {
            float start=i/56f, mid=start+.5f/56;
            float dx=(float)cos(mid*2*PI), dz=(float)sin(mid*2*PI);
            int id=ClientHubCircuits.sector(round(231*dx),round(231*dz));
            int lit=light(id,round(ClientHubCircuits.waveDistance(231*dx,231*dz)),id==8?0xffa595ff:0xff7fdfef);
            ring(245,25,mix(INK,lit,.48f),start,.0166f);
            ring(240,15,INK,start,.0166f);
            ring(236,5,lit,start,.0158f);
            if (focus==id) ring(255,3,CYAN,start,.0166f);
            if (i%2==0) lamp(x+dx*scale*245,y+dz*scale*245,id,
                    round(ClientHubCircuits.waveDistance(245*dx,245*dz)),lit);
        }
        module(0,231,28,15,8,0xffaa9bff);
        ring(40,40,INK,0,1);
        ring(39,5,focus==9?WHITE:STEEL,0,1);
        for (int i=0;i<9;i++)
            ring(32,9,power.circuits()>i?0xff62ecc9:i+1==ClientLogisticsStationData.stage(focus)?CYAN:STEEL,i/9f,.096f);
        art.glow(x,y,23*scale,23*scale,0xcc6ddaff);
        if (power.launch()>=13000 && power.launch()<17000)
            ring((power.launch()-13000)/16f,6,0xa0e3ffff,0,1);
    }

    void route(ClientHubRoute.Path path,int start,ClientHubRoute.Target selected,int endpoint,long now) {
        if (endpoint<0) return;
        int color=0xff000000|selected.color;
        if (path!=null) {
            double pulse=path.at(start)+(now%3800)/3800.0*path.remaining(start);
            for (int i=start;i<path.last();) {
                int j=i+1;
                while (j<path.last() && path.x(j+1)-path.x(j)==path.x(i+1)-path.x(i)
                        && path.z(j+1)-path.z(j)==path.z(i+1)-path.z(i)) j++;
                float a=x+scale*path.x(i),b=y+scale*path.z(i);
                float c=x+scale*path.x(j),d=y+scale*path.z(j);
                art.line(a,b,c,d,3,INK);
                art.line(a,b,c,d,1.5f,color);
                if (pulse>=path.at(i) && pulse<path.at(j)) {
                    float k=(float)((pulse-path.at(i))/(path.at(j)-path.at(i)));
                    float cx=a+(c-a)*k,cy=b+(d-b)*k;
                    art.glow(cx,cy,7,7,color);
                    art.ring(cx,cy,1.7f,1.7f,1.7f,0,WHITE,0,1);
                }
                i=j;
            }
        }
        float u=x+scale*ClientHubRoute.x(endpoint),v=y+scale*ClientHubRoute.z(endpoint);
        art.glow(u,v,14,14,0xbf000000|selected.color);
        art.ring(u,v,5,5,1.5f,0,0xff000000|selected.color,0,1);
    }

    void player(int px,int py,float yaw) {
        float dx=(float)-sin(toRadians(yaw)),dy=(float)cos(toRadians(yaw));
        art.glow(px,py,10,10,0xdf51a8ff);
        art.ring(px,py,4,4,4,0,INK,0,1);
        art.ring(px,py,2.6f,2.6f,2.6f,0,WHITE,0,1);
        art.line(px+dx*4,py+dy*4,px+dx*8,py+dy*8,1.8f,WHITE);
    }
}
