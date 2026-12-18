package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchiveTerminal;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Free-standing two-sided archive reader. Millimetres in the terminal's local frame. */
final class ClientHubArchiveStand {
    private static final int INK=0x060e19, SEAL=0x0d1826, GRAPHITE=0x223146, STEEL=0x586e83,
            TITANIUM=0xa9bbc4, PORCELAIN=0xe6e5d9, BRASS=0xb17a39, GOLD=0xffc270;
    private static final BufferBuilder MESH=new BufferBuilder(32768);
    private static final Matrix4f VIEW=new Matrix4f();

    private ClientHubArchiveStand() {}

    static void draw(RenderLevelStageEvent e, boolean hover) {
        var eye=e.getCamera().getPosition();
        double x=HubArchiveTerminal.X-eye.x, y=HubArchiveTerminal.Y-eye.y, z=HubArchiveTerminal.Z-eye.z;
        VIEW.set(e.getPoseStack().last().pose()).translate((float)x,(float)y,(float)z)
                .rotateY(HubArchiveTerminal.ANGLE).scale(.001f);
        boolean near=x*x+y*y+z*z<12*12;
        int light=hover ? 0xb4ffff : 0x36deee;
        MESH.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        // The entire housing is opaque. Each pass makes one face and its right
        // edge with outward winding, so the two sides can share a single draw.
        for (int face=0;face<2;face++) {
            if (face==1) VIEW.rotateY((float)Math.PI);
            pedestal(near,light);
            desk(near,light);
            bezel(near,light);
        }
        v(-1460,2520,110,TITANIUM); v(1460,2520,110,TITANIUM);
        v(1460,2520,-110,PORCELAIN); v(-1460,2520,-110,PORCELAIN);
        var shader=RenderSystem.getShader();
        var color=RenderSystem.getShaderColor();
        float r=color[0],g=color[1],b=color[2],a=color[3];
        try {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            BufferUploader.drawWithShader(MESH.end());
        } finally {
            RenderSystem.setShaderColor(r,g,b,a);
            RenderSystem.setShader(()->shader);
        }
    }

    private static void pedestal(boolean near,int light) {
        band(0,1190,404,42,1190,404,INK,GRAPHITE);
        band(42,1190,404,61,1220,420,SEAL,STEEL);
        band(61,1220,420,112,1220,420,GRAPHITE,STEEL);
        band(112,1220,420,160,1120,310,TITANIUM,STEEL);
        band(160,1120,310,570,1120,310,GRAPHITE,INK);
        band(570,1120,310,628,1180,340,INK,STEEL);
        band(628,1180,340,680,1390,450,SEAL,GRAPHITE);
        band(680,1390,450,736,1390,450,STEEL,TITANIUM);
        panel(0,1860,74,95,424,INK,SEAL);
        panel(0,1590,81,91,427,0x1ba6be,light);
        for (int side=-1;side<=1;side+=2) {
            int leg=side*923;
            panel(leg,288,160,564,314,STEEL,PORCELAIN);
            panel(leg,208,182,535,318,TITANIUM,STEEL);
            panel(leg,142,210,535,321,GRAPHITE,INK);
            panel(leg,44,246,515,324,BRASS,GOLD);
            panel(side*485,430,227,499,315,STEEL,GRAPHITE);
            panel(side*485,414,240,491,318,SEAL,INK);
            if (near) {
                for (int i=0;i<5;i++)
                    panel(side*485,360,260+45*i,287+45*i,322,GRAPHITE,STEEL);
                for (int i=0;i<3;i++)
                    panel(leg,66,278+70*i,290+70*i,328,SEAL,STEEL);
            }
        }
        // Stacked cartridges in the recessed central bay.
        panel(0,432,161,570,315,STEEL,GRAPHITE);
        panel(0,390,185,550,318,INK,SEAL);
        for (int i=0;i<3;i++) {
            int y=208+110*i;
            panel(0,342,y,y+84,322,GRAPHITE,STEEL);
            panel(-49,188,y+22,y+48,325,INK,SEAL);
            panel(112,58,y+27,y+52,325,i==2?BRASS:0x208798,i==2?GOLD:light);
        }
    }

