package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.ClientOrbitalReactor.*;
import static java.lang.Math.*;

/** Modulate the baked station in its original projection. No texture regeneration during ignition. */
final class ClientOrbitalPower {
    private static final int COLS=48, ROWS=24, STRIDE=COLS+1;
    private static final Node[] GRID=new Node[STRIDE*(ROWS+1)];
    private static final List<Beacon> BEACONS=new ArrayList<>();

    private record Node(float u,float v,int sector,float radius) {
        void vertex(VertexConsumer out, Matrix4f frame, ClientHubCircuits.Frame state) {
            float power=state.power(sector,radius);
            float reserve=(1-power)*(1-.83f*state.blackout());
            out.vertex(frame,u-.5f,.25f-v*.5f,0)
                    .color(power+.31f*reserve,power+.41f*reserve,power+.55f*reserve,1)
                    .uv(u,v).endVertex();
        }
    }

    private record Beacon(int u,int v,int sector,int radius,float distance,boolean west) {}

    static {
        for (int j=0;j<=ROWS;j++) for (int i=0;i<=COLS;i++) {
            float u=(float)i/COLS, v=(float)j/ROWS;
            double a=(1280*u-640)/SCALE, b=(640*v-320)/SCALE/UP;
            int x=(int)round(C*a+S*b), z=(int)round(-S*a+C*b);
            GRID[j*STRIDE+i]=new Node(u,v,ClientHubCircuits.sector(x,z),ClientHubCircuits.waveDistance(x,z));
        }
        for (int i=0;i<32;i++) {
            double angle=2*PI*i/32;
            add(angle,231);
            if (i%4==0) for (int r=42;r<=210;r+=28) add(angle,r);
        }
    }

    private ClientOrbitalPower() {}

    private static void add(double angle,int r) {
        int x=(int)round(r*cos(angle)), z=(int)round(r*sin(angle));
        BEACONS.add(new Beacon((int)round(x(x,z)),(int)round(y(x,-1,z)),ClientHubCircuits.sector(x,z),r,
                ClientHubCircuits.waveDistance(x,z),x<0));
    }

    static void station(VertexConsumer out,Matrix4f frame,ClientHubCircuits.Frame state) {
        for (int row=0;row<ROWS;row++) for (int col=0;col<COLS;col++) {
            int k=row*STRIDE+col;
            GRID[k].vertex(out,frame,state);
            GRID[k+STRIDE].vertex(out,frame,state);
            GRID[k+STRIDE+1].vertex(out,frame,state);
            GRID[k+1].vertex(out,frame,state);
        }
    }

    static void lights(VertexConsumer out,Matrix4f frame,ClientHubCircuits.Frame state,float pulse) {
        for (var b:BEACONS) {
            float power=state.power(b.sector,b.distance);
            float wave=state.wave(b.distance);
            int color=b.west?0x59dfff:0xffbe61;
            float strength=1-state.blackout();
            if (wave>.01f) {
                ClientOrbitalSky.glow(out,frame,b.u,b.v,33,(int)(210*wave)<<24|color);
                ClientOrbitalSky.glow(out,frame,b.u,b.v,14,(int)(250*wave)<<24|0xffffff);
            } else if (power>.5f) {
                ClientOrbitalSky.glow(out,frame,b.u,b.v,9,(int)(168*power)<<24|color);
            } else if (b.radius==231 || b.radius==98 || b.radius==182) {
                ClientOrbitalSky.glow(out,frame,b.u,b.v,12,(int)((105+125*pulse)*strength)<<24|0xff3926);
            }
        }
    }
}
