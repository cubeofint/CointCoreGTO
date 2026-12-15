package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightAtlas.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightModel.ease;
import static java.lang.Math.*;

/** Dock-local fitting shuttle. All geometry, including the weld and filings, is transient. */
final class ClientHubBuilder {
    static final float HATCH_Z=-8.51f, BENCH=-14.12f, TEST_HEIGHT=4.4f;
    private static final float LIP=.84f;
    private static final int CARBON=0xff25292b, DARK=0xff111719, IRON=0xff535a60, STEEL=0xff939b9d,
            TITANIUM=0xffc7cfcd, ENAMEL=0xffeeeae1, BRASS=0xffcba35e, WHITE=0xffffffff,
            HOT=0xfffff3c1, ARC=0xffb7f4ff;
    private static final int[] BOTH={-1,1};

    record Pose(float x,float y,float z,float wings,float fit,float release,float doors) {}

    // Stay below the gantry until clear of its hook. Both trips share the vertical lift and
    // straight approach. On return the shutters open only after the shuttle clears the pit.
    static Pose path(float t,float x,float y,float z) {
        float lift=ease(t,.54f,2.38f)-ease(t,10.36f,11.50f);
        float clear=ease(t,1.52f,2.55f)-ease(t,10.01f,10.79f);
        // First move sideways and up in the clear strip behind the crane. Approach
        // recessed faces straight on, then back out before descending past ledges.
        float align=ease(t,2.35f,4.52f)-ease(t,9.14f,10.41f);
        float reach=ease(t,3.98f,5.63f)-ease(t,8.39f,9.39f);
        float wings=ease(t,1.75f,2.64f)-ease(t,9.85f,10.67f);
        float hatch=ease(t,0,.54f)-ease(t,2,2.56f)+ease(t,9.8f,10.35f)-ease(t,11.50f,12);
        float hover=.065f*(float)sin((t-2)*4.1)*wings;
        return new Pose(x*align,-.03f+4.90f*lift+max(0,y-3.40f)*align+hover,
                HATCH_Z+(-11.1f-HATCH_Z)*clear+(z+3.02f+11.1f)*reach,
                wings,ease(t,5.42f,6.21f)-ease(t,8.0f,8.5f),ease(t,7.92f,8.25f),hatch);
    }

    private final ClientHubFreightModel steel;
    private final int bay,signal;
    private final boolean detail;

    private ClientHubBuilder(PoseStack pose,VertexConsumer mesh,int side,boolean detail) {
        steel=new ClientHubFreightModel(pose,mesh,side,-1,0,detail);
        bay=side==0?BAY1:BAY2;
        signal=side==0?0xff94d3cf:0xffe8ce90;
        this.detail=detail;
    }

    static void draw(PoseStack pose,VertexConsumer mesh,int side,float seconds,float x,float y,float z,boolean detail) {
        var shuttle=new ClientHubBuilder(pose,mesh,side,detail);
        var p=path(seconds,x,y,z);
        shuttle.hangar(p.doors);
        if (seconds<0 || seconds>=12) return;
        if (z==BENCH) shuttle.stand(seconds);
        if (p.y<.15f) return;
        shuttle.steel.clipBelow(LIP);
        shuttle.body(p,seconds);
        shuttle.steel.clipBelow(0);
        shuttle.fit(p,seconds,x,y,z);
    }

