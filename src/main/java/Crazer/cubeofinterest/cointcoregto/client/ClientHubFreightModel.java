package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubFreightAtlas.*;
import static java.lang.Math.*;

/** Travelling overhead crane. All moving parts use the same pickup and set-down reference planes. */
final class ClientHubFreightModel {
    static final float PAD=2.8f, PIT=-12.3f, PARK=-5.4f, DECK=1.38f;
    private static final int TYRE=0xff1a1c1c, GRAPHITE=0xff35383a, IRON=0xff555a5c, STEEL=0xff858b8c,
            TITANIUM=0xffb1b5b3, CERAMIC=0xffe0dfd5, EDGE=0xffe5e9e3, WHITE=0xffffffff,
            WORK=0xfffff8da, DARK=0xff101314, BRASS=0xffbd9a57;
    private static final int[] BOTH={-1,1};
    private final Matrix4f matrix;
    private final Vector3f v=new Vector3f();
    private final VertexConsumer mesh;
    private final boolean detail;
    private final int bay, marker, outside;
    private final float t,clock;
    private float clip;
    private int light=LightTexture.pack(8,15);

    ClientHubFreightModel(PoseStack pose,VertexConsumer mesh,int side,float seconds,float clock,boolean detail) {
        this.matrix=pose.last().pose();
        this.mesh=mesh;
        this.detail=detail;
        bay=side==0?BAY1:BAY2;
        outside=side==0?-1:1;
        marker=side==0?0xff94d3cf:0xffe8ce90;
        t=seconds;
        this.clock=clock;
    }

    static void draw(PoseStack pose,VertexConsumer mesh,int side,float seconds,float clock,boolean detail) {
        new ClientHubFreightModel(pose,mesh,side,seconds,clock,detail).draw(false);
    }

    static void incoming(PoseStack pose,VertexConsumer mesh,int side,boolean detail) {
        var model=new ClientHubFreightModel(pose,mesh,side,0,0,detail);
        model.cradle(0,0);
        model.container(DECK,PAD);
    }

    // Quintic endpoints make the lifting block settle before horizontal movement starts.
    static float ease(float t,float a,float b) {
        float k=min(1,max(0,(t-a)/(b-a)));
        return k*k*k*(10+k*(6*k-15));
    }

    static float altitude(float t) {
        float q=max(0,1-t/5);
        return 34*q*q;
    }

    // The existing crane animation has its touchdown keyframe at 5 s. Stretch only approach.
    static float craneTime(float elapsed) {
        if (elapsed<0) return -1;
        return elapsed<ClientHubApproach.LAND ? 5*elapsed/ClientHubApproach.LAND
                : 5+(elapsed-ClientHubApproach.LAND);
    }

    static float freightZ(float t) { return PAD+(PIT-PAD)*ease(t,10.5f,14.5f); }

    void draw(boolean detached) {
        float z=freightZ(t);
        float hoist=2.45f*(ease(t,9.1f,10.5f)-ease(t,14.5f,15.95f));
        float drop=ease(t,16.55f,18.55f);
        float craneZ=Crazer.cubeofinterest.cointcoregto.HubDockCollision.craneZ(t);
        float grip=ease(t,8.72f,9.10f)-ease(t,15.95f,16.35f);
        float hook=DECK+3.2f+hoist+2.88f*(1-ease(t,7.8f,8.72f)+ease(t,16.35f,17.5f));
        float frameLift=altitude(t)+35*ease(t,5.55f,8.1f);
        float doors=ease(t,11,14.35f)-ease(t,18.6f,19.92f);

        foundation(doors);
        gantry(craneZ,hook,grip);
        if (detached) return; // The same loaded cradle is still on its orbital approach.
        if (t>=0 && t<8.1f) cradle(frameLift,ease(t,5.0f,5.53f));
        if (t>=0 && t<18.55f) {
            float y=DECK+altitude(t)+hoist-3.65f*drop;
            clip=drop>0?1.06f:0;
            container(y,z);
            clip=0;
        }
    }

