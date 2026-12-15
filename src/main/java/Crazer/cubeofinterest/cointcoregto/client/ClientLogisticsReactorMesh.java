package Crazer.cubeofinterest.cointcoregto.client;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.*;

/** Visible voxel surfaces of a built-in hub blueprint. No world, model bakery or block registry access. */
final class ClientLogisticsReactorMesh {
    private static final int WIDTH=RADIUS*2+3, PLANE=WIDTH*WIDTH, MID=RADIUS*2+HEIGHT/2;
    static final int X=1, Y=2, Z=4, GHOST=8, LAMP=16;
    private final int[] cell=new int[PLANE*(HEIGHT+2)], counts=new int[2*MID+2];
    private final BitSet installed=new BitSet();
    private final int[] address, mask;
    final List<Part> parts;
    final int[] order, tint;
    int size, center;
    private int quadrant=-1;

    ClientLogisticsReactorMesh(List<Part> parts) {
        this.parts=parts;
        int n=parts.size();
        order=new int[n];
        address=new int[n];
        tint=new int[n];
        mask=new int[n];
        for (int i=0;i<n;i++) {
            Part part=parts.get(i);
            int index=part.x()+RADIUS+1+WIDTH*(part.z()+RADIUS+1)+PLANE*(part.y()+1);
            address[i]=index;
            cell[index]=i+1;
            tint[i]=color(part.block());
        }
    }

    private boolean exposed(int address,boolean solid) {
        int id=cell[address];
        return id==0 || solid && !installed.get(id-1);
    }

    private static int layer(Part p,int sx,int sy,int sz) {
        return MID+sx*p.x()+sy*(p.y()-HEIGHT/2)+sz*p.z();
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
            int faces=(exposed(at+sx,solid)?X:0)|(exposed(at+sy*PLANE,solid)?Y:0)
                    |(exposed(at+sz*WIDTH,solid)?Z:0);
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
        center=counts[MID];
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