    // Both lanes light up together, then two waves of white/gold tracer arcs open above the bay.
    static void finale(PoseStack pose,VertexConsumer mesh,int side,float t) {
        var m=new ClientHubFreightModel(pose,mesh,side,-1,0,false);
        for (int s:BOTH) {
            float x=6.14f*s;
            for (int i=0;i<7;i++) {
                float phase=t-i*.091f;
                if (phase>0 && phase<.49f)
                    m.lamp(x,1.058f,4.42f-i*2.96f,.32f,.048f,2.7f,HOT);
            }
            float a=ease(t,.55f,1.61f),b=ease(t,.83f,1.83f);
            if (a>b) m.arc(x*(1-b*b),1.06f+15*b,mix(-13.34f,HATCH_Z,b),
                    x*(1-a*a),1.06f+15*a,mix(-13.34f,HATCH_Z,a),.074f,WHITE);
        }
        for (int wave=0;wave<2;wave++) {
            float u=(t-1.6f-wave*.55f)/1.85f;
            if (u<=0 || u>=1) continue;
            for (int i=0;i<32;i++) {
                double angle=i*PI/16+wave*.18+side*.1;
                float x=(float)cos(angle)*6.6f,z=(float)sin(angle)*6.6f;
                float v=max(0,u-.074f),h=16+wave*3,rise=5+i%4;
                m.arc(x*v,h+rise*v-9*v*v,HATCH_Z+z*v,x*u,h+rise*u-9*u*u,HATCH_Z+z*u,
                        .091f*(1-u),i%3==0?WHITE:wave==0?HOT:ARC);
            }
        }
    }

    private void hangar(float open) {
        steel.box(0,.775f,HATCH_Z,3.55f,.13f,2.57f,DARK,GRILLE);
        for (int s:BOTH) {
            steel.box(1.63f*s,.91f,HATCH_Z,.29f,.30f,2.55f,STEEL,BEAM);
            steel.lamp(1.63f*s,1.067f,HATCH_Z,.094f,.028f,1.5f,open>.02f?HOT:signal);
            float w=1.48f*(1-open);
            if (w>.005f) {
                steel.box((1.49f-w*.5f)*s,.909f,HATCH_Z,w,.13f,2.5f,IRON,RIB);
                steel.box((1.49f-w*.5f)*s,.989f,HATCH_Z+.91f,w,.032f,.28f,WHITE,STRIPE);
            }
        }
    }

    // A real, retractable test jig instead of a fictitious project block when the hub is GUI-only.
    private void stand(float t) {
        float h=2.38f*(ease(t,2.8f,4.7f)-ease(t,8.84f,9.96f));
        if (h<.01f) return;
        steel.clipBelow(2.71f);
        for (int s:BOTH) {
            steel.box(s*.55f,2.70f+h*.5f,BENCH-.52f,.26f,h,.24f,TITANIUM,BEAM);
        }
        steel.box(0,2.02f+h,BENCH-.29f,1.72f,1.54f,.53f,IRON,HATCH);
        steel.box(0,2.02f+h,BENCH-.1f,1.14f,1.15f,.2f,CARBON,PLATE);
        steel.box(0,2.67f+h,BENCH-.07f,1.65f,.14f,.08f,WHITE,STRIPE);
        steel.clipBelow(0);
    }

