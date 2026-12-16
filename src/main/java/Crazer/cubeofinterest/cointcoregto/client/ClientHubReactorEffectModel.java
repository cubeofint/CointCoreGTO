package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorEffects.Layer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;

import static net.minecraft.util.Mth.cos;
import static net.minecraft.util.Mth.sin;

/** Shared 3D geometry for the workbench, local preview and public scene. All dimensions in radii. */
final class ClientHubReactorEffectModel {
    static final float TAU=(float)(Math.PI*2);
    private final PoseStack pose;
    private final VertexConsumer mesh;
    private int n,rgb,hot,dark;
    private float t;

    ClientHubReactorEffectModel(PoseStack pose,VertexConsumer mesh) {
        this.pose=pose;
        this.mesh=mesh;
    }

    private static int tint(int c,float a) {
        return (c&0xffffff) | ((int)(255*Mth.clamp(a,0,1))<<24);
    }
    private static int mix(int a,int b,float f) {
        int u=(int)(256*Mth.clamp(f,0,1)),v=256-u;
        return 0xff000000 | ((((a&0xff00ff)*v+(b&0xff00ff)*u)>>>8)&0xff00ff)
                | ((((a&0xff00)*v+(b&0xff00)*u)>>>8)&0xff00);
    }
    private void v(float x,float y,float z,int color) {
        mesh.vertex(pose.last().pose(),x,y,z).color(color).endVertex();
    }

    // Ribbon on an XZ annulus, or a tube with different colours on each edge.
    private void strip(float a,float b,float r,float y,float r2,float y2,int c,int d) {
        float x=cos(a),z=sin(a),u=cos(b),w=sin(b);
        v(x*r,y,z*r,c);v(u*r,y,w*r,c);v(u*r2,y2,w*r2,d);v(x*r2,y2,z*r2,d);
    }
    private void ring(float r,float y,float outer,float y2,int c,int d) {
        for(int i=0;i<n;i++) strip(i*TAU/n,(i+1)*TAU/n,r,y,outer,y2,c,d);
    }
    private void orbit(float r,int c,float turn,int count,float width) {
        for (int i=0;i<n;i++) {
            float a=turn+i*TAU/n;
            float k=1-(i*count%n)/(float)n;
            int color=tint(mix(c,0xffffff,k*k),.26f+.74f*k);
            strip(a,a+TAU/n,r-width,0,r+width,0,color,color);
            strip(a,a+TAU/n,r,-width,r,width,color,color);
            if (i%(n/count)==0) {
                float x=r*cos(a),z=r*sin(a);
                dot(x,0,z,2.1f*width,hot);
            }
        }
    }

    void dot(float x,float y,float z,float s,int c) {
        v(x-s,y,z-s,c);v(x+s,y,z-s,c);v(x+s,y,z+s,c);v(x-s,y,z+s,c);
        v(x-s,y-s,z,c);v(x+s,y-s,z,c);v(x+s,y+s,z,c);v(x-s,y+s,z,c);
        v(x,y-s,z-s,c);v(x,y-s,z+s,c);v(x,y+s,z+s,c);v(x,y+s,z-s,c);
    }

    void effect(Layer layer,float seconds,int detail) {
        rgb=0xff000000|layer.color();
        hot=mix(rgb,0xffffff,.75f);
        dark=mix(0xff020417,rgb,.17f);
        t=seconds*layer.speed()*.1f;
        n=detail==2?48:detail==1?24:12;
        pose.pushPose();
        float s=layer.radius();
        pose.scale(s,s,s);
        switch (layer.style()) {
            case STAR -> star();
            case PLANET -> planet();
            case GATE -> gate();
            case BEAM -> beam();
            case HOLE -> hole();
        }
        pose.popPose();
    }

