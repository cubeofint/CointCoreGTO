package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/** Local draft only. Neither the occupancy check nor the preview can reserve the site. */
record ClientHubReactorPlacement(BlockPos center, int turns, int radius, int height) {
    BlockPos min() { return center.offset(-radius,0,-radius); }
    BlockPos max() { return center.offset(radius,height-1,radius); }

    ClientHubReactorPlacement shift(Direction direction,int amount) {
        return new ClientHubReactorPlacement(center.relative(direction,amount),turns,radius,height);
    }

    ClientHubReactorPlacement rotate() {
        return new ClientHubReactorPlacement(center,(turns+1)&3,radius,height);
    }

    interface Column {
        boolean occupied(BlockPos pos);
    }

    interface Chunks {
        // Null means that the client has not received the chunk.
        Column loaded(int x,int z);
    }

    record Inspection(int count,boolean missing,List<BlockPos> markers) {}

    /** Use the same inclusive volume and X/Y/Z iteration order as the server, including hollow areas. */
    Inspection inspect(Chunks chunks) {
        var lo=min();
        var hi=max();
        int count=0;
        boolean missing=false;
        var markers=new ArrayList<BlockPos>();
        for (int cx=lo.getX()>>4;cx<=hi.getX()>>4;cx++) {
            for (int cz=lo.getZ()>>4;cz<=hi.getZ()>>4;cz++) {
                Column chunk=chunks.loaded(cx,cz);
                if (chunk==null) {
                    missing=true;
                    continue;
                }
                for (BlockPos p:BlockPos.betweenClosed(Math.max(lo.getX(),cx*16),lo.getY(),Math.max(lo.getZ(),cz*16),
                        Math.min(hi.getX(),cx*16+15),hi.getY(),Math.min(hi.getZ(),cz*16+15))) {
                    if (chunk.occupied(p)) {
                        count++;
                        if (markers.size()<128) markers.add(p.immutable());
                    }
                }
            }
        }
        return new Inspection(count,missing,List.copyOf(markers));
    }

    /** Face masks in blueprint space. Keep the opaque face behind a glass cover. */
    static int[] surfaces(List<Part> parts,int radius,int height) {
        int width=radius*2+3,plane=width*width;
        Part[] cells=new Part[plane*(height+2)];
        int[] index=new int[parts.size()];
        for (int i=0;i<parts.size();i++) {
            var p=parts.get(i);
            index[i]=(p.y()+1)*plane+(p.z()+radius+1)*width+p.x()+radius+1;
            cells[index[i]]=p;
        }
        int[] masks=new int[parts.size()];
        for (var face:Direction.values()) {
            int offset=face.getStepX()+width*face.getStepZ()+plane*face.getStepY();
            for (int i=0;i<parts.size();i++) {
                var other=cells[index[i]+offset];
                if (other==null || glass(other) && !other.block().equals(parts.get(i).block()))
                    masks[i]|=1<<face.ordinal();
            }
        }
        return masks;
    }

    static boolean glass(Part part) { return part.block().endsWith("_stained_glass"); }
}
