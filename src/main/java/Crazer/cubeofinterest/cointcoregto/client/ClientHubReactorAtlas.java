package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Route;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import static java.lang.Math.*;

/** Local project previews. All geometry is drawn in the screen buffer, including on the lightweight hub. */
final class ClientHubReactorAtlas {
    private final VertexConsumer out;
    private final Matrix4f pose;
    private final int tint;
    private final float time;
    private final boolean icon;

    ClientHubReactorAtlas(GuiGraphics g, int tint, float time, boolean icon) {
        this.out = g.bufferSource().getBuffer(RenderType.gui());
        this.pose = g.pose().last().pose();
        this.tint = tint;
        this.time = time;
        this.icon = icon;
    }

    static void scene(GuiGraphics g, HubReactorChain stage, int x,int y,int w,int h,int a,int b,float time,float ignition) {
        g.fillGradient(x,y,x+w,y+h,0xff0a162c,0xff0d1d35);
        g.flush();
        var art = new ClientHubReactorAtlas(g,stage.tint,time,false);
        for (int i=0;i<110;i++) {
            float px = x+2+((i*71+i*i*31)%(w-4)), py = y+2+((i*41+i*i*19)%(h-4));
            float glow = (float)sin(i+time);
            art.rect(px,py,.8f,.8f,mix(0xff263959,0xffa5ddff,.35f+.32f*glow));
            if (i%17==0) {
                art.rect(px-1,py,3,.5f,0xff56739b);
                art.rect(px,py-1,.5f,3,0xff56739b);
            }
        }
        // Calibrated ticks and the two thin projected orbits frame the selected machine.
        for(int i=0;i<9;i++) {
            float cy=y+h/2f+(i-4)*h/11f;
            int len=i%4==0?7:3;
            art.rect(x+9,cy,len,1,0xff365476);
            art.rect(x+w-9-len,cy,len,1,0xff365476);
        }
        float cx=x+w/2f, cy=y+h/2f;
        for(int sign : new int[]{-1,1}) {
            float tilt=sign*.23f;
            art.ring(cx,cy,h*.72f,h*.18f,.6f,tilt,0xff203d5d,0,1);
            float ang=time*.27f*sign+(sign==1?0:3);
            float tx=(float)cos(ang)*h*.72f, ty=(float)sin(ang)*h*.18f;
            art.rect(cx+tx-1,cy+ty+tx*tilt-1,2,2,stage.tint);
        }
        g.flush();
        model(g,stage,(int)cx,(int)cy,h-3,a,b,time,ignition);
    }

    static void icon(GuiGraphics g, HubReactorChain stage, int x,int y,int size,boolean muted) {
        paint(g,stage,x,y,size,muted?0xff8395b3:stage.tint,0,true,0,0);
    }

    static void model(GuiGraphics g, HubReactorChain stage,int x,int y,int size,int a,int b,float time,float ignition) {
        if (stage==HubReactorChain.REACTOR) ClientHubReactorModel.draw(g,x,y,size,a,b,time,ignition);
        else paint(g,stage,x,y,size,stage.tint,time,false,a,b);
    }

    private static void paint(GuiGraphics g,HubReactorChain stage,int x,int y,int size,int color,float t,boolean icon,
                              int normal,int expert) {
        g.flush();
        var stack=g.pose();
        stack.pushPose();
        stack.translate(x,y,0);
        stack.scale(size/128f,size/128f,1);
        var art=new ClientHubReactorAtlas(g,color,t,icon);
        switch (stage) {
            case REACTOR -> art.core();
            case GATE -> {
                if (icon) art.gate(false);
                else art.orbitalGate(normal,expert);
            }
            case STATION -> art.station();
            case SHIPYARD -> art.ship();
            case DYSON -> art.star();
            case PORTAL -> art.gate(true);
        }
        g.flush();
        stack.popPose();
    }

    static int mix(int a, int b, float amount) {
        int f = max(0,min(256,(int)(amount*256)));
        return 0xff000000 | ((((a&0xff00ff)*(256-f)+(b&0xff00ff)*f)>>>8)&0xff00ff)
                | ((((a&0xff00)*(256-f)+(b&0xff00)*f)>>>8)&0xff00);
    }

    private void v(float x,float y,int c) { out.vertex(pose,x,y,0).color(c).endVertex(); }
    void line(float ax,float ay,float bx,float by,float width,int color) {
        float scale=width*.5f/(float)max(.0001,hypot(bx-ax,by-ay));
        float dx=(ay-by)*scale, dy=(bx-ax)*scale;
        v(ax-dx,ay-dy,color); v(ax+dx,ay+dy,color);
        v(bx+dx,by+dy,color); v(bx-dx,by-dy,color);
    }
    void rect(float x,float y,float w,float h,int c) {
        v(x,y,c);v(x,y+h,c);v(x+w,y+h,c);v(x+w,y,c);
    }