    private void body(Pose p,float t) {
        float x=p.x,y=p.y,z=p.z;
        steel.box(x,y,z,1.38f,.77f,1.74f,CARBON,BEAM);
        steel.box(x,y+.31f,z+.03f,1.19f,.43f,1.55f,STEEL,PLATE);
        steel.box(x,y+.54f,z+.18f,.89f,.08f,.84f,IRON,LOUVRE);
        steel.box(x,y+.23f,z-.77f,1.06f,.43f,.43f,ENAMEL,HATCH);
        steel.box(x,y+.21f,z-1.0f,.84f,.27f,.10f,DARK,METAL);
        steel.lamp(x,y+.224f,z-1.061f,.59f,.085f,.035f,ARC);
        steel.box(x,y+.07f,z+.871f,1.19f,.56f,.16f,TITANIUM,BEAM);
        steel.box(x,y+.087f,z+.968f,.72f,.55f,.042f,WHITE,bay);
        steel.box(x,y-.42f,z-.02f,1.02f,.22f,1.22f,IRON,GRILLE);
        for (int s:BOTH) {
            steel.lamp(x+s*.50f,y+.08f,z+.963f,.11f,.22f,.07f,signal);
            steel.box(x+s*.68f,y+.04f,z,.13f,.64f,.91f,TITANIUM,HATCH);
            steel.box(x+s*.76f,y+.07f,z,.04f,.25f,.54f,WHITE,STRIPE);
            for (int d:BOTH) {
                float a=x+s*(1.02f+.40f*p.wings), b=z+d*(.69f+.14f*p.wings);
                steel.box((x+a)*.5f,y+.02f,b,.98f,.25f,.31f,STEEL,BEAM);
                steel.box(a,y-.04f,b,.77f,.48f,.78f,IRON,LOUVRE);
                steel.box(a,y+.18f,b,.83f,.15f,.83f,TITANIUM,PLATE);
                steel.box(a,y+.26f,b,.67f,.06f,.67f,DARK,GRILLE);
                steel.box(a,y-.33f,b,.64f,.19f,.65f,CARBON,BEAM);
                steel.lamp(a,y-.433f,b,.42f,.04f,.43f,HOT);
                steel.lamp(a+s*.395f,y-.035f,b,.038f,.094f,.37f,signal);
                if (detail && (p.y>1.5f || p.y==0)) {
                    double angle=t*25*s*d;
                    float u=.27f*(float)cos(angle),v=.27f*(float)sin(angle);
                    steel.beam(a-u,y+.317f,b-v,a+u,y+.317f,b+v,.065f,STEEL);
                    steel.beam(a+v,y+.317f,b-u,a-v,y+.317f,b+u,.065f,STEEL);
                    steel.box(a,y+.345f,b,.16f,.12f,.16f,BRASS,METAL);
                    float pulse=(float)sin(t*33+s*3+d);
                    steel.lamp(a,y-.50f,b,.20f,.105f+.052f*pulse,.20f,WHITE);
                }
            }
        }
    }

    private static float mix(float a,float b,float k) { return a+(b-a)*k; }

    // The construction variant uses a belly clamp instead of the dock shuttle's forward panel.
    static void carrier(PoseStack pose,VertexConsumer mesh,int side,float t,boolean detail,
                        float dx,float dy,float dz,float size,float opening) {
        pose.pushPose();
        pose.scale(.78f,.78f,.78f);
        new ClientHubBuilder(pose,mesh,side,detail).body(new Pose(0,0,0,1,0,0,0),t);
        pose.popPose();
        var m=new ClientHubFreightModel(pose,mesh,side,-1,t,detail);
        float grip=size*.5f+.059f+.17f*opening;
        for (int s:BOTH) {
            float start=.4f*s, elbow=dx*.46f+.82f*s, joint=dy*.46f-.32f;
            float end=dx+s*grip;
            m.beam(start,-.15f,0,elbow,joint,dz*.46f,.14f,IRON);
            m.box(elbow,joint,dz*.46f,.23f,.23f,.23f,TITANIUM,HATCH);
            m.beam(elbow,joint,dz*.46f,end,dy+.13f,dz,.085f,TITANIUM);
            m.box(end,dy+.09f,dz,.099f,.32f,.34f,CARBON,BEAM);
            m.lamp(end,dy+.09f,dz+.18f,.05f,.19f,.03f,HOT);
        }
    }

    static void guide(ClientHubFreightModel m,float x,float y,float z,float t,float phase,int side,boolean detail) {
        // The corner guides sit just outside the face, so they also outline the final block
        // during the brief interval between its block update and the chunk mesh rebuild.
        int tint=side==0?0xff94d3cf:0xffe8ce90;
        float edge=.51f,h=y+.52f;
        for (int a:BOTH) for (int b:BOTH) {
            float u=x+a*edge,v=z+b*edge;
            m.arc(u,h,v,u-a*.23f,h,v,.023f,tint);
            m.arc(u,h,v,u,h,v-b*.23f,.023f,tint);
        }
        if (phase<=0 || phase>=1) return;
        float u=x-.5f+phase;
        m.arc(0,-.39f,0,u,h,z,.027f,ARC);
        m.arc(u,h,z-.49f,u,h,z+.49f,.048f,HOT);
        if (detail) weld(m,t,u,h+.04f,z+.31f,side==0?-1:1,true);
    }

