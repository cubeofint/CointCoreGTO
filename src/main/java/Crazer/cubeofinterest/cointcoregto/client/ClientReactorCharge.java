package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Phase;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Directory;

import static java.lang.Math.*;

/** Screen-local telemetry and camera. Supply percentages describe the plan, never the installed block mask. */
final class ClientReactorCharge {
    private static final int CYAN=0xff4ce3ff, AMBER=0xffffab4c;
    private static final double TURN=2*PI;

    record Reading(int normal,int expert,int charge,Phase phase) {
        boolean built() { return normal==10000 && expert==10000; }
        boolean live() { return phase!=null; }
        int level(int side) { return built()?charge:side==0?normal:expert; }
        float intensity() { return live()?.22f+.78f*charge/10000f:0; }
    }

    static Reading read(Directory directory,boolean stale,boolean pending,HubReactorGrid.Panel grid,
                        HubReactorGrid.Timing timing,int leftMs) {
        var frame=directory.current();
        boolean past=frame.project()!=HubReactorChain.REACTOR;
        int normal=!directory.started()?0:past?10000:frame.progress(0);
        int expert=!directory.started()?0:past?10000:frame.progress(1);
        if (stale || !frame.online() || pending || normal<10000 || expert<10000 || grid==null || leftMs<=0)
            return new Reading(normal,expert,0,null);
        // Both worlds draw from one reservoir. During ACTIVE the very same value counts down.
        return new Reading(normal,expert,max(0,min(10000,grid.charge(timing,leftMs))),grid.phase());
    }

    private float yaw,pitch,zoom=1;
    private boolean manual,dragging;

    void orbit(long millis) {
        if (manual) return;
        // Look through the gallery, so neither of the side coils masks the star for long.
        yaw=(float)(-24*cos(millis*.00025));
        pitch=(float)(10+5*sin(millis*.00038));
    }

    float yaw() { return yaw; }
    float pitch() { return pitch; }
    float zoom() { return zoom; }
    void reset() { manual=dragging=false; zoom=1; }
    void grab() { manual=dragging=true; }
    void release() { dragging=false; }
    boolean drag(double dx,double dy) {
        if (!dragging) return false;
        yaw=(yaw+(float)dx*.92f)%360;
        pitch=max(-42,min(42,pitch+(float)dy*.7f));
        return true;
    }
    void scroll(double delta) {
        zoom=max(.78f,min(1.95f,zoom*(float)pow(1.12,delta)));
    }

    private static int alpha(int color,int opacity) { return color&0xffffff | opacity<<24; }

    static void background(ClientHubReactorAtlas art,Reading data,int x,int y,int w,int h,float time) {
        for (int dir=-1;dir<=1;dir+=2) {
            art.glow(x+w*(.5f+dir*.26f),y+h*.51f,w*.34f,h*.52f,
                    alpha(dir<0?CYAN:AMBER,22+(int)(40*data.intensity())));
        }
        for (int i=0;i<42;i++) {
            float px=x+12+(i*71+i*i*31)%max(1,w-24),py=y+7+(i*41+i*i*19)%max(1,h-14);
            art.rect(px,py,.7f,.7f,alpha(0xbdeaff,90+(int)(48*sin(i+time))));
        }
    }

    /** Two separate supply scales before ignition, then a matched pair fed by the shared charge. */
    static void meters(ClientHubReactorAtlas art,Reading data,int x,int y,int w,int h,boolean zoomed) {
        float mid=x+w*.5f;
        int count=min(18,max(4,(h-20)/7));
        float step=(h-20f)/count;
        for (int side=0;side<2;side++) {
            int dir=side==0?-1:1, color=side==0?CYAN:AMBER;
            float edge=mid+dir*(w*.5f-7);
            float level=data.level(side)*count/10000f;
            if (zoomed) art.rect(edge-5,y,10,h,0xc008152b);
            for (int i=0;i<count;i++) {
                float lit=max(0,min(1,level-i));
                float row=y+h-10-(i+1)*step;
                float length=i%3==0?5:3;
                art.rect(edge-length*.5f,row,length,step*.57f,alpha(color,44+(int)(lit*194)));
            }
            if (level>0) art.glow(edge,y+h-10-level*step,6,9,alpha(color,110));
            for (int end=0;end<2;end++) {
                float v=end==0?y+4:y+h-5;
                art.line(edge-dir*3,v,edge-dir*11,v,.8f,alpha(color,170));
                art.line(edge-dir*3,v,edge+dir,v+(end==0?4:-4),.8f,alpha(color,170));
            }
        }
    }