    private void foundation(float doors) {
        // Split bed. The rear opening remains clear for the project intake.
        box(0,.27f,-3.15f,11.9f,.53f,13.4f,GRAPHITE,BEAM);
        for (int i=0;i<5;i++) {
            float z=-8.55f+i*2.65f;
            for (int s:BOTH) {
                box(1.43f*s,.59f,z,2.81f,.19f,2.61f,IRON,PLATE);
                box(s*3.13f,.61f,z,.48f,.22f,2.61f,STEEL,GRILLE);
                if (detail) box(s*2.58f,.696f,z,.13f,.022f,2.14f,TITANIUM);
            }
            box(0,.715f,z,.33f,.027f,.8f,BRASS,STRIPE);
        }
        box(0,.39f,PAD,8,.75f,6.42f,IRON,BEAM);
        box(0,1.04f,PAD,6.53f,.68f,4.76f,GRAPHITE,BEAM);
        box(0,.945f,PAD+2.408f,3.8f,.55f,.08f,WHITE,STRIPE);
        for (int s:BOTH) {
            box(2.84f*s,.9f,PAD+2.47f,1.15f,.89f,.45f,STEEL,PLATE);
            lamp(2.84f*s,1.05f,PAD+2.715f,.68f,.12f,.06f,WORK);
            box(s*2.91f,1.29f,PAD,.51f,.20f,4.05f,TITANIUM,BEAM);
            if(detail)for(int n=-2;n<=2;n++) {
                float z=PAD+n*.78f;
                box(s*2.91f,1.415f,z,.41f,.065f,.56f,GRAPHITE,GRILLE);
                box(s*2.78f,1.453f,z,.04f,.025f,.44f,BRASS);
                lamp(s*3.04f,1.454f,z,.05f,.025f,.28f,marker);
            }
        }
        // Rail chairs, inset cable trays, guide lights and heavy end stops.
        for (int s:BOTH) {
            float x=4.82f*s;
            box(x,.34f,-4.47f,3.06f,.67f,20.86f,GRAPHITE,BEAM);
            for (int i=0;i<7;i++) {
                float z=4.42f-i*2.96f;
                box(x+1.32f*s,.49f,z,.85f,.95f,2.89f,STEEL,PLATE);
                box(x+1.32f*s,.99f,z,.79f,.08f,2.79f,TITANIUM,TREAD);
                box(x-.93f*s,.716f,z,.51f,.12f,2.85f,STEEL,GRILLE);
                if (detail) {
                    box(x,.75f,z,1.18f,.22f,1.6f,TYRE,PLATE);
                    box(x+1.19f*s,.85f,z+1.25f,1.25f,.31f,.29f,GRAPHITE);
                    lamp(x+.93f*s,1.04f,z+1.25f,.35f,.07f,.13f,
                            t>=0 && i==((int)(clock*4)%7)?WORK:marker);
                }
            }
            box(x,.91f,-4.44f,.67f,.18f,20.3f,TYRE);
            box(x,1.06f,-4.44f,.29f,.19f,20.3f,STEEL);
            box(x,1.2f,-4.44f,.49f,.12f,20.3f,TITANIUM);
            for (int end:BOTH) {
                float stop=end<0?-14.6f:5.48f;
                box(x,1.1f,stop,1.54f,1.03f,1.12f,STEEL,PLATE);
                box(x,1.66f,stop,1.35f,.18f,1.02f,GRAPHITE);
                box(x,1.19f,stop+.57f,1.25f,.45f,.05f,WHITE,STRIPE);
                if(detail)for(int side:BOTH) {
                    box(x+.46f*side,1.76f,stop,.24f,.06f,.4f,STEEL,TREAD);
                    lamp(x+.46f*side,1.804f,stop,.13f,.04f,.22f,WORK);
                }
            }
        }
        // Intake below the sliding covers, with a back bulkhead at the project face.
        box(0,.49f,PIT,6.72f,.98f,5.07f,DARK);
        box(0,1.01f,PIT,5.95f,.09f,4.66f,TYRE,GRILLE);
        box(0,1.32f,-14.74f,7.1f,2.57f,.44f,IRON,BEAM);
        box(0,2.58f,-14.72f,6.92f,.23f,.51f,TITANIUM);
        for (int s:BOTH) {
            // Each telescoping shutter nests inside the sides of the pit.
            if (doors<.998f) {
                float width=2.81f*(1-doors);
                box(s*(2.84f-width*.5f),1.25f,PIT,width,.24f,4.33f,STEEL,RIB);
                box(s*(2.82f-width),1.39f,PIT,.12f,.065f,4.28f,BRASS);
            }
            box(s*3.15f,.85f,PIT,.62f,1.69f,4.66f,TITANIUM,PLATE);
            box(s*3.15f,1.72f,PIT,.59f,.12f,4.56f,IRON,GRILLE);
            lamp(s*2.86f,1.6f,PIT,.08f,.1f,3.87f,doors>0?WORK:marker);
            box(s*2.62f,2.27f,-14.46f,1.16f,1.67f,.79f,STEEL,PLATE);
            lamp(s*2.62f,2.76f,-14.04f,.78f,.21f,.1f,WORK);
        }
    }