    private void fit(Pose p,float t,float x,float y,float z) {
        float a=mix(p.x,x,p.fit), b=mix(p.y-.91f,y,p.fit), c=mix(p.z-.47f,z+.12f,p.fit);
        if (p.release<1) {
            // The insert retracts into the face only after the two passes have met.
            float reach=.22f*(1-p.release);
            steel.clipBelow(p.y<2?LIP:0);
            steel.box(a,b,c-.11f*p.release,.86f,.86f,reach,STEEL,PLATE);
            steel.box(a,b,c+reach-.109f,.68f,.65f,.06f,WHITE,MARK);
            steel.clipBelow(0);
        }
        if (p.y<1.6f) return;
        for (int s:BOTH) {
            float clamp=.47f+.12f*ease(t,7.82f,8.04f);
            float start=p.x+.54f*s, elbow=p.x+.83f*s;
            float midY=mix(p.y-.63f,b,.38f), midZ=mix(p.z+.18f,c,.57f);
            steel.beam(start,p.y-.10f,p.z+.22f,elbow,midY,midZ,.18f,IRON);
            steel.box(elbow,midY,midZ,.25f,.24f,.27f,TITANIUM,HATCH);
            steel.beam(elbow,midY,midZ,a+s*clamp,b,c+.12f,.10f,TITANIUM);
            steel.box(a+s*clamp,b,c+.12f,.11f,.34f,.23f,CARBON,BEAM);
        }
        if (t<5.68f || t>8.38f) return;
        float extend=ease(t,5.68f,6.25f)-ease(t,7.96f,8.38f);
        float progress=ease(t,6.25f,7.96f)*3;
        for (int s:BOTH) {
            float u=x+s*.44f*min(1,min(progress,3-progress));
            float v=y+.88f*(min(1,max(0,progress-1))-.5f);
            float startX=p.x+.45f*s;
            float mx=mix(startX,u+.22f*s,extend), my=mix(p.y+.1f,v+.24f,extend);
            float mz=mix(p.z-.88f,z+.5f,extend);
            steel.beam(startX,p.y+.10f,p.z-.8f,mx,my,mz,.118f,IRON);
            steel.box(mx,my,mz,.16f,.16f,.19f,BRASS,HATCH);
            if (extend>.99f) {
                steel.beam(mx,my,mz,u+.07f*s,v+.04f,z+.24f,.077f,TITANIUM);
                weld(steel,t,u,v,z+.19f,s,detail);
            }
        }
    }

    private static void weld(ClientHubFreightModel steel,float t,float x,float y,float z,int s,boolean detail) {
        float pulse=(float)sin(t*71+s);
        steel.arc(x+.07f*s,y+.04f,z+.053f,x,y,z-.065f,.06f,ARC);
        steel.lamp(x,y,z,.135f+.054f*pulse,.115f,.12f,WHITE);
        steel.arc(x-.18f,y,z,x+.18f,y,z,.024f,ARC);
        if (!detail) return;
        // Fixed particle pool. Each filing follows a short ballistic arc, including on late join.
        for (int i=0;i<14;i++) {
            double phi=i*2.39996+s;
            float life=(t*2.9f+i*.381966f)%1;
            float dx=s*(.47f+.84f*(float)cos(phi)), dy=.72f+1.15f*(float)sin(phi), dz=.37f+i*.045f;
            float a=life,b=max(0,life-.078f);
            steel.arc(x+dx*a,y+dy*a-1.65f*a*a,z+dz*a,
                    x+dx*b,y+dy*b-1.65f*b*b,z+dz*b,.023f*(1-.63f*a),a<.32f?WHITE:a<.67f?HOT:0xffffac47);
        }
    }
}
