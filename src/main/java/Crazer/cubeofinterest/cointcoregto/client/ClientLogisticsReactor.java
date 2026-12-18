package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorReplay;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientLogisticsReactorMesh.*;
import static java.lang.Math.*;

/** Orthographic view of the hub's installed block mask. All faces share one GUI batch. */
final class ClientLogisticsReactor {
    private static final float[] OCTAGON={1,.7071f,0,-.7071f,-1,-.7071f,0,.7071f,1,.7071f,0};
    private final Drone[] drones={new Drone(),new Drone(),new Drone(),new Drone()};
    private ClientLogisticsReactorMesh mesh;
    private ClientHubReactorAtlas art;
    private VertexConsumer out;
    private Matrix4f pose;
    private float cx,cy,s,xx,xy,yy,zx,zy,time;
    private float clipL,clipT,clipR,clipB;

    void draw(GuiGraphics g,int x,int y,int w,int h,HubReactorBuildView view,BitSet owned,int[] targets,
              float yaw,float pitch,float zoom,long millis,boolean online,float elevation,HubReactorReplay recording) {
        var parts=view.parts();
        if (mesh==null || mesh.parts!=parts) {
            close();
            mesh=new ClientLogisticsReactorMesh(parts,view.radius(),view.height(),view.coreY());
        }
        draw(g,x,y,w,h,parts,owned,targets,yaw,pitch,zoom,millis,online,elevation,recording);
    }

    void draw(GuiGraphics g,int x,int y,int w,int h,List<Part> parts,BitSet owned,int[] targets,
              float yaw,float pitch,float zoom,long millis,boolean online) {
        draw(g,x,y,w,h,parts,owned,targets,yaw,pitch,zoom,millis,online,0,null);
    }

    void draw(GuiGraphics g,int x,int y,int w,int h,List<Part> parts,BitSet owned,int[] targets,
              float yaw,float pitch,float zoom,long millis,boolean online,float elevation,HubReactorReplay recording) {
        draw(g,x,y,w,h,parts,owned,targets,yaw,pitch,zoom,millis,online,elevation,recording,null);
    }

    void draw(GuiGraphics g,int x,int y,int w,int h,List<Part> parts,BitSet owned,int[] targets,
              float yaw,float pitch,float zoom,long millis,boolean online,float elevation,HubReactorReplay recording,
              ClientReactorCharge.Reading charge) {
        if (w<1 || h<1 || charge!=null && (w<=22 || h<=20)) return;
        if (mesh==null || mesh.parts!=parts) {
            close();
            mesh=new ClientLogisticsReactorMesh(parts);
        }
        time=(millis%3_600_000L)*.001f;
        cx=x+w*.5f;
        int headroom=charge==null && recording==null && mesh.height==HubReactorAurora.HEIGHT?min(15,h/10):0;
        cy=y+(h+headroom)*.50f;
        s=charge==null?min(w/mesh.frameWidth,(h-headroom)/mesh.frameHeight)*zoom
                :min((w-22)/mesh.frameWidth,h/(mesh.height+13f))*zoom;
        float margin=s*3.7f;
        clipL=x-margin; clipT=y-margin; clipR=x+w+margin; clipB=y+h+margin;
        float ca=(float)cos(toRadians(yaw)), sa=(float)sin(toRadians(yaw));
        float cp=(float)cos(toRadians(pitch)), sp=(float)sin(toRadians(pitch));
        xx=s*ca; xy=-s*sa*sp;
        yy=-s*cp;
        cy-=yy*elevation;
        zx=s*sa; zy=s*ca*sp;
        int sx=sa*cp>0?-1:1, sy=sp<0?-1:1, sz=ca*cp<0?-1:1;
        mesh.update(owned,sx,sy,sz);
        g.enableScissor(x,y,x+w,y+h);
        try {
            g.fillGradient(x,y,x+w,y+h,0xff08152b,0xff0f243d);
            g.flush();
            out=g.bufferSource().getBuffer(RenderType.gui());
            pose=g.pose().last().pose();
            art=new ClientHubReactorAtlas(g,0,time,false);
            background(x,y,w,h,abs(sp));
            if (charge!=null) ClientReactorCharge.background(art,charge,x,y,w,h,time);
            hull(sx,sy,sz,online,charge);
            if (charge!=null) ClientReactorCharge.meters(art,charge,x,y,w,h,zoom>1.3f);
            for (int i=0;i<drones.length;i++) {
                int id=i<targets.length?targets[i]:-1;
                Drone drone=drones[i];
                if (id<0 || id>=parts.size()) {
                    drone.target=-1;
                    continue;
                }
                Part block=parts.get(id);
                float t=recording==null?drone.move(id,block,millis):
                        drone.replay(recording,i,parts,block,(int)millis);
                drone(i,drone,block,t);
            }
        } finally {
            g.flush();
            g.disableScissor();
            out=null;
            pose=null;
            art=null;
        }
    }