    private void gantry(float z,float hook,float grip) {
        for (int s:BOTH) {
            float x=4.82f*s;
            // Twin bogies under each braced upright.
            box(x,1.77f,z,1.31f,.68f,3.8f,TYRE,BEAM);
            box(x,2.24f,z,1.44f,.42f,3.91f,IRON,BEAM);
            box(x,2.48f,z,1.19f,.15f,3.68f,TITANIUM);
            for (int dir:BOTH) {
                float q=z+dir*1.22f;
                box(x,1.67f,q,1.58f,.78f,1.13f,STEEL,HATCH);
                box(x,1.77f,z+dir*1.93f,1.23f,.27f,.10f,WHITE,STRIPE);
                beam(x,2.54f,q,x,6.42f,z,.48f,IRON);
                if (detail) beam(x+.23f*s,2.54f,q,x+.23f*s,6.42f,z,.14f,TITANIUM);
            }
            box(x,5.83f,z,1.06f,6.68f,1.16f,STEEL,RIB);
            for (int dir:BOTH) {
                box(x,5.84f,z+.605f*dir,1.28f,6.66f,.17f,TITANIUM);
                box(x,5.83f,z+.71f*dir,.58f,5.87f,.1f,GRAPHITE,BEAM);
                box(x,5.83f,z+.78f*dir,.13f,5.24f,.06f,IRON);
                beam(x,7.23f,z+.34f*dir,x-1.66f*s,8.94f,z+.34f*dir,.35f,STEEL);
            }
            box(x,3.11f,z,1.44f,1.13f,1.52f,IRON,PLATE);
            box(x,6.25f,z,1.39f,1.08f,1.66f,GRAPHITE,HATCH);
            box(x,6.23f,z+.84f,.92f,.62f,.09f,WHITE,STRIPE);
            box(x,8.44f,z,1.52f,1.08f,1.78f,STEEL,PLATE);
            if (detail) {
                box(x+.63f*s,5.24f,z,.2f,3.42f,.76f,TYRE,RIB);
                for (int dir:BOTH) box(x+.75f*s,5.2f,z+dir*.23f,.1f,3.4f,.12f,STEEL);
            }
        }
        // Box girder, replaceable front panels, indicators and inspection cab.
        box(0,9.42f,z,11.48f,1.28f,1.94f,GRAPHITE,BEAM);
        for (int s:BOTH) {
            box(0,9.43f,z+s*.985f,9.63f,.83f,.08f,IRON,BEAM);
            for (int i=0;i<6;i++) {
                float x=(i-2.5f)*1.61f;
                box(x,9.45f,z+s*1.045f,1.54f,.89f,.08f,STEEL,PLATE);
                if (detail) box(x,9.44f,z+s*1.095f,1.07f,.43f,.04f,IRON,LOUVRE);
            }
            box(0,8.84f,z+s*1.03f,11.45f,.19f,.26f,TITANIUM);
            box(0,10.06f,z+s*1.03f,11.64f,.19f,.27f,TITANIUM);
            box(0,9.5f,z+s*1.17f,2.31f,1.62f,.16f,GRAPHITE);
            box(0,9.5f,z+s*1.27f,2.04f,1.57f,.055f,WHITE,bay);
            for (int side:BOTH) {
                box(4.97f*side,9.47f,z+1.11f*s,1.58f,1.25f,.2f,STEEL,HATCH);
                lamp(4.97f*side,9.52f,z+1.25f*s,1.13f,.19f,.09f,marker);
            }
            box(s*2.08f,10.25f,z,2.22f,.33f,1.76f,IRON,LOUVRE);
            box(s*4.8f,10.26f,z,1.04f,.29f,1.21f,GRAPHITE);
            lamp(s*4.8f,10.51f,z,.33f,.23f,.33f,t>=0 && sin(clock*6)>0?WORK:BRASS);
        }
        float cab=5.1f*outside;
        box(cab,7.65f,z+1.35f,1.59f,1.77f,1.42f,GRAPHITE,PLATE);
        box(cab,7.92f,z+1.39f,1.67f,.79f,1.45f,WHITE,WINDOW);
        box(cab,8.45f,z+1.39f,1.82f,.16f,1.63f,CERAMIC);
        box(cab,6.96f,z+1.41f,1.79f,.25f,1.49f,IRON,BEAM);
        lamp(cab,7.1f,z+2.17f,1.13f,.087f,.08f,WORK);

        // Cables remain taut while the grapples open around the upper corner lugs.
        for (int s:BOTH) for (int dir:BOTH) {
            float x=1.84f*s,q=z+dir*.76f;
            box(x,8.65f,q,.63f,.39f,.48f,TYRE,PLATE);
            beam(x,8.65f,q,x,hook+.48f,q,.084f,TYRE);
            if (detail) beam(x+.16f*s,8.65f,q,x+.16f*s,hook+.48f,q,.047f,TITANIUM);
        }
        box(0,hook+.36f,z,4.87f,.47f,1.29f,GRAPHITE,BEAM);
        for (int s:BOTH) {
            box(s*1.87f,hook+.35f,z,.92f,.63f,2.78f,IRON,PLATE);
            box(s*1.87f,hook+.41f,z+1.42f,.86f,.29f,.08f,WHITE,STRIPE);
            for (int dir:BOTH) {
                float x=s*(2.89f-.39f*grip), q=z+dir*1.08f;
                box(s*2.27f,hook+.34f,q,1.22f,.29f,.3f,TITANIUM);
                box(x,hook-.03f,q,.25f,.97f,.49f,STEEL,PLATE);
                box(x-s*.14f,hook-.49f,q,.45f,.2f,.47f,TYRE);
                lamp(x,hook+.46f,q,.22f,.1f,.29f,grip>.8f?marker:WORK);
            }
        }
        lamp(0,hook+.38f,z+.68f,1.38f,.085f,.06f,WORK);
    }

