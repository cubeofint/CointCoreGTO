package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Route positions come from the dispatch feed. Only ambient lights and the station rotate locally. */
final class ClientLogisticsMap {
    private static final int AQUA=0xff52ede4, AMBER=0xffffb24f;
    private final ClientHubReactorAtlas art;
    private final VertexConsumer out;
    private final Matrix4f pose;
    private final float time;

    private ClientLogisticsMap(GuiGraphics g,float time) {
        this.time=time;
        art=new ClientHubReactorAtlas(g,0,time,false);
        out=g.bufferSource().getBuffer(RenderType.gui());
        pose=g.pose().last().pose();
    }

    static void draw(GuiGraphics g,int x,int y,int w,int h,long millis,float normal,float expert,int selected) {
        draw(g,x,y,w,h,millis,normal,expert,selected,false);
    }

    static void track(GuiGraphics g,int x,int y,int w,int h,long millis,int side,float travel) {
        draw(g,x,y,w,h,millis,side==0?travel:-1,side==1?travel:-1,side,true);
    }

    static void departure(GuiGraphics g,int x,int y,int w,int h,long millis,int side,float travel) {
        draw(g,x,y,w,h,millis,side==0?1-travel:-1,side==1?1-travel:-1,side,true,true);
    }

    private static void draw(GuiGraphics g,int x,int y,int w,int h,long millis,float normal,float expert,int selected,
                             boolean tracking) {
        draw(g,x,y,w,h,millis,normal,expert,selected,tracking,false);
    }

    private static void draw(GuiGraphics g,int x,int y,int w,int h,long millis,float normal,float expert,int selected,
                             boolean tracking,boolean outbound) {
        if (w<64 || h<32) return;
        float time=(millis%3_600_000L)/1000f;
        int left=x+round(.16f*w), right=x+w-round(.16f*w), planets=y+round(.56f*h);
        int radius=round(min(.083f*w,.184f*h));
        float hubX=x+w*.5f, hubY=y+h*.38f, size=min(w*.106f,h*.207f);
        g.flush();
        ClientLogisticsAtlas.sky(g,x,y,w,h);
        var space=new ClientLogisticsMap(g,time);
        space.sky(x,y,w,h);
        space.halo(left,planets,radius,AQUA,selected==0);
        space.halo(right,planets,radius,AMBER,selected==1);
        space.belt(right,planets,radius,false);
        g.flush();
        ClientLogisticsAtlas.planet(g,left,planets,radius,0);
        ClientLogisticsAtlas.planet(g,right,planets,radius,1);
        var map=new ClientLogisticsMap(g,time);
        map.belt(right,planets,radius,true);
        map.station(hubX,hubY,size);
        map.route(left,planets,radius,hubX,hubY,size,1,normal,AQUA,selected==0,tracking,outbound);
        map.route(right,planets,radius,hubX,hubY,size,-1,expert,AMBER,selected==1,tracking,outbound);
        g.flush();
    }

    private void sky(int x,int y,int w,int h) {
        for (int i=0;i<78;i++) {
            float sx=x+3+(i*29+53*i*i)%(w-6), sy=y+3+(i*71+i*i*11)%(h-6);
            float k=.5f+.5f*(float)sin(time*(1+.2f*(i%4))+i*1.9f);
            int c=((int)(68+175*k)<<24)|0xbce7ff;
            art.rect(sx,sy,.9f,.9f,c);
            if (i%10==0) {
                art.glow(sx,sy,3,3,0x904196ee);
                art.rect(sx-1.6f,sy-.22f,3.2f,.44f,c);
                art.rect(sx-.22f,sy-1.6f,.44f,3.2f,c);
            }
        }
    }

    private void halo(float x,float y,float r,int tint,boolean selected) {
        art.glow(x,y,r*1.95f,r*1.95f,(selected?0x9f000000:0x66000000)|(tint&0xffffff));
        art.ring(x,y,r*1.04f,r*1.04f,r*.08f,0,(tint&0xffffff)|0x8c000000,0,1);
        if (selected) {
            float angle=time*.042f;
            for (int i=0;i<6;i++) art.ring(x,y,r*1.17f,r*1.17f,.8f,0,tint,angle+i/6f,.088f);
        }
    }