    void close() {
        mesh=null;
        for (var drone:drones) drone.target=-1;
    }

    private void background(int x,int y,int w,int h,float slope) {
        art.glow(cx,cy,s*(mesh.radius+7),s*mesh.frameHeight*.5f,0x7438689a);
        for (int i=1;i<12;i++) {
            float t=i/12f;
            art.rect(x+w*t,y,.5f,h,0x1428adcb);
            art.rect(x,y+h*t,w,.5f,0x1428adcb);
        }
        float floor=cy-mesh.height*.5f*yy;
        art.glow(cx,floor,(mesh.radius+6)*s,((mesh.radius+2)*slope+2)*s,0xd7050f1d);
        for (int i=0;i<3;i++) {
            float r=s*(mesh.radius+1.5f+i*1.6f);
            art.ring(cx,floor,r,r*slope,.7f,0,0x634d95ba,0,1);
        }
        float ticks=(mesh.radius+3.1f)*s;
        for (int i=0;i<16;i++)
            art.ring(cx,floor,ticks,ticks*slope,1.4f,0,0x9456d1ed,i/16f+time*.008f,.025f);
    }

    private void hull(int sx,int sy,int sz,boolean online,ClientReactorCharge.Reading charge) {
        // The three visible faces share the corner nearest the camera.
        float ax=-sx*xx, ay=-sx*xy, by=-sy*yy, dx=-sz*zx, dy=-sz*zy;
        float ox=cx-(ax+dx)*.5f, oy=cy-(ay+by+dy)*.5f;
        int visible=(abs(zx*yy)>.04f?X:0)|(abs(xx*zy-xy*zx)>.04f?Y:0)|(abs(xx*yy)>.04f?Z:0);
        float sideLight=charge==null?.56f:.45f+.32f*abs(zx/s);
        float frontLight=charge==null?.82f:.56f+.38f*abs(xx/s);
        for (int i=0;i<mesh.size;i++) {
            if (i==mesh.center) core(online,charge);
            int entry=mesh.order[i], id=entry>>>5;
            if ((entry&visible)==0) continue;
            Part part=mesh.parts.get(id);
            float x=ox+xx*part.x()+zx*part.z();
            float y=oy+xy*part.x()+yy*(part.y()-mesh.centerY)+zy*part.z();
            if (x<clipL || x>clipR || y<clipT || y>clipB) continue;
            boolean ghost=(entry&GHOST)!=0;
            int rgb=mesh.tint[id];
            boolean lamp=(entry&LAMP)!=0;
            float light=1f-((id*71)&7)*.012f;
            if (charge!=null && !ghost) {
                // Reflected light from the two coils travels across the metal as the camera turns.
                float reflection=1-abs(yy*(part.y()-mesh.coreY)+xy*part.x()+zy*part.z())/(s*18);
                if (reflection>0 && !lamp) rgb=ClientHubReactorAtlas.mix(rgb,part.side()==1?0xfffc9847:0xff49dfff,
                        reflection*charge.intensity()*.28f);
                if (lamp) rgb=ClientHubReactorAtlas.mix(0xff47617b,rgb,.4f+.6f*charge.intensity());
            }
            if ((entry&visible&X)!=0) face(x,y,0,by,dx,dy,ghost?0x0d34ace4:shade(rgb,lamp?1f:light*sideLight));
            if ((entry&visible&Y)!=0) face(x,y,ax,ay,dx,dy,ghost?0x144dbff7:shade(rgb,light*(sy>0?1f:.46f)));
            if ((entry&visible&Z)!=0) face(x,y,ax,ay,0,by,ghost?0x1134ace4:shade(rgb,lamp?1f:light*frontLight));
            if (ghost) {
                // Trace ridges, not every interior seam in the scaffold.
                if ((entry&(X|Y))==(X|Y)) line(x,y,x+dx,y+dy,.56f,0x864ed8ff);
                if ((entry&(Y|Z))==(Y|Z)) line(x,y,x+ax,y+ay,.56f,0x864ed8ff);
                if ((entry&(X|Z))==(X|Z)) line(x,y,x,y+by,.5f,0x604ed8ff);
            } else if (lamp && (charge==null || charge.live())) {
                lamp(x+(ax+dx)*.5f,y+(ay+by+dy)*.5f,rgb&0xffffff);
            } else if (charge!=null && sy>0 && (entry&visible&Y)!=0) {
                if ((entry&visible&X)!=0) line(x,y,x+dx,y+dy,.32f,0x68d5edff);
                if ((entry&visible&Z)!=0) line(x,y,x+ax,y+ay,.32f,0x68d5edff);
            }
        }
        if (mesh.center==mesh.size) core(online,charge);
    }

