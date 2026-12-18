package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubUmbraEvent;
import Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.View;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.*;
import static Crazer.cubeofinterest.cointcoregto.client.ParallaxVisuals.*;

/** Draw in world space with the same depth-tested buffers as the portal. */
final class ClientUmbraScene {
    private static final float TAU=(float)(2*Math.PI);
    private static final int SKY=0x9fffff, ICE=0xeaffff, PINK=0xff87ea, VIOLET=0x9861ff, GOLDEN=0xffb338;
    private static final RenderType ROCK=RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath("cointcoregto","textures/parallax/white.png"));
    private static final RenderType FX=RenderType.entityTranslucentEmissive(ResourceLocation.fromNamespaceAndPath("cointcoregto","textures/parallax/glare.png"));
    private final MultiBufferSource.BufferSource buf;
    private final PoseStack pose;
    private final Quaternionf camera;
    private final Matrix4f sprite=new Matrix4f();
    private ClientUmbraScene(RenderLevelStageEvent event,MultiBufferSource.BufferSource source) {
        buf=source;
        pose=event.getPoseStack();
        camera=event.getCamera().rotation();
        var eye=event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-eye.x,-eye.y,-eye.z);
    }
    private static float cos(double a){return (float)Math.cos(a);}
    private static float sin(double a){return (float)Math.sin(a);}
    private static float limit(float f){return Math.max(0,Math.min(1,f));}
    private static float ease(float f){f=limit(f);return f*f*(3-2*f);}
    private void light(VertexConsumer b,float x,float y,float z,float radius,int color,float strength) {
        if(strength<=0 || radius<=0)return;
        sprite.set(pose.last().pose()).translate(x,y,z).rotate(camera);
        flare(b,sprite,0,0,0,radius,color,(int)(limit(strength)*255));
    }
    private void ring(VertexConsumer b,float y,float r,float turn,float pitch,float width,int color,float alpha) {
        for(int i=0;i<136;i++) {
            float a=turn+i*TAU/136;
            float w=i%17==0?width*1.95f:width;
            light(b,r*cos(a),y+r*sin(a)*sin(pitch),r*sin(a)*cos(pitch),w,color,alpha*(i%17<2?1:.66f));
        }
    }

    static boolean goldVisible(View s,long now) {
        return s!=null && s.kind()==GOLD && ClientHubUmbraEvent.age(now)>=0;
    }
    static float veinScale(View s,long now) {
        if(s==null)return 1;
        float age=ClientHubUmbraEvent.age(now);
        if(s.kind()==EVAC)return 1-ease((age-36500)/16400);
        if(s.kind()==HEART)return 1-ease((age+200)/1450);
        return 1;
    }
    static void station(RenderLevelStageEvent e,MultiBufferSource.BufferSource b,BlockPos from,float t) {
        if(from.distToCenterSqr(e.getCamera().getPosition())>256*256)return;
        var scene=new ClientUmbraScene(e,b);
        try {
            scene.pose.translate(from.getX()+.5,from.getY()+12.4,from.getZ()+.5);
            var fx=b.getBuffer(FX);
            for(int i=0;i<3;i++) {
                float u=limit((t-i*.44f)/4.3f);
                if(u>0 && u<1)scene.ring(fx,7*u,6+u*24,t,.08f*i,.7f+u*.88f,i==0?SKY:VIOLET,1-u);
            }
            scene.light(fx,0,0,0,22,SKY,1-ease(t/2));
        } finally {scene.pose.popPose();b.endBatch();}
    }
    static void island(RenderLevelStageEvent e,MultiBufferSource.BufferSource b,View v,long now) {
        int age=ClientHubUmbraEvent.age(now);
        if(age<0 || v.kind()==NONE || v.kind()==TRANSFER)return;
        var scene=new ClientUmbraScene(e,b);
        try {
            float t=age*.001f;
            switch(v.kind()) {
                case HEART -> scene.heart(t,v.progress()*.001f,ClientHubRhythm.flash(now));
                case RAIN,STORM -> scene.drops(v,age,t);
                case COLLAPSE -> scene.pull(t,v.progress()*.001f);
                case GOLD -> scene.gold(t,v.progress()*.001f);
                case ECLIPSE -> scene.eclipse(t);
                case EVAC -> scene.evac(t);
                default -> {}
            }
        }finally{scene.pose.popPose(); b.endBatch();}
    }

    // Octagonal split crystal with a beveled belt, alternating facets and luminous veins.
    private void jewel(VertexConsumer b,float x,float y,float z,float h,float r,float spin,boolean gold,float damage) {
        var m=pose.last().pose();
        for(int i=0;i<8;i++){
            float a=spin+TAU*i/8,d=a+TAU/8;
            float gap=damage*damage*.09f*r*(1+i%3);
            float X=x+cos(a+.39f)*gap,Z=z+sin(a+.39f)*gap;
            float x0=X+r*cos(a),z0=Z+r*sin(a),x1=X+r*cos(d),z1=Z+r*sin(d);
            float ly=y-h*(.26f+.08f*(i%3)),ry=y-h*(.26f+.08f*((i+1)%8%3));
            float top=y+h*.34f, my=y+(.11f*i% .25f-.12f)*h;
            int color=gold?(i%2==0?0xffd849:0xfb7b19):switch(i%4){
                case 0->0x71f6ff;case 1->0x608eff;case 2->0xca67ff;default->0x8946fc;};
            int dark=gold?0x992f09:0x250e5c,shine=gold?0xfff3ac:0xc2ffff;
            int line=damage>(i%4)*.23f+.05f?0xfff5ab:color;
            face(b,m,x0,ly,z0,dark,x1,ry,z1,color,x1,my,z1,dark,x0,top,z0,color);
            face(b,m,x0,top,z0,dark,x1,my,z1,color,x1,top,z1,shine,x0,top,z0,dark);
            face(b,m,x0,top,z0,color,x1,top,z1,shine,X,y+h,Z,ICE,X,y+h,Z,ICE);
            face(b,m,x0,ly,z0,color,x1,ry,z1,dark,X,y-h,Z,shine,X,y-h,Z,shine);
            // Narrow facets are physically offset from the face to avoid depth fighting.
            float bx=x0+.016f*r*cos(a),bz=z0+.016f*r*sin(a);
            float ex=bx+.055f*(x1-x0),ez=bz+.055f*(z1-z0);
            face(b,m,bx,ly,bz,line,ex,ly,ez,dark,ex,top,ez,color,bx,top,bz,shine);
        }
    }
    private static void face(VertexConsumer b,Matrix4f m,float x,float y,float z,int c,float xx,float yy,float zz,int cc,
                             float u,float v,float w,int q,float dx,float dy,float dz,int dc){
        vertex(b,m,x,y,z,0,0,c,255);vertex(b,m,xx,yy,zz,0,0,cc,255);
        vertex(b,m,u,v,w,0,0,q,255);vertex(b,m,dx,dy,dz,0,0,dc,255);
    }

    // Narrow, continuous strips for the cores of the electrical discharges.
    private void filament(VertexConsumer b,float x,float y,float z,float X,float Y,float Z,
                          float dx,float dy,float dz,int color) {
        face(b,pose.last().pose(),x-dx,y-dy,z-dz,color,x+dx,y+dy,z+dz,ICE,
                X+dx,Y+dy,Z+dz,ICE,X-dx,Y-dy,Z-dz,color);
    }

    private void fracture(VertexConsumer b,float spin,float size,float damage) {
        for(int i=0;i<8;i++){
            float a=spin+(i+.5f)*TAU/8, dx=-sin(a), dz=cos(a);
            float r=size*(3.32f+damage*damage*.09f*3.54f*(1+i%3));
            float px=0,py=0,pz=0;
            int count=(int)(16*limit(damage*1.65f-i*.095f));
            for(int j=0;j<count;j++){
                float bend=(sin(j*2.7+i)*.3f+sin(j*.8+i)*.48f)*size;
                float x=r*cos(a)+dx*bend, y=(2.72f-j*.31f)*size, z=r*sin(a)+dz*bend;
                if(j>0){
                    float w=(.021f+.036f*damage)*size;
                    filament(b,px,py,pz,x,y,z,dx*w,0,dz*w,GOLDEN);
                    if(j%5==1){
                        float branch=bend>0?-.63f:.63f;
                        filament(b,x,y,z,x+dx*branch*size,y-.38f*size,z+dz*branch*size,
                                dx*w*.4f,0,dz*w*.4f,GOLDEN);
                    }
                }
                px=x;py=y;pz=z;
            }
        }
    }

    private void heart(float t,float damage,float beat){
        float arrive=ease(t/2.5f),out=limit((t-55.6f)/4.4f);
        boolean success=damage>=1;
        float size=arrive*(1-ease(out*(success?5:1)))*(1+.035f*beat);
        pose.translate(8.5,92.4+sin(t*1.7)*.32+(1-arrive)*19+(success?0:out*20),-2.5-(1-arrive)*34);
        float spin=t*.38f+.16f*sin(t*1.3);
        var b=buf.getBuffer(ROCK);
        if(size>.01f) {
            jewel(b,0,0,0,8.35f*size,3.54f*size,spin,false,damage);
            fracture(b,spin,size,damage);
            for(int i=0;i<10;i++){
                float a=i*TAU/10-t*.62f;
                jewel(b,cos(a)*6.7f*size,3*sin(a+.45)*size,sin(a)*6.7f*size,(i%2==0?1.32f:.61f)*size,
                        .32f*size,a,false,0);
            }
        }
        if(out>0 && success) {
            for(int i=0;i<180;i++){
                float a=i*2.4f,r=(3+22*(float)Math.sqrt(out))*(.5f+.5f*sin(i*.36f)*sin(i*.36f));
                float h=(.08f+.42f*(i%7)/7)*(1-out);
                jewel(b,r*cos(a),sin(i*1.48)*(5+out*14)-out*out*10,r*sin(a),h,h*.35f,t*5+i,i%6==0,0);
            }
        }
        var fx=buf.getBuffer(FX);
        if(size>0) {
            ring(fx,0,6.7f*size,-t*.62f,.48f,.34f,SKY,.86f);
            ring(fx,0,7.8f*size,t*.45f,-.5f,.28f,PINK,.68f);
            ring(fx,-7.2f,3.5f+14*(1-beat),t,.025f,.84f,ICE,beat*.88f);
            light(fx,0,0,0,22*size,VIOLET,.66f);
            light(fx,0,-8.25f*size,0,5+2*beat,SKY,.83f);
            light(fx,0,0,0,8*size,GOLDEN,damage);
        }
        if(out>0 && success) {
            light(fx,0,0,0,35,ICE,1-ease(out*2.2f));
            for(int i=0;i<360;i++){
                float a=i*2.4f,r=(2+30*(float)Math.sqrt(out))*(.32f+.68f*(i%13)/13);
                light(fx,cos(a)*r,sin(i*1.61)*(4+out*14)-out*out*11,sin(a)*r,.78f,i%4==0?GOLDEN:SKY,1-out);
            }
            ring(fx,-4,36*out,t,.18f,1.3f,VIOLET,1-out);
        }
    }

    private void drops(View v,int age,float t){
        if(!v.canCollect())return;
        boolean rain=v.kind()==RAIN;
        for(int pass=0;pass<2;pass++){
            var b=buf.getBuffer(pass==0?ROCK:FX);
            for(int i=0;i<HubUmbraEvent.DROPS;i++) {
                if((v.mask() & (1<<i))!=0)continue;
                var d=HubUmbraEvent.drop(v.kind(),age,i);
                if(d==null)continue;
                float x=(float)d.x(),y=(float)d.y(),z=(float)d.z();
                if(pass==0)jewel(b,x,y,z,.39f,.17f,t*2+i,false,0);
                else {
                    light(b,x,y,z,1.1f,SKY,.86f);
                    for(int j=0;j<20;j++){
                        float a=t*3+i+j*.26f,u=j/20f;
                        if(rain)light(b,x,y+.25f+u*(y>82?3:1),z,.27f*(1-u),SKY,1-u);
                        else light(b,x+cos(a)*.35f,y-2.6f*u,z+sin(a)*.35f,.2f,VIOLET,1-u);
                    }
                }
            }
        }
    }

    private void pull(float t,float progress){
        pose.translate(8.5,87,-3);
        var b=buf.getBuffer(FX);
        int color=progress>=1?SKY:0xff5286;
        for(int j=0;j<3;j++)
            ring(b,0,1.9f+j*.52f,t*(j+1)*.52f,1.5f+.42f*sin(t+j),.24f,color,.9f);
        for(int i=0;i<27;i++)for(int j=0;j<16;j++){
            float u=(i*.618f+t*.42f+1-j*.009f)%1;
            float a=i*2.4f+5*u,r=2+16*(1-u)*(1-u);
            light(b,r*cos(a),sin(a+i)*r*.34f,r*sin(a),.31f,color,
                    sin(u*Math.PI)*(1-j/16f)*(1-progress));
        }
        light(b,0,0,0,7,color,.72f);
    }

    private void gold(float t,float progress){
        pose.translate(8.5,86.2+.22*sin(t*2),4.5);
        var b=buf.getBuffer(ROCK);
        jewel(b,0,0,0,4,1.58f,t*.7f,true,progress);
        var fx=buf.getBuffer(FX);
        for(int i=0;i<3;i++)ring(fx,-1.7f+1.7f*i,2+i*.46f,t,.51f*sin(i+t),.15f,GOLDEN,.88f);
        for(int i=0;i<113;i++){
            float a=i*2.39f+t,u=(i*.618f+t*.27f)%1,r=1.6f+u;
            light(fx,cos(a)*r,-4+u*8,sin(a)*r,.23f,i%3==0?ICE:GOLDEN,sin(u*Math.PI));
        }
        light(fx,0,0,0,8,GOLDEN,.8f);
    }

    private void eclipse(float t){
        var b=buf.getBuffer(FX);
        for(var p:Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat.VEINS) {
            float x=p.getX()+.5f,y=p.getY()+1.1f,z=p.getZ()+.5f;
            light(b,x,y+.47f,z,3.8f,SKY,1);
            for(int i=0;i<34;i++){
                float a=i*TAU/34+t,u=(i*.618f+t*.31f)%1;
                light(b,x+.91f*cos(a),y,z+.91f*sin(a),.19f,ICE,.88f);
                light(b,x+.56f*cos(a),y+5*u,z+.56f*sin(a),.22f,SKY,1-u);
            }
        }
    }

    private void evac(float t){
        float intensity=ease(t/57f);
        // Fractures propagate along fixed branches, without per-frame random flicker.
        for(int pass=0;pass<2;pass++){
            var glow=buf.getBuffer(pass==0?ROCK:FX);
            for(int i=0;i<12;i++){
                float a=i*2.4f,rise=ease((t-i*3.9f)/9);
                float dx=cos(a),dy=sin(a),px=0,py=0,pz=0;
                int color=i%2==0?PINK:SKY;
                for(int j=0;j<42*rise;j++){
                    float u=j/42f,r=9+u*36,offset=sin(j*.77+i)*1.18f+sin(j*2.46+i)*.69f;
                    float x=8.5f+r*dx-offset*dy,y=103+r*dy+offset*dx,z=-31+u*i;
                    float w=(.11f+.045f*sin(j+i+t))*(1-u*.86f);
                    if(pass==1)light(glow,x,y,z,1.9f,color,.7f);
                    else if(j>0){
                        filament(glow,px,py,pz,x,y,z,-dy*w,dx*w,0,color);
                        if(j%6==1){
                            float branch=sin(i*4+j)*5;
                            filament(glow,x,y,z,x+2*dx-branch*dy,y+2*dy+branch*dx,z,
                                    -dy*w*.47f,dx*w*.47f,0,VIOLET);
                        }
                    }
                    px=x;py=y;pz=z;
                }
            }
        }
        var b=buf.getBuffer(FX);
        for(int i=0;i<7;i++){
            float z=5+(t*4+i*2.5f)%17.5f;
            for(int j=-7;j<=7;j++)
                light(b,8.5f+j*.11f,81.11f,z-.09f*Math.abs(j),.25f,SKY,.95f);
        }
        pose.translate(8.5,81,22.5);
        for(int i=0;i<6;i++) {
            float p=(t*.47f+i/6f)%1;
            ring(b,p*(4.5f+6*intensity),.76f+1.48f*(1-p)+intensity*p,t,0,.24f,
                    i%2==0?SKY:VIOLET,1-p);
        }
        for(int i=0;i<260;i++){
            float u=(t*.42f+i*.618f)%1,a=i*TAU/5+u*5+t,r=(1-u)*3+.4f;
            light(b,r*cos(a),u*(9+14*intensity),r*sin(a),.41f,i%2==0?PINK:ICE,1-u);
        }
        light(b,0,1.5f,0,5+3*intensity,SKY,.83f);
    }
}