    private enum Surface { PLASMA, OCEAN, SHADOW, NORMAL, EXPERT }
    private void sphere(float radius,Surface surface) {
        int step=(surface==Surface.NORMAL || surface==Surface.EXPERT) ? n/2 : n==48?16:n==24?8:4;
        for(int j=0;j<step;j++) {
            float a=(j/(float)step-.5f)*TAU*.5f,b=a+TAU*.5f/step;
            for(int i=0;i<n;i++) {
                float u=i*TAU/n,w=(i+1)*TAU/n;
                point(a,u,radius,surface);point(a,w,radius,surface);
                point(b,w,radius,surface);point(b,u,radius,surface);
            }
        }
    }
    private void point(float a,float b,float radius,Surface surface) {
        float x=cos(a)*cos(b),z=cos(a)*sin(b),y=sin(a);
        int color=0xff01020a;
        if (surface==Surface.PLASMA) {
            float curl=sin(5*x+3*y-t*.8f)+.6f*cos(8*z-t);
            float stripe=sin(4*y-5*z+2*curl+t*1.6f);
            float fire=1-Math.abs(.65f*stripe+.35f*sin(8*x+7*y+curl+t*2));
            radius*=1+.033f*stripe+.034f*curl;
            color=mix(mix(dark,rgb,.4f+.6f*fire),0xfffff8dd,fire*fire*fire);
        } else if (surface==Surface.NORMAL || surface==Surface.EXPERT) {
            float field=sin(7*x+3*y+cos(8*z))*cos(6*y-3*z)+.46f*sin(15*z-8*x+cos(4*y));
            if (surface==Surface.EXPERT) {
                float seam=Mth.clamp(1.05f-Math.abs(field)*3.1f,0,1);
                color=mix(mix(0xff331831,0xffd9400a,.65f+field),0xffffa82e,seam);
                color=mix(color,0xfffff0ba,seam*seam*seam);
            } else {
                color=mix(0xff124ab4,0xff1ae3ef,.6f+field);
                if (field>.24f) color=mix(0xff11a187,0xffbef182,field-.24f);
                float cloud=sin(18*y+7*x+3*z+2*field);
                color=mix(color,0xffe6faff,Math.max((cloud-.57f)*1.8f,(Math.abs(y)-.8f)*5));
            }
            color=mix(0xff061126,color,.68f+.36f*y-.26f*x);
        } else if (surface==Surface.OCEAN) {
            float noise=sin(5*y+2*z+cos(x*9))*cos(6*x-z*4)+.44f*cos(10*z+sin(11*y));
            float light=.48f+.43f*y-.22f*x;
            float land=Mth.clamp(3*noise+.12f,0,1);
            color=mix(dark,mix(rgb,hot,.19f*land),.2f+.26f*light+land*.52f);
            color=tint(color,.67f+.21f*land);
        }
        v(x*radius,y*radius,z*radius,color);
    }

    // Two floor projectors and a descending magnetic sleeve. All movement is cosmetic.
    void lift(boolean expert, float seconds, float ride, boolean near) {
        t=seconds;
        n=near ? 48 : 24;
        rgb=expert ? 0xffff962a : 0xff23deff;
        hot=mix(rgb,0xffffff,.75f);
        float speed=ride*ride, cycle=t*.63f+speed*3.5f;
        ring(2.62f,.04f,2.7f,.04f,rgb,hot);
        ring(2.70f,.04f,2.98f,.04f,tint(rgb,.72f),tint(rgb,0));
        ring(2.68f,.03f,2.68f,.45f+ride,tint(rgb,.35f),tint(rgb,0));
        for (int i=0;i<6;i++) {
            float a=cycle+i*TAU/6;
            strip(a,a+.39f,2.8f,.05f,2.94f,.05f,hot,rgb);
        }
        float boarding=Mth.clamp(ride*3f,0f,1f);
        boarding=boarding*boarding*(3-2*boarding);
        float lift=3.0f+.11f*sin(1.8f*t)+boarding*.63f;
        ring(1.6f,.04f,.36f,lift-.48f,tint(rgb,0),tint(rgb,.19f));
        pose.pushPose();
        pose.translate(0,lift,0);
        float scale=1-.34f*boarding;
        pose.scale(scale,scale,scale);
        pose.mulPose(Axis.ZP.rotation(expert ? .31f : -.21f));
        pose.mulPose(Axis.XP.rotation(.21f));
        pose.mulPose(Axis.YP.rotation(-cycle*.63f));
        sphere(1.08f,expert ? Surface.EXPERT : Surface.NORMAL);
        if (expert) {
            ring(1.26f,0,1.52f,0,tint(rgb,.33f),hot);
            ring(1.55f,0,1.76f,0,rgb,tint(rgb,.1f));
        }
        orbit(1.83f,rgb,cycle*1.6f,expert ? 2 : 3,.018f);
        float y=1.054f*sin(cycle*1.6f), r=(float)Math.sqrt(1.19f-y*y);
        ring(r,y-.015f,r,y+.015f,hot,hot);
        pose.popPose();
        if (ride<=0) return;
        for(int i=0;i<4;i++) {
            float wave=(cycle+i*.25f)%1f;
            float h=.06f+5.8f*(1-wave);
            ring(3.1f,h,3.1f,h+.065f,hot,rgb);
            ring(3.1f,h+.06f,3.1f,h+.38f,tint(rgb,.6f),tint(rgb,0));
        }
        for (int i=0;i<40;i++) {
            float a=i*TAU/40;
            float h=5.8f*(1-(i*.371f+cycle*(1+(i%3)*.25f))%1);
            strip(a,a+.012f,3.01f,h,3.01f,h+.35f+speed*1.2f,hot,tint(rgb,0));
        }
    }