    // Orthographic ring strips. A fraction of a turn is used for individual illuminated segments.
    void ring(float x,float y,float rx,float ry,float thick,float tilt,int c,float start,float count) {
        int steps = max(1,(int)ceil((icon?20:64)*count));
        float a=(float)(start*2*PI);
        float ux=(float)cos(a), uy=(float)sin(a);
        for(int i=1;i<=steps;i++) {
            a=(float)((start+count*i/steps)*2*PI);
            float vx=(float)cos(a), vy=(float)sin(a);
            float ir=max(0,rx-thick), ih=max(0,ry-thick);
            v(x+ux*rx,y+uy*ry+tilt*ux*rx,c);
            v(x+ux*ir,y+uy*ih+tilt*ux*ir,c);
            v(x+vx*ir,y+vy*ih+tilt*vx*ir,c);
            v(x+vx*rx,y+vy*ry+tilt*vx*rx,c);
            ux=vx;uy=vy;
        }
    }

    void glow(float x, float y, float rx, float ry, int color) {
        float a = rx, b = 0;
        int clear = color & 0x00ffffff;
        for (int i = 1; i <= 48; i++) {
            double turn = i * PI / 24;
            float c = rx*(float)cos(turn), d = ry*(float)sin(turn);
            v(x,y,color); v(x+c,y+d,clear); v(x+a,y+b,clear); v(x,y,color);
            a=c; b=d;
        }
    }

    private void core() {
        rect(-24,-40,48,80,0xff456285);
        rect(-10,-40,20,80,tint);
        for(int i=-2;i<=2;i++) {
            int y=i*19;
            rect(-36,y,72,8,0xff6884a5);
            ring(0,y,36,9,7,0,tint,0,1);
        }
    }

    // Both halves start at the foot of the ring. Leave incomplete sectors as a wireframe.
    private void orbitalGate(int normal,int expert) {
        float w=43+3*(float)sin(time*.49), tilt=-.14f;
        boolean powered=normal==10000 && expert==10000;
        if (powered) {
            glow(0,0,73,71,0xab468eff);
            glow(0,0,w-4,46,0xff94ffff);
            for (int i=0;i<5;i++) {
                float phase=(time*.8f+i*.2f)%1;
                ring(0,0,(w-8)*phase,43*phase,1.3f,tilt,0x996cfcff,time*.22f+i*.2f,.74f);
            }
        }
        ring(4,2,w,53,9,tilt,0xff152c4b,0,1);
        ring(0,0,w-8,45,1,tilt,0xff48708f,0,1);
        for (int side=0;side<2;side++) {
            int light=side==0?0xff50e6ff:0xffffb452;
            int amount=side==0?normal:expert;
            for (int i=0;i<12;i++) {
                float start=.25f+(side==0 ? i : -1-i)/24f;
                float fraction=max(0,min(1,amount*.0012f-i));
                float span=.039f;
                ring(0,0,w+1,54,1,tilt,0xff507695,start,span);
                ring(0,0,w-2,51,3,tilt,mix(0xff152c4b,light,.22f),start,span);
                if (fraction<=0) continue;
                float t=start+(side==0?0:span*(1-fraction));
                int plate=mix(0xff32496b,0xffdaf0ff,.56f+.4f*(float)cos((start+.38f)*2*PI));
                ring(3,2,w+1,54,10,tilt,0xff324666,t,span*fraction);
                ring(0,0,w+1,54,10,tilt,plate,t,span*fraction);
                ring(0,0,w-2,51,3,tilt,0xff15283b,t,span*fraction);
                ring(0,0,w-2,51,1.8f,tilt,light,t,span*fraction);
                if (fraction==1 && i%2==0) {
                    ring(0,0,w+5,58,14,tilt,0xff274267,start+.01f,.019f);
                    ring(0,0,w+4,57,9,tilt,light,start+.015f,.009f);
                }
            }
            if (amount>0) {
                float f=.5f*amount/10000;
                ring(0,0,w-9,44,2,tilt,light,side==0?.25f:.25f-f,f);
            }
        }
        for (int i=0;i<4;i++) {
            float t=time*.055f+i*.25f;
            ring(0,0,w-12,41,1,tilt,powered?0xffe6ffff:tint,t,.084f);
            ring(0,0,w+4,57,1,tilt,0xff579bcf,-t,.12f);
        }
    }

