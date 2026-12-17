package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import static java.lang.Math.*;

/** One texture shared across screens. Only the sky is stretched, so the two worlds stay round. */
final class ClientLogisticsAtlas {
    private static final int WIDTH=640, SKY=240, WORLD=144, HEIGHT=SKY+WORLD;
    private static ResourceLocation texture;

    static ResourceLocation texture() {
        if (texture==null) {
            var image=new NativeImage(WIDTH,HEIGHT,true);
            for (int j=0;j<SKY;j++) for (int i=0;i<WIDTH;i++)
                image.setPixelRGBA(i,j,abgr(skyColor((i+.5)/WIDTH,(j+.5)/SKY)));
            for (int j=0;j<WORLD;j++) for (int i=0;i<WORLD;i++) {
                double dx=(2*i+1.0)/WORLD-1, dy=(2*j+1.0)/WORLD-1;
                double d=dx*dx+dy*dy;
                if (d>=1) continue;
                double z=sqrt(1-d);
                image.setPixelRGBA(i,SKY+j,abgr(surface(dx,dy,z,false)));
                image.setPixelRGBA(i+WORLD,SKY+j,abgr(surface(-dx,dy,z,true)));
            }
            texture=Minecraft.getInstance().getTextureManager().register("coint_dispatch",new DynamicTexture(image));
        }
        return texture;
    }

    static void sky(GuiGraphics g,int x,int y,int w,int h) {
        g.blit(texture(),x,y,w,h,0f,0f,WIDTH,SKY,WIDTH,HEIGHT);
    }

    static float planetU(int side) { return side*WORLD/(float)WIDTH; }
    static float planetV() { return SKY/(float)HEIGHT; }

    static void planet(GuiGraphics g,int x,int y,int radius,int side) {
        g.blit(texture,x-radius,y-radius,2*radius,2*radius,(float)(side*WORLD),(float)SKY,WORLD,WORLD,WIDTH,HEIGHT);
    }

    private static int abgr(int rgb) {
        return 0xff000000 | (rgb&255)<<16 | rgb&0xff00 | (rgb>>>16)&255;
    }

    private static int mix(int a,int b,double t) {
        int k=(int)(max(0,min(1,t))*256);
        return ((((a&0xff00ff)*(256-k)+(b&0xff00ff)*k)>>>8)&0xff00ff)
                | ((((a&0xff00)*(256-k)+(b&0xff00)*k)>>>8)&0xff00);
    }

    private static double hash(int x,int y) {
        int n=x*0x1f123bb5 ^ y*0x54fbd23b;
        n=(n^(n>>>16))*0x7feb352d;
        n=(n^(n>>>15))*0x846ca68b;
        return ((n^(n>>>16)) & 65535)/65535.0;
    }

    private static double noise(double x,double y) {
        int i=(int)floor(x), j=(int)floor(y);
        x-=i; y-=j;
        x*=x*(3-2*x); y*=y*(3-2*y);
        return (hash(i,j)*(1-x)+hash(i+1,j)*x)*(1-y)+(hash(i,j+1)*(1-x)+hash(i+1,j+1)*x)*y;
    }

    private static double field(double x,double y) {
        return .51*noise(x,y)+.26*noise(2.1*y,-2.1*x)+.14*noise(4.5*x,4.5*y)
                +.06*noise(10*y,10*x)+.03*noise(23*x,23*y);
    }

    private static int skyColor(double x,double y) {
        double veil=field(8*x,4*y);
        double ridge=abs(y-.82+1.06*x+.50*(veil-.5));
        double tint=max(0,1-ridge*1.6)*(.35+veil);
        int cloud=mix(0x134d68,0x423e79,x*1.5);
        int color=mix(0x060f20,cloud,tint*tint*.64);
        double dust=hash((int)(x*WIDTH),(int)(y*SKY));
        return mix(color,0xc0eaff,dust>.996?.17+(dust-.996)*85:dust*.016);
    }

    // Both planets face the hub. Sample the crust on the projected sphere and light it from above.
    private static int surface(double x,double y,double z,boolean lava) {
        double u=x+.46*z, v=y+.23*z;
        double relief=field(u*3.1+11,v*3.1);
        double light=.63*x-.64*y+.43*z;
        double detail=field(v*13,14*u);
        int color;
        if (lava) {
            double vein=abs(field(5*u+.46*detail,5*v+.4*relief)-.50);
            color=mix(0x321732,0xf97c32,relief*.95+detail*.36);
            color=mix(0x180f25,color,.16+light);
            color=mix(color,0xf23a12,1-vein*10);
            color=mix(color,0xffbb29,1.14-vein*18);
            color=mix(color,0xfff2ae,1-vein*40);
        } else {
            color=mix(0x073780,0x29dbff,(relief-.21)*2.6);
            if (relief>.526) color=mix(0x20bea9,0xa9eba0,(relief-.53)*3+detail-.4);
            double cloud=field(2.4*u,7*v+1.65*relief+.95*u*u);
            color=mix(color,0xe2fbff,max((cloud-.49)*4.5,(abs(y)+.3*detail-.97)*8));
            color=mix(0x06102b,color,.16+light);
        }
        double rim=1-z;
        color=mix(color,lava?0xff8224:0x42caff,rim*rim*(.7+light));
        return mix(color,lava?0xfff0a2:0xbfffff,(rim-.53)*2.5+.25*light);
    }

    private ClientLogisticsAtlas() {}
}