    private void core(boolean online,ClientReactorCharge.Reading charge) {
        if (charge!=null) ClientReactorCharge.core(art,charge,cx,cy+yy*(mesh.coreY-mesh.centerY),s,xx,xy,yy,zx,zy,time);
        else if (online) plasma();
    }

    // At miniature scale four facets are enough for the bloom of each lamp.
    private void lamp(float x,float y,int rgb) {
        int step=s<3?2:1;
        float radius=(step==2?2.2f:2.7f)*s;
        int center=rgb|0x53000000;
        for (int j=0;j<8;j+=step) {
            vertex(x,y,center);
            vertex(x+radius*OCTAGON[j+step],y-radius*OCTAGON[j+step+2],rgb);
            vertex(x+radius*OCTAGON[j],y-radius*OCTAGON[j+2],rgb);
            vertex(x,y,center);
        }
    }

    private void plasma() {
        boolean aurora=mesh.height==HubReactorAurora.HEIGHT;
        float u=s*(aurora?1.46f:1f);
        float y=cy+yy*(mesh.coreY-mesh.centerY);
        float pulse=1+.07f*(float)sin(time*2.4f);
        art.glow(cx,y,11*u,10*u,0xcc177dff);
        art.rect(cx-u*.34f,y+yy*(aurora?12.5f:8.6f),u*.68f,-yy*(aurora?24:17.2f),0xff8efcff);
        if (aurora) for (int dir=-1;dir<=1;dir+=2) {
            float dx=xx*dir*11.5f,dy=xy*dir*11.5f;
            int tint=dir<0?0xff46dcff:0xffffae63;
            line(cx,y,cx+dx,y+dy,u*.41f,tint);
            float flight=1-(time*.94f)%1;
            art.glow(cx+dx*flight,y+dy*flight,u*1.1f,u*1.1f,tint);
        }
        for (int i=-1;i<=1;i++) {
            float shift=time*(.33f+i*.12f)+i*.28f;
            float tilt=i*.72f+(aurora?.12f*(float)sin(time*.8f+i):0);
            art.ring(cx,y,6.6f*u,1.8f*u,u*.19f,tilt,0xb660caff,0,1);
            art.ring(cx,y,6.6f*u,1.8f*u,u*.3f,tilt,0xffe6ffff,shift,.15f);
            if (aurora) art.ring(cx,y,6.6f*u,1.8f*u,u*.33f,tilt,0xffffbd72,shift+.5f,.14f);
        }
        art.glow(cx,y,6*u*pulse,6*u*pulse,0xff34ddff);
        if (aurora) art.glow(cx+xx*2.8f,y+xy*2.8f,3.8f*u,4.2f*u,0xffff943a);
        art.glow(cx,y,4*u,4*u,0xfff5ffff);
        art.ring(cx,y,1.94f*u*pulse,1.94f*u*pulse,2.4f*u,0,0xffffffff,0,1);
    }

    private static int shade(int rgb,float k) {
        return 0xff000000 | (int)((rgb>>16&255)*k)<<16 | (int)((rgb>>8&255)*k)<<8 | (int)((rgb&255)*k);
    }

    private void vertex(float x,float y,int c) { out.vertex(pose,x,y,0).color(c).endVertex(); }