    private void gate(boolean portal) {
        float w=portal?49:42;
        int n=portal?8:12;
        float tilt=portal?0:-.16f;
        if(!icon) {
            for(int i=0;i<12;i++)
                ring(0,0,(w-5)*(12-i)/12f,(48)*(12-i)/12f,7,tilt,
                        mix(0xff091326,tint,.5f*(float)exp(-i*.4)),0,1);
            for (int i=0;i<3;i++)
                ring(0,0,w-10-4*i,39-4*i,1,tilt,tint,time*.08f+i/3f,.12f);
        }
        for (int j=0;j<3;j++)
            ring(5-j*2,3-j,w,52,10,tilt,0xff233857,0,1);
        ring(0,0,w-7,45,icon?6:3,tilt,tint,0,1);
        for(int i=0;i<n;i++) {
            float turn=i/(float)n+time*(portal?.019f:.006f);
            int plate=mix(0xff294264,0xffc7e1fb,.46f+.42f*(float)cos((turn+.4f)*2*PI));
            ring(0,0,w+1,53,9,tilt,plate,turn,.92f/n);
            ring(0,0,w-1,51,icon?4:2,tilt,tint,turn+.07f/n,.72f/n);
            ring(0,0,w+6,58,14,tilt,0xff426083,turn,.24f/n);
            ring(0,0,w+6,58,9,tilt,tint,turn,.09f/n);
        }
        if(portal) {
            for(int i=0;i<4;i++) ring(0,0,31-6*i,31-6*i,3,0,tint,-time*.1f+i*.21f,.54f);
            ring(0,0,8,8,8,0,0xffffedfb,0,1);
        }
    }

    private void station() {
        for(int i=0;i<2;i++) {
            float x=i==0?-61:16;
            for (int j=0;j<2;j++) {
                int y=j==0?-26:5;
                rect(x,y,45,21,0xff7faccd);
                rect(x+1,y+1,43,19,0xff215391);
                for(int k=1;k<6;k++) rect(x+k*7,y+1,1,19,tint);
                rect(x,y+10,45,1,tint);
            }
        }
        rect(-56,-3,112,6,0xffb5cbe4);
        rect(-6,-48,12,93,0xff7b9abb);
        for(int i=-1;i<=1;i++) {
            int y=i*28;
            rect(-13,y-12,26,24,0xff435f87);
            rect(-11,y-12,13,24,0xffbcd7ef);
            rect(-13,y-9,26,4,tint);
        }
        ring(0,6,41,12,4,.27f,tint,0,.5f);
        ring(0,5,41,12,3,.27f,0xffcfe9ff,0,.5f);
        ring(0,-45,15,7,15,-.3f,tint,0,.5f);
        rect(-1,-55,2,9,tint);
    }

    static void flight(GuiGraphics g,Route route,int x,int y,int w,int h,float time,float distance,boolean inbound) {
        g.enableScissor(x,y,x+w,y+h);
        g.fillGradient(x,y,x+w,y+h,0xff081529,0xff0a1934);
        g.flush();
        var art=new ClientHubReactorAtlas(g,route.tint,time,false);
        for (int i=1;i<=88;i++) {
            float px=x+(i*79+i*i*13)%w, py=y+(i*37+i*i*17)%h;
            art.rect(px,py,1,1,mix(0xff243652,0xffc7eaff,.48f+.4f*(float)sin(time+i)));
        }
        var s=g.pose();
        s.pushPose();
        s.translate(x+w*.5f,y+h*.5f,0);
        float scale=min(w/158f,h/120f);
        s.scale(scale,scale,1);
        art=new ClientHubReactorAtlas(g,route.tint,time,false);
        art.planet(route);
        // The small departure gate and the capsule use the same path for both legs.
        art.glow(-56,32,28,25,0x904ebaff);
        art.ring(-56,32,7,17,3,.18f,0xff4471a0,0,1);
        art.ring(-56,32,5,14,1,.18f,0xff7cffff,0,1);
        for (int i=0;i<28;i++) {
            float u=i/28f;
            art.rect(-56+113*u,32-46*u+25*(float)sin(PI*u),2,1,u<distance?route.tint:0xff546e96);
        }
        float f=max(0,min(1,distance)), dx=-56+113*f, dy=32-46*f+25*(float)sin(PI*f);
        s.pushPose();
        s.translate(dx,dy,0);
        s.mulPose(com.mojang.math.Axis.ZP.rotation((float)atan2(-46+25*PI*cos(PI*f),113)));
        if (inbound) s.scale(-1,-1,1);
        art=new ClientHubReactorAtlas(g,route.tint,time,false);
        art.glow(-7,0,16,6,0xc340e6ff);
        art.rect(-12, -1,8,2,0xff40b9fb);
        art.rect(-8,-1,4,2,0xffddffff);
        art.rect(-6,-5,4,10,0xff5682bc);
        art.rect(-4,-3,6,6,0xff83a8dc);
        art.rect(-4,-2,10,4,0xfff0f9ff);
        art.rect(0,-2,3,2,0xff2671a9);
        art.rect(6,-1,2,2,route.tint);
        g.flush();
        s.popPose();
        s.popPose();
        g.disableScissor();
    }