    private void container(float bottom,float z) {
        float y=bottom+1.6f;
        box(0,y,z,4.61f,3.11f,3.46f,GRAPHITE,RIB);
        for (int s:BOTH) {
            box(0,y,z+s*1.741f,4.32f,2.77f,.09f,IRON,RIB);
            box(0,y+1.49f*s,z,4.84f,.22f,3.65f,STEEL,BEAM);
            box(0,y,z+s*1.84f,1.74f,1.77f,.17f,WHITE,MARK);
            box(s*2.34f,y,z,.15f,2.84f,3.27f,IRON,RIB);
            box(s*2.43f,y,z,.07f,1.33f,1.41f,WHITE,LABEL);
            for (int dir:BOTH) {
                box(s*2.23f,y,z+1.65f*dir,.35f,3.04f,.39f,TITANIUM,BEAM);
                box(s*1.47f,y,z+1.79f*dir,.18f,2.92f,.15f,TITANIUM);
                box(s*1.45f,y+1.23f,z+1.844f*dir,1.19f,.24f,.08f,WHITE,STRIPE);
                box(s*2.27f,y+1.34f,z+dir*1.08f,.32f,.31f,.62f,STEEL,HATCH);
                if (detail) {
                    box(s*1.44f,y-.73f,z+1.88f*dir,.45f,.23f,.14f,TYRE);
                    lamp(s*2.24f,y-1.1f,z+1.86f*dir,.21f,.31f,.06f,marker);
                }
            }
        }
        box(0,bottom+3.183f,z,3.3f,.04f,2.89f,STEEL,PLATE);
    }

    private void cradle(float lift,float release) {
        float y=lift+DECK;
        float z=PAD;
        // A flat orbital lifting frame, shielded coils and retractable corner locks.
        box(0,y+3.89f,z,6.32f,1.10f,4.14f,GRAPHITE,BEAM);
        box(0,y+4.47f,z,5.89f,.21f,3.8f,STEEL,PLATE);
        box(0,y+4.71f,z,3.16f,.33f,2.38f,IRON,HATCH);
        box(0,y+4.98f,z,1.91f,.24f,1.32f,TYRE,GRILLE);
        for (int s:BOTH) {
            box(0,y+3.92f,z+s*2.08f,5.91f,.78f,.15f,TITANIUM,BEAM);
            box(0,y+3.99f,z+s*2.18f,2.78f,.57f,.17f,WHITE,LOUVRE);
            box(0,y+3.42f,z+s*2.08f,5.78f,.14f,.22f,TYRE);
            float x=s*(2.77f+.56f*release);
            box(x,y+2.11f,z,.61f,3.81f,3.87f,IRON,PLATE);
            box(x+s*.36f,y+2.38f,z,.19f,2.75f,2.94f,STEEL,RIB);
            box(x+s*.47f,y+2.37f,z,.13f,1.16f,1.65f,WHITE,bay);
            box(x,y+3.87f,z,1.1f,1.24f,4.22f,IRON,PLATE);
            box(x,y+.67f,z,.96f,.71f,3.88f,TYRE,BEAM);
            for (int dir:BOTH) {
                box(x,y+2.29f,z+dir*1.72f,.87f,3.73f,.58f,TITANIUM,BEAM);
                box(x,y+1.97f,z+dir*2.036f,.49f,2.15f,.08f,GRAPHITE,RIB);
                lamp(x,y+2.43f,z+dir*2.09f,.12f,1.13f,.06f,WORK);
                box(x,y+.73f,z+dir*1.69f,1.16f,1.07f,.94f,IRON,PLATE);
                box(x,y+.67f,z+dir*2.18f,.89f,.32f,.11f,WHITE,STRIPE);
                float brake=x+s*.6f;
                box(brake,y+1.17f,z+dir*1.1f,.68f,1.28f,1.18f,GRAPHITE,LOUVRE);
                lamp(brake,y+.51f,z+dir*1.1f,.58f,.18f,1.11f,WORK);
                if (detail) {
                    for (int k=0;k<3;k++) {
                        box(brake,y+1.44f+k*.33f,z+dir*1.1f,.84f,.13f,1.24f,STEEL);
                    }
                }
            }
        }
    }