    private void belt(float x,float y,float r,boolean front) {
        float t=front?0:.5f;
        art.ring(x,y,r*1.66f,r*.39f,r*.13f,-.33f,0xb7915536,t,.5f);
        art.ring(x,y,r*1.66f,r*.39f,r*.045f,-.33f,0xffffd78d,t,.5f);
        art.ring(x,y,r*1.49f,r*.24f,r*.055f,-.33f,0xffe8904b,t,.5f);
        art.ring(x,y,r*1.77f,r*.46f,.55f,-.33f,0xbcffc78b,t,.5f);
    }

    private void station(float x,float y,float s) {
        art.glow(x,y,s*1.9f,s*1.65f,0x9a356bed);
        art.ring(x,y,s*1.19f,s*1.19f,.6f,0,0x45478dd7,0,1);
        // Rear torus, collector vanes, the spindle and the near half of the dock.
        torus(x,y,s,false);
        for (int side=-1;side<=1;side+=2) {
            float start=side<0?x-s:x+.15f*s;
            art.rect(start,y-.07f*s,.85f*s,.16f*s,0xff476782);
            art.rect(start,y-.07f*s,.85f*s,.05f*s,0xffccdde9);
            float panel=side<0?x-.66f*s:x+.29f*s;
            for (int j=0;j<2;j++) {
                float py=y+s*(j==0?-.29f:.095f);
                art.rect(panel,py,s*.37f,s*.18f,0xff7da7d3);
                for (int i=0;i<4;i++) art.rect(panel+(.016f+i*.087f)*s,py+.016f*s,s*.071f,s*.146f,0xff1a4c99);
            }
        }
        art.rect(x-.018f*s,y-1.08f*s,.036f*s,2.1f*s,0xff99b7d5);
        art.rect(x-.11f*s,y-.8f*s,.22f*s,1.58f*s,0xff5d7c9f);
        art.rect(x-.068f*s,y-.8f*s,.072f*s,1.58f*s,0xffddebf3);
        for (int i=-1;i<=1;i++) {
            float py=y+i*s*.61f, r=s*(i==0?.263f:.185f);
            art.rect(x-r,py-.14f*s,r*2,.27f*s,0xff26415f);
            art.rect(x-r*.86f,py-.11f*s,r*1.54f,.22f*s,0xff6a86a5);
            art.rect(x-r*.66f,py-.11f*s,r*.83f,.22f*s,0xffd5ecfe);
            art.rect(x-r,py-.14f*s,r*2,.044f*s,0xffffffff);
            art.rect(x-r,py+.036f*s,r*2,.055f*s,0xff233957);
            art.rect(x-r*.7f,py+.045f*s,1.36f*r,.032f*s,0xff57ffff);
        }
        torus(x,y,s,true);
        art.glow(x,y-s*1.048f,s*.28f,s*.28f,0xc974dfff);
        art.rect(x-.035f*s,y-s*1.08f,.07f*s,.07f*s,0xffe3ffff);
    }

    private void torus(float x,float y,float s,boolean front) {
        float a=front?0:.5f;
        art.ring(x,y+.122f*s,s,s*.48f,s*.17f,0,0xff192d4a,a,.5f);
        art.ring(x,y+.09f*s,s,s*.48f,s*.12f,0,0xff64829b,a,.5f);
        art.ring(x,y+.075f*s,s,s*.48f,s*.043f,0,0xff66eafd,a,.5f);
        art.ring(x,y,s,s*.48f,s*.14f,0,0xff425977,a,.5f);
        art.ring(x,y,s*.86f,s*.34f,.95f,0,0xff8ea8be,a,.5f);
        float phase=(time*.022f)%(.05f);
        for (int i=-1;i<=9;i++) {
            float t=phase+i*.05f;
            float start=max(t,0), end=min(.5f,t+.042f);
            if (end<=start) continue;
            art.ring(x,y,s,s*.48f,s*.12f,0,front?0xffb7cede:0xff7a93ac,a+start,end-start);
            art.ring(x,y,s,s*.48f,s*.038f,0,0xfff0f8ff,a+start,end-start);
        }
    }