    private void planet(Route route) {
        int dark=route==Route.HELIOS?0xff932d25:route==Route.BOREAS?0xff193773:0xff174466;
        glow(14,-9,73,71,(tint&0xffffff)|0x8c000000);
        if (route==Route.BOREAS) {
            ring(14,-9,58,14,4,-.33f,0xff436790,.5f,.5f);
            ring(14,-9,62,17,1,-.33f,0xffa1d5ff,.5f,.5f);
        }
        if (route==Route.HELIOS) for (int i=0;i<12;i++)
            ring(14,-9,40+i%3,40+i%3,1,0,0xffce6a30,i/12f+time*.013f,.058f);
        // Scanline sphere with a moving sunlit edge, ice belts or islands.
        for (int j=-35;j<=35;j++) {
            float y=j/36f, r=(float)sqrt(1-y*y);
            float wave=(float)sin(j*.32+time*.3)+(float)sin(j*.77)*.42f;
            int base=mix(dark,tint,.76f+wave*.15f);
            if (route==Route.HELIOS) base=mix(tint,0xffffef9a,.33f+wave*.18f);
            if (route==Route.EDEN) base=mix(0xff23639a,0xff35bdd1,.46f+wave*.22f);
            for (int k=0;k<16;k++) {
                float u=(k+.5f)/8f-1, x=u*r, z=r*(float)sqrt(1-u*u);
                float light=min(1,.26f+.63f*z-.58f*x-.37f*y);
                int surface=base;
                if (route==Route.EDEN && sin(x*7+time*.19+y*3)+cos(y*8-x*4)+.48*wave>.21)
                    surface=mix(0xff259576,0xffc0ed82,.52f+.38f*wave);
                if (route!=Route.HELIOS && abs(y)>.78f+.04f*wave) surface=0xffd5efff;
                int col=mix(dark,surface,light);
                rect(14+(k-8)*4.5f*r,-9+j,r*4.5f+.04f,1,col);
            }
        }
        ring(14,-9,36,36,1.3f,0,tint,.31f,.53f);
        if (route==Route.BOREAS) {
            ring(14,-9,58,14,4,-.33f,0xff88bde2,0,.5f);
            ring(14,-9,62,17,1,-.33f,0xffd9faff,0,.5f);
        }
        float moonX=14+51*(float)cos(time*.24),moonY=-9+43*(float)sin(time*.24);
        glow(moonX,moonY,9,9,0x9068cfff);
        ring(moonX,moonY,3,3,3,0,0xffc4deee,0,1);
    }

    private void ship() {
        for(int i=-1;i<=1;i++) {
            int x=i*33;
            rect(x-5,-43,10,86,0xff44668e);
            rect(x-3,-43,3,86,tint);
            rect(x-10,-44,20,7,0xffa2bbd4);
            rect(x-10,37,20,7,0xffa2bbd4);
        }
        for(int sign : new int[]{-1,1}) {
            int y=sign*14;
            rect(-49,y-7,68,14,0xff738fb3);
            rect(-56,y-6,9,12,tint);
            rect(-48,y-5,53,4,0xffd0dbf1);
        }
        rect(-40,-10,78,20,0xff32496b);
        rect(-34,-8,76,8,0xffc8deed);
        for (int i=0;i<8;i++) rect(36+i*3,-8+i,3,16-2*i,tint);
        for (int i=0;i<5;i++) rect(-33+i*9,2,5,3,tint);
    }

    private void star() {
        // Three closed collector belts around one luminous body.
        for (int i=-1;i<=1;i++) ring(0,0,46,19,4,i*.89f,0xff765335,.5f,.5f);
        for (int i=0;i<15;i++) ring(0,0,31-2*i,31-2*i,4,0,mix(tint,0xfffff8d7,i/12f),0,1);
        for (int i=-1;i<=1;i++) {
            float tilt=i*.89f;
            ring(0,0,46,19,5,tilt,0xff3d5069,0,.5f);
            for(int j=0;j<9;j++) {
                float glow=.5f+.5f*(float)sin(j-time*1.6f+i);
                ring(0,0,46,19,3,tilt,mix(0xff9f6039,tint,glow),j/18f,.047f);
            }
        }
        ring(0,0,53,53,2,0,tint,0,1);
        for(int i=0;i<12;i++)
            ring(0,0,56,56,6,0,i%3==0?0xffffeaba:tint,i/12f+time*.008f,.061f);
    }
}