    private void star() {
        pose.mulPose(Axis.YP.rotation(t*.32f));
        sphere(.53f+.025f*sin(t*3),Surface.PLASMA);
        for (int i=0;i<3;i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(i*1.04f+.38f));
            pose.mulPose(Axis.XP.rotation(.61f*sin(t*.4f+i*2)));
            orbit(.78f+i*.105f,i==0?hot:rgb,(i%2==0?1:-1)*t*(1+.32f*i),2,.014f);
            for (int j=0;j<n;j++) {
                float a=j*TAU/n;
                float r=.66f+.18f*floatPow(sin(a*3+2*t+i));
                strip(a,a+TAU/n,.49f,0,r,0,tint(rgb,.57f),tint(rgb,0));
            }
            pose.popPose();
        }
    }
    private static float floatPow(float f) { float d=f*f;return d*d*d; }

    private void planet() {
        pose.mulPose(Axis.ZP.rotation(-.31f));
        pose.mulPose(Axis.YP.rotation(t*.34f));
        sphere(.68f,Surface.OCEAN);
        int grid=tint(hot,.65f);
        for (int j=-3;j<=3;j++) {
            float a=TAU*j/16;
            ring(.685f*cos(a),.685f*sin(a)-.004f,.685f*cos(a),.685f*sin(a)+.004f,grid,grid);
        }
        for (int i=0;i<(n==12?3:6);i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i*TAU/12));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            ring(.681f,0,.689f,0,tint(hot,.44f),tint(hot,.44f));
            pose.popPose();
        }
        ring(.76f,0,.95f,0,tint(rgb,.67f),tint(rgb,.08f));
        orbit(.99f,rgb,-t,3,.011f);
        float y=.65f*sin(.85f*t),r=(float)Math.sqrt(.48f-y*y);
        ring(r,y-.014f,r,y+.014f,hot,hot);
    }

    private void gate() {
        pose.mulPose(Axis.XP.rotationDegrees(90));
        for (int j=0;j<9;j++) {
            float r=j*.09f;
            for (int i=0;i<n;i++) {
                float a=i*TAU/n;
                float f=sin(3*a+9*r-2*t+sin(2*a-3*r+t));
                int c=mix(0xff04081e,rgb,.07f+.68f*r+.21f*f);
                strip(a,a+TAU/n,r,.24f*(1-r)*(1-r),r+.091f,.24f*(.91f-r)*(.91f-r),tint(c,.86f),tint(c,.95f));
            }
        }
        for(int j=0;j<3;j++) {
            float a=j*TAU/3+.7f*t;
            for (int i=0;i<n;i++) {
                float r=.06f+.7f*i/n;
                strip(a+i*3f/n,a+(i+1)*3f/n,r,-.024f,r+.043f,-.024f,tint(hot,.7f*r),tint(rgb,0));
            }
        }
        ring(.8f,0,.87f,0,hot,rgb);
        ring(.87f,0,1.05f,0,tint(rgb,.42f),tint(rgb,0));
        orbit(.925f,hot,.63f*t,3,.017f);
        orbit(.99f,rgb,-.4f*t,4,.012f);
        for(int i=0;i<12;i++){
            float a=-.22f*t+i*TAU/12;
            strip(a,a+.047f,.873f,0,1,0,hot,hot);
        }
    }

    private void beam() {
        ring(.054f,-1,.054f,1,hot,hot);
        ring(.13f,-1,.13f,1,tint(rgb,.36f),tint(rgb,.36f));
        for (int i=-1;i<=1;i+=2) {
            ring(.05f,i,.51f,i,tint(hot,.94f),tint(rgb,0));
            pose.pushPose();
            pose.translate(0,i*.88,0);
            orbit(.41f,rgb,t*i,3,.018f);
            pose.popPose();
            for (int j=0;j<n;j++) {
                float y=-1+2f*j/n,a=y*5-t*2+i*TAU/4,b=a+10f/n;
                float x=.24f*cos(a),z=.24f*sin(a),u=.24f*cos(b),w=.24f*sin(b);
                v(x,y,z,rgb);v(u,y+2f/n,w,rgb);v(u,y+2f/n+.055f,w,hot);v(x,y+.055f,z,hot);
            }
        }
        float y=2*(t*.46f-(float)Math.floor(t*.46f))-1;
        ring(.09f,y,.34f,y,hot,tint(rgb,0));
    }

    private void hole() {
        sphere(.425f,Surface.SHADOW);
        pose.mulPose(Axis.ZP.rotation(.22f));
        pose.mulPose(Axis.XP.rotation(.32f+.05f*sin(.4f*t)));
        for (int k=0;k<8;k++) {
            float r=.43f+k*.072f;
            for (int j=0;j<n;j++) {
                float a=j*TAU/n;
                float trail=.68f+.31f*sin(a*3+k*.87f-t*(3f-.25f*k));
                int c=mix(rgb,0xffffecd5,Math.max(0,1-.28f*k)*trail);
                strip(a,a+TAU/n,r,0,r+.069f,0,tint(c,(1-.09f*k)*trail),tint(c,.62f*trail));
            }
        }
        orbit(.46f,hot,1.3f*t,3,.019f);
        orbit(.77f,rgb,-.6f*t,2,.006f);
        for (int i=0;i<3;i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(i*TAU/6));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            ring(.427f,0,.447f,0,hot,rgb);
            ring(.447f,0,.61f,0,tint(rgb,.62f),tint(rgb,0));
            pose.popPose();
        }
    }
}
