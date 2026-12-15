package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** One small, nearest-filtered sheet for all the steelwork, cut markings and stencils. */
final class ClientHubFreightAtlas {
    static final int METAL=0, PLATE=1, RIB=2, LOUVRE=3, STRIPE=4, TREAD=5, BEAM=6, HATCH=7;
    static final int BAY1=8, BAY2=9, MARK=10, GRILLE=11, WINDOW=12, LAMP=13, LABEL=14, BLACK=15;
    private static final int[] ZERO={14,27,27,27,27,27,14};
    private static final int[] ONE={6,14,6,6,6,6,15};
    private static final int[] TWO={30,3,3,14,24,24,31};
    private static RenderType steel;

    static RenderType steel() {
        if (steel==null) {
            var image=new NativeImage(128,128,false);
            for (int tile=0;tile<16;tile++) for (int y=0;y<32;y++) for (int x=0;x<32;x++) {
                int rgb=texel(tile,x,y);
                image.setPixelRGBA((tile%4)*32+x,(tile/4)*32+y,0xff000000
                        | (rgb&255)<<16 | rgb&0xff00 | (rgb>>16)&255);
            }
            var texture=Minecraft.getInstance().getTextureManager().register("coint_freight",new DynamicTexture(image));
            steel=RenderType.entityCutoutNoCull(texture);
        }
        return steel;
    }

    private static int gray(int light) { return light*0x010101; }

    private static int texel(int type,int x,int y) {
        int a=Math.min(x,31-x), b=Math.min(y,31-y), edge=Math.min(a,b);
        int noise=((x*431+y*843+type*683)^(x*13*y*123))&15;
        int metal=228+noise+(y*7%5)*2;
        if (type==BLACK) return 0xffffff;
        if (type==METAL) return gray(metal);
        if (type==LAMP) return gray(b==0 || a==0 ? 190 : x%8==0 ? 213:255);
        if (type==STRIPE) {
            if (b==0) return 0x252729;
            return ((x+y/4)&7)<4?0xe7bd58:0x24262a;
        }
        if (type==GRILLE) return gray((y&3)==0 || (x&3)==0 ? 146+noise : 41+noise);
        if (type==WINDOW) {
            if (edge<2) return 0x151b1c;
            if (x==10 || x==21) return 0x445252;
            if ((x+y/2)%21<4) return y<16 ? 0x83a09c:0x576666;
            return y<6?0x263230:y<13?0x536866:y<23?0x394b4b:0x253132;
        }
        if (type==BEAM) return gray(b<3?metal:b==3?90:b==4?151:190+noise);
        if (type==TREAD) return gray(((x+((y/4)%2==0?y:-y))&7)<2 && y%4!=0?metal:164+noise);
        if (type==RIB) return gray(b<2?metal:switch(x&7){case 0,1->102;case 2->171;case 3->255;case 7->181;default->metal;});
        if (type==LOUVRE) return gray(edge<2?metal:switch(y&3){case 0->160;case 1->201;default->40+noise;});
        if (type==BAY1 || type==BAY2) {
            int dx=x-5,dy=y-8;
            if (dy>=0 && dy<14 && dx>=0 && dx<22) {
                int[] glyph=dx<10?ZERO:type==BAY1?ONE:TWO;
                int col=dx<10?dx:dx-12;
                if (col>=0 && (glyph[dy/2] & 16>>(col/2))!=0) return 0xe9ebe5;
            }
            if (x>=5 && x<27 && (y==25 || y==26)) return x<13?0xe7c274:0x747776;
            return gray(38+noise/3);
        }
        if (type==MARK) {
            if (b>4 && ((a>=5 && a<=8 && b>=8) || (a>=9 && a<=15 && b<=8 && b>=5))) return 0xe9e9df;
            if (a>9 && b>10 && y+x>=27 && x+y<=34) return 0xf0cd73;
            return gray(35+noise/2);
        }
        if (type==LABEL) {
            if (x<=5 && y>5 && y<26) return 0xe7bd58;
            if (x>8 && x<28 && (y<19?y>5 && ((x*13)&7)<4:y==22 || y==25 && x<19)) return 0xb7b9b4;
            return 0x292d30;
        }
        if (edge==0) return gray(78);
        if (edge==1) return gray(x==1 || y==1?255:154);
        if (a<=4 && a>=3 && b<=4 && b>=3) return gray(87);
        if (type==HATCH) {
            if (a==6 && b>=6 || b==6 && a>=6) return gray(83);
            if (edge>6) return gray(x>=12 && x<20 && y>=9 && y<12?74:184+noise);
        }
        return gray(metal-7);
    }

    private ClientHubFreightAtlas() {}
}
