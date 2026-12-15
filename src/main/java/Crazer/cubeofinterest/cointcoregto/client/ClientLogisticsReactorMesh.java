package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Visible voxel surfaces of a built-in hub blueprint. No world, model bakery or block registry access. */
final class ClientLogisticsReactorMesh {
    static final int X=1, Y=2, Z=4, GHOST=8, LAMP=16;
    private final int width,plane,mid;
    private final int[] cell,counts;
    private final BitSet installed=new BitSet();
    private final int[] address, mask;
    final List<Part> parts;
    final int radius,height,coreY;
    final float centerY,frameWidth,frameHeight;
    final int[] order, tint;
    int size, center;
    private int quadrant=-1;

    ClientLogisticsReactorMesh(List<Part> parts) {
        this(parts,0,0,-1);
    }

    ClientLogisticsReactorMesh(List<Part> parts,int radius,int height,int coreY) {
        this.parts=parts;
        // Standalone previews can supply a raw blueprint. The live view and replay
        // pass the bounds of the saved layout, never the subset already installed.
        int reach=0;
        for (Part p:parts) {
            int x=Math.abs(p.x()),z=Math.abs(p.z());
            radius=Math.max(radius,Math.max(x,z));
            height=Math.max(height,p.y()+1);
            reach=Math.max(reach,(2*x+1)*(2*x+1)+(2*z+1)*(2*z+1));
        }
        this.radius=radius;
        this.height=height;
        centerY=(height-1)*.5f;
        this.coreY=coreY<0?(int)centerY:coreY;
        width=2*radius+3;
        plane=width*width;
        mid=2*radius+height/2;
        cell=new int[plane*(height+2)];
        counts=new int[mid*2+2];
        // A fixed orbit envelope avoids zoom pumping while the model rotates.
        frameWidth=Math.max(2*radius+11,(float)Math.sqrt(reach)+4);
        frameHeight=Math.max(height*1.35f,(float)Math.sqrt(reach+height*height)+2);
        int n=parts.size();
        order=new int[n];
        address=new int[n];
        tint=new int[n];
        mask=new int[n];
        for (int i=0;i<n;i++) {
            Part part=parts.get(i);
            int index=part.x()+radius+1+width*(part.z()+radius+1)+plane*(part.y()+1);
            address[i]=index;
            cell[index]=i+1;
            tint[i]=color(part.block());
        }
    }

    private boolean exposed(int address,boolean solid) {
        int id=cell[address];
        return id==0 || solid && !installed.get(id-1);
    }

    private int layer(Part p,int sx,int sy,int sz) {
        return mid+sx*p.x()+sy*(p.y()-height/2)+sz*p.z();
    }

    // Along a camera ray all three signed voxel indices are monotone. Their sum gives a
    // back-to-front order valid across the whole octant, including through the open chamber.
    void update(BitSet owned,int sx,int sy,int sz) {
        int key=(sx>0?X:0)|(sy>0?Y:0)|(sz>0?Z:0);
        if (quadrant==key && installed.equals(owned)) return;
        quadrant=key;
        installed.clear();
        installed.or(owned);
        Arrays.fill(counts,0);
        for (int i=0;i<address.length;i++) {
            int at=address[i];
            boolean solid=owned.get(i);
            int faces=(exposed(at+sx,solid)?X:0)|(exposed(at+sy*plane,solid)?Y:0)
                    |(exposed(at+sz*width,solid)?Z:0);
            mask[i]=faces;
            if (faces==0) continue;
            if (!solid) mask[i]|=GHOST;
            else if ((tint[i]&0x1000000)!=0) mask[i]|=LAMP;
            counts[layer(parts.get(i),sx,sy,sz)]++;
        }
        size=0;
        for (int j=0;j<counts.length;j++) {
            int n=counts[j];
            counts[j]=size;
            size+=n;
        }
        center=counts[mid+sy*(coreY-height/2)];
        for (int i=0;i<address.length;i++) if (mask[i]!=0) {
            order[counts[layer(parts.get(i),sx,sy,sz)]++]=(i<<5)|mask[i];
        }
    }

    private static int color(String block) {
        return switch(block) {
            case "minecraft:white_concrete","xtonesreworked:zane_block_0" -> 0xd9e8f4;
            case "minecraft:smooth_stone","xtonesreworked:lave_block_1" -> 0x9caec6;
            case "minecraft:polished_deepslate","xtonesreworked:azur_block_10" -> 0x4e637b;
            case "minecraft:deepslate_tiles","xtonesreworked:tank_block_7" -> 0x394659;
            case "minecraft:polished_blackstone","xtonesreworked:vect_block_1" -> 0x303b50;
            case "minecraft:black_concrete","xtonesreworked:azur_block_14" -> 0x1b2537;
            case "minecraft:waxed_cut_copper","xtonesreworked:sols_block_10" -> 0xaf8460;
            case "minecraft:orange_concrete" -> 0xe89948;
            case "minecraft:orange_stained_glass" -> 0xffb565;
            case "minecraft:light_blue_concrete" -> 0x32b5ce;
            case "minecraft:light_blue_stained_glass" -> 0x50e2fa;
            case "minecraft:sea_lantern" -> 0x199fbff;
            case "minecraft:ochre_froglight" -> 0x1ffe9a7;
            default -> 0x7697ac;
        };
    }
}