    private void route(float px,float py,float r,float hubX,float hubY,float s,int dir,float progress,int tint,
                       boolean selected,boolean tracking,boolean outbound) {
        float x0=px+dir*r*.64f, x1=hubX-dir*s, y0=py-r*.80f;
        float arc=1.12f*s;
        boolean active=progress>=0;
        progress=max(0,min(1,progress));
        float lastX=x0, lastY=y0;
        for (int i=1;i<=44;i++) {
            float t=i/44f, x=x0+(x1-x0)*t, y=y0+(hubY-y0)*t-4*arc*t*(1-t);
            boolean passed=active && (outbound ? t>progress : t<=progress);
            if (passed || i%3!=0) {
                int alpha=passed?255:(selected?183:tracking?65:117);
                line(lastX,lastY,x,y,selected?1.36f:1,alpha<<24|(tint&0xffffff));
            }
            lastX=x; lastY=y;
        }
        beacon(x0,y0,r,tint);
        beacon(x1,hubY,r,tint);
        if (!active) return;
        float x=x0+(x1-x0)*progress, y=y0+(hubY-y0)*progress-4*arc*progress*(1-progress);
        double angle=atan2(hubY-y0-4*arc*(1-2*progress),x1-x0);
        if (outbound) angle+=PI;
        float dx=(float)cos(angle), dy=(float)sin(angle);
        float k=min(1.3f,max(.68f,s/27f));
        art.glow(x,y,15*k,15*k,0x92000000|(tint&0xffffff));
        if (tracking && selected) {
            float radius=(11+.9f*(float)sin(time*4))*k;
            for (int i=0;i<4;i++) art.ring(x,y,radius,radius,1,0,tint,time*.12f+i*.25f,.125f);
        }
        if (progress<1) {
            float reach=(13+(float)sin(time*17))*k;
            line(x-dx*reach,y-dy*reach,x,y,3.6f*k,0x70000000|(tint&0xffffff));
            line(x-dx*reach*.86f,y-dy*reach*.86f,x,y,1.5f*k,tint);
        }
        line(x-dx*6*k,y-dy*6*k,x+dx*6*k,y+dy*6*k,7*k,0xff101e32);
        line(x-dx*5.2f*k,y-dy*5.2f*k,x+dx*5.2f*k,y+dy*5.2f*k,5.4f*k,0xff96a9b5);
        line(x-dx*5.2f*k,y-dy*5.2f*k,x+dx*5.2f*k,y+dy*5.2f*k,2.4f*k,0xfff0f9ff);
        for (int band=-1;band<=1;band+=2) {
            float bx=x+dx*2.9f*k*band, by=y+dy*2.9f*k*band;
            line(bx-dx*k,by-dy*k,bx+dx*k,by+dy*k,5.6f*k,0xff30445b);
        }
        line(x-dx*1.65f*k,y-dy*1.65f*k,x+dx*1.65f*k,y+dy*1.65f*k,3.6f*k,tint);
    }

    private void beacon(float x,float y,float radius,int color) {
        float s=max(1.45f,radius*.076f);
        art.glow(x,y,s*3.1f,s*3.1f,0xbb000000|(color&0xffffff));
        art.rect(x-s,y-s,2*s,2*s,0xff09142a);
        art.rect(x-.63f*s,y-.63f*s,1.26f*s,1.26f*s,color);
    }

    private void line(float ax,float ay,float bx,float by,float width,int color) {
        float scale=width*.5f/(float)max(.0001,hypot(bx-ax,by-ay));
        float dx=(ay-by)*scale, dy=(bx-ax)*scale;
        out.vertex(pose,ax-dx,ay-dy,0).color(color).endVertex();
        out.vertex(pose,ax+dx,ay+dy,0).color(color).endVertex();
        out.vertex(pose,bx+dx,by+dy,0).color(color).endVertex();
        out.vertex(pose,bx-dx,by-dy,0).color(color).endVertex();
    }
}