    /** Drawn at the central depth slice, behind the front ribs and in front of the rear coils. */
    static void core(ClientHubReactorAtlas art,Reading data,float x,float y,float s,float xx,float xy,float yy,
                     float zx,float zy,float time) {
        if (!data.live()) {
            for (int i=0;i<4;i++) art.ring(x,y,5*s,5*s,.55f,0,0x6877b3d2,i*.25f+.04f,.17f);
            art.line(x-s,y,x+s,y,.5f,0x8277b3d2);
            art.line(x,y-s,x,y+s,.5f,0x8277b3d2);
            return;
        }
        float power=data.intensity();
        float pulse=(float)sin(time*2.7)*.055f+1;
        float radius=s*(1.55f+power*1.76f)*pulse;
        art.glow(x,y,s*13,s*13,alpha(0x397dff,72+(int)(104*power)));
        for (int dir=-1;dir<=1;dir+=2) {
            int color=dir<0?CYAN:AMBER;
            float dx=xx*dir*12,dy=xy*dir*12;
            art.line(x,y,x+dx,y+dy,s*.65f,alpha(color,100));
            art.line(x,y,x+dx,y+dy,s*.2f,alpha(color,218));
            art.glow(x+dx,y+dy,s*3,s*3,alpha(color,153));
            // Narrowing helical paths from each injector. No simulated discharge in a skipped cycle.
            if (data.phase()!=Phase.SKIPPED) for (int lane=0;lane<3;lane++) {
                float t=(time*(data.phase()==Phase.CHARGE?.9f:.62f)+lane/3f)%1;
                float u=data.phase()==Phase.ACTIVE?t:1-t;
                double theta=TURN*(lane/3f+time*.55+dir*u*.7);
                float r=(1+u*1.2f)*power;
                float a=x+dx*u+zx*r*(float)cos(theta);
                float b=y+dy*u+r*(zy*(float)cos(theta)+yy*(float)sin(theta));
                art.glow(a,b,1.55f*s,1.55f*s,color);
                art.line(a,b,a-dx*.09f,b-dy*.09f,.36f*s,0xfffcffff);
            }
            float tilt=dir*.65f+(float)sin(time*.68f)*.1f;
            float phase=(time*.27f*dir)%1;
            art.ring(x,y,8.35f*s,2.4f*s,.22f*s,tilt,alpha(color,160),0,1);
            art.ring(x,y,8.35f*s,2.4f*s,.42f*s,tilt,color,phase,.16f);
            art.ring(x,y,8.35f*s,2.4f*s,.34f*s,tilt,0xfff4ffff,phase+.5f,.05f);
            art.glow(x+dir*radius*.65f,y,2*radius,2*radius,color);
        }
        art.glow(x,y,radius*2.3f,radius*2.3f,0xffb7eaff);
        for (int i=0;i<8;i++) {
            float arc=radius*(1.12f+.21f*(float)sin(time*2.1+i*3));
            art.ring(x,y,arc,arc,s*.24f,0,i%2==0?0xc5acffff:0xc5ffeccc,time*.19f+i*.125f,.084f);
        }
        art.ring(x,y,radius,radius,radius,0,0xffbfefff,0,1);
        art.glow(x,y,radius*1.25f,radius*1.25f,0xffffffff);
        art.ring(x,y,radius*.76f,radius*.76f,radius,0,0xfffbffff,0,1);
        art.glow(x,y,radius*3.4f,radius*.34f,0xffffffff);
        art.glow(x,y,radius*.27f,radius*2,0xd7ffffff);
    }
}