    void lamp(float x,float y,float z,float w,float h,float d,int color) {
        int prior=light;
        light=LightTexture.FULL_BRIGHT;
        box(x,y,z,w,h,d,color,LAMP);
        light=prior;
    }

    void box(float x,float y,float z,float w,float h,float d,int color) {
        box(x,y,z,w,h,d,color,METAL);
    }

    void clipBelow(float y) { clip=y; }

    void box(float x,float y,float z,float w,float h,float d,int color,int tile) {
        if (clip>0 && y-h*.5f<clip) {
            h=y+h*.5f-clip;
            if (h<=0) return;
            y=clip+h*.5f;
        }
        prism(x,y,z,w*.5f,0,0,0,h*.5f,0,0,0,d*.5f,color,tile);
    }

    void beam(float ax,float ay,float az,float bx,float by,float bz,float w,int color) {
        rod(ax,ay,az,bx,by,bz,w,color,METAL);
    }

    void arc(float ax,float ay,float az,float bx,float by,float bz,float w,int color) {
        int prior=light;
        light=LightTexture.FULL_BRIGHT;
        rod(ax,ay,az,bx,by,bz,w,color,LAMP);
        light=prior;
    }

    private void rod(float ax,float ay,float az,float bx,float by,float bz,float w,int color,int tile) {
        float dx=bx-ax,dy=by-ay,dz=bz-az;
        float xy=(float)sqrt(dx*dx+dy*dy),len=(float)sqrt(dx*dx+dy*dy+dz*dz);
        if (len<.0001f) return;
        float u=xy<.0001f?1:dy/xy, b=xy<.0001f?0:-dx/xy, r=w*.5f;
        prism((ax+bx)*.5f,(ay+by)*.5f,(az+bz)*.5f,
                u*r,b*r,0,dx*.5f,dy*.5f,dz*.5f,b*dz*r/len,-u*dz*r/len,xy*r/len,color,tile);
    }

    // Top left, bottom left, bottom right, top right. Mirrored faces keep their lettering upright.
    private static final int[] CORNERS={2,6,7,3, 4,0,1,5, 6,4,5,7, 3,1,0,2, 2,0,4,6, 7,5,1,3};
    private static final int[] LIGHT={256,112,227,188,183,201};

    private void prism(float x,float y,float z,float ux,float uy,float uz,float vx,float vy,float vz,
                       float wx,float wy,float wz,int color,int tile) {
        float left=((tile&3)*32+.5f)/128,top=((tile>>2)*32+.5f)/128;
        for (int i=0;i<24;i+=4) {
            int k=tile==LAMP ? 256 : LIGHT[i/4];
            int face=0xff000000|((color&0xff00ff)*k>>>8&0xff00ff)|((color&0xff00)*k>>>8&0xff00);
            for (int j=0;j<4;j++) {
                int bits=CORNERS[i+j];
                int u=(bits&1)==0?-1:1, b=(bits&2)==0?-1:1, w=(bits&4)==0?-1:1;
                matrix.transformPosition(x+u*ux+b*vx+w*wx,y+u*uy+b*vy+w*wy,z+u*uz+b*vz+w*wz,v);
                mesh.vertex(v.x,v.y,v.z).color(face).uv(left+(j>=2?31/128f:0),top+(j==1 || j==2?31/128f:0))
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0,1,0).endVertex();
            }
        }
    }
}