    private static void desk(boolean near,int light) {
        // Slanted fascia, y = 961 - z/2. Keep the key caps on that same slope.
        band(736,1390,450,876,1390,170,STEEL,GRAPHITE);
        pad(0,1550,182,436,2,INK,SEAL);
        pad(0,1190,200,415,5,0x143445,INK);
        if (near) {
            for (int i=-5;i<=5;i++) {
                int x=104*i;
                pad(x,93,220,267,8,STEEL,GRAPHITE);
                pad(x,93,278,327,8,i==5?light:TITANIUM,STEEL);
                if (Math.abs(i)>2) pad(x,93,338,391,8,STEEL,GRAPHITE);
            }
            pad(0,499,338,391,8,TITANIUM,STEEL);
        }
        for (int side=-1;side<=1;side+=2) {
            int x=side*1060;
            pad(x,472,183,430,2,PORCELAIN,TITANIUM);
            pad(x,404,199,414,5,GRAPHITE,INK);
            pad(x,334,224,351,8,0x0b263e,0x166782);
            pad(x,294,276,294,11,0x1babcb,light);
            pad(x,240,370,387,8,BRASS,GOLD);
            for (int i=0;i<3;i++)
                pad(side*682,78,221+i*60,249+i*60,5,i==0?light:STEEL,GRAPHITE);
        }
    }

    private static void bezel(boolean near,int light) {
        // The glass is supplied by ClientHubBoard at |z|=135. No trim crosses
        // the opening x = ±1375, y = 900..2400.
        band(876,1390,170,900,1500,120,STEEL,SEAL);
        band(900,1500,120,2400,1500,120,SEAL,GRAPHITE);
        band(2400,1500,120,2480,1500,142,SEAL,STEEL);
        band(2480,1500,142,2520,1460,110,TITANIUM,PORCELAIN);
        panel(0,2830,2403,2468,146,GRAPHITE,SEAL);
        panel(0,448,2414,2468,150,INK,STEEL);
        panel(0,204,2427,2451,153,0x1999b6,light);
        for (int side=-1;side<=1;side+=2) {
            int x=side*1438;
            panel(x,108,906,2447,142,STEEL,TITANIUM);
            panel(x,92,1040,2260,145,SEAL,GRAPHITE);
            panel(x,40,1120,2180,148,0x145568,0x237981);
            panel(x,18,1140,2160,151,0x24869e,light);
            panel(x,114,991,1028,153,BRASS,GOLD);
            panel(x,114,2272,2309,153,BRASS,GOLD);
            if (near) {
                for(int i=0;i<4;i++) panel(x,78,1280+240*i,1299+240*i,155,SEAL,STEEL);
                panel(x,36,939,975,154,SEAL,GRAPHITE);
                panel(x,36,2334,2370,154,SEAL,GRAPHITE);
                for(int i=0;i<7;i++)
                    panel(side*(1190+i*26),14,2414,2454,151,INK,STEEL);
            }
        }
    }

    private static void v(int x,int y,int z,int rgb) {
        MESH.vertex(VIEW,x,y,z).color(0xff000000|rgb).endVertex();
    }

    private static void band(int y,int w,int d,int top,int tw,int td,int low,int high) {
        v(-w,y,d,low); v(w,y,d,low); v(tw,top,td,high); v(-tw,top,td,high);
        int bottom=ClientHubTransitMesh.shade(low,165), upper=ClientHubTransitMesh.shade(high,165);
        v(w,y,d,bottom); v(w,y,-d,bottom); v(tw,top,-td,upper); v(tw,top,td,upper);
    }

    private static void panel(int x,int width,int y,int top,int z,int low,int high) {
        int l=x-width/2,r=x+width/2;
        v(l,y,z,low); v(r,y,z,low); v(r,top,z,high); v(l,top,z,high);
    }

    private static void pad(int x,int width,int back,int front,int rise,int low,int high) {
        int l=x-width/2,r=x+width/2;
        int bottom=961-front/2+rise, top=961-back/2+rise;
        v(l,bottom,front,low); v(r,bottom,front,low); v(r,top,back,high); v(l,top,back,high);
    }
}