    private void face(float x,float y,float a,float b,float c,float d,int color) {
        boolean reverse=a*d>b*c;
        vertex(x,y,color);
        vertex(x+(reverse?c:a),y+(reverse?d:b),color);
        vertex(x+a+c,y+b+d,color);
        vertex(x+(reverse?a:c),y+(reverse?b:d),color);
    }

    private void line(float ax,float ay,float bx,float by,float width,int color) {
        float u=bx-ax,v=by-ay;
        float k=width/(float)sqrt(u*u+v*v+.0001f);
        face(ax-v*k*.5f,ay+u*k*.5f,u,v,v*k,-u*k,color);
    }

    /** A target change moves the existing drone from its last interpolated position. */
    private static final class Drone {
        private int target=-1;
        private long since;
        private float startX,startY,startZ,x,y,z;

        // Use the tape clock, even for interpolation. Seeking to the same millisecond always
        // lands on the same point along the flight, regardless of speed or render frequency.
        float replay(HubReactorReplay tape,int lane,List<Part> parts,Part block,int elapsed) {
            int start=tape.targetStart(lane,elapsed);
            int previous=start==0?-1:tape.at(start-1).targets().get(lane);
            Part from=previous<0?block:parts.get(previous);
            startX=from.x();
            startY=from.y();
            startZ=from.z();
            float flight=max(1,min(350,(tape.targetEnd(lane,elapsed)-start)*.67f));
            return interpolate(block,previous<0?1:min(1,(elapsed-start)/flight));
        }

        float move(int id,Part block,long now) {
            if (target!=id) {
                startX=target<0?block.x():x;
                startY=target<0?block.y():y;
                startZ=target<0?block.z():z;
                since=target<0?now-350:now;
                target=id;
            }
            return interpolate(block,max(0,min(1,(now-since)/350f)));
        }

        private float interpolate(Part block,float t) {
            t=t*t*(3-2*t);
            x=startX+(block.x()-startX)*t;
            y=startY+(block.y()-startY)*t;
            z=startZ+(block.z()-startZ)*t;
            return t;
        }
    }

    private void drone(int i,Drone d,Part block,float t) {
        float phase=time*4.5f+i*2.6f;
        float bx=cx+xx*block.x()+zx*block.z();
        float by=cy+xy*block.x()+yy*(block.y()-mesh.centerY)+zy*block.z();
        float dx=cx+xx*d.x+zx*d.z+s*((i%2==0?-1:1)*1.3f+.55f*(float)cos(phase));
        float dy=cy+xy*d.x+yy*(d.y-mesh.centerY)+zy*d.z-s*(3.25f+5*t*(1-t)+.3f*(float)sin(phase));
        int lamp=block.side()==1?0xffffc674:0xff6bf4ff;
        float k=max(.7f,min(1.7f,s/3.6f));
        if (t>.91f) {
            line(dx,dy,bx,by,2.8f*k,0x8531c5ff);
            line(dx,dy,bx,by,k,0xffefffff);
            art.glow(bx,by,2.2f*s,2.2f*s,0xcd31bfff);
            art.rect(bx-k,by-k,2*k,2*k,0xffffffff);
            for (int j=0;j<6;j++) {
                float f=(time*4+j*.17f)%1;
                float tx=(float)cos(i+j*3.6)*f*6*k, ty=(-7+4*f)*f*k;
                art.rect(bx+tx,by+ty,k,k,j%2==0?lamp:0xffffffff);
            }
        }
        art.glow(dx,dy,11*k,8*k,0x9c041124);
        art.rect(dx-5*k,dy-k,10*k,2*k,0xff1d283c);
        for (int side=-1;side<=1;side+=2) {
            float x=dx+side*4.7f*k;
            art.rect(x-1.42f*k,dy-1.8f*k,2.84f*k,3.8f*k,0xff2e4862);
            art.rect(x-1.15f*k,dy-1.8f*k,2.3f*k,1.35f*k,0xffbddeef);
            art.rect(x-k,dy+1.6f*k,2*k,k,lamp);
            art.glow(x,dy+2.6f*k,1.6f*k,2.8f*k,lamp);
        }
        art.rect(dx-3*k,dy-2.5f*k,6*k,5*k,0xff142035);
        art.rect(dx-2.7f*k,dy-2.3f*k,5.4f*k,2*k,0xffe1f3ff);
        art.rect(dx-1.6f*k,dy+.3f*k,3.2f*k,1.2f*k,lamp);
    }
}
