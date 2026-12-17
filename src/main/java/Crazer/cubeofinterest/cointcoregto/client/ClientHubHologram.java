package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubHorizon.Projection;
import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.Part;
import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.State;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

import java.util.BitSet;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAurora.*;

/** Static outer skin, batched in installation order. Only rebuild batches touched by a drone pass. */
final class ClientHubHologram implements AutoCloseable {
    private static final int BATCH=2048;
    private static final int[][] AXES={{1,0,0},{0,1,0},{0,0,1}};
    private final List<Part> parts=HubReactorAurora.preview();
    private final byte[] faces=surface(parts);
    private final VertexBuffer[] mesh=new VertexBuffer[(parts.size()+BATCH-1)/BATCH];
    private final BitSet dirty=new BitSet();
    private final BufferBuilder out=new BufferBuilder(256*1024);
    private Projection current;

    static byte[] surface(List<Part> parts) {
        int width=2*RADIUS+3;
        int[] stride={1,width*width,width};
        var volume=new BitSet(width*width*(HEIGHT+2));
        int[] indices=new int[parts.size()];
        for (int i=0;i<parts.size();i++) {
            Part p=parts.get(i);
            indices[i]=((p.y()+1)*width+p.z()+RADIUS+1)*width+p.x()+RADIUS+1;
            volume.set(indices[i]);
        }
        byte[] faces=new byte[parts.size()];
        for (int i=0;i<parts.size();i++) for (int side=0;side<6;side++)
            if (!volume.get(indices[i]+stride[side/2]*((side&1)==0?1:-1))) faces[i]|=1<<side;
        return faces;
    }

    void update(Projection next) {
        if (current==null) dirty.set(0,mesh.length);
        else {
            var diff=(BitSet)next.installed().clone();
            diff.xor(current.installed());
            for (int i=diff.nextSetBit(0);i>=0;i=diff.nextSetBit((i/BATCH+1)*BATCH)) dirty.set(i/BATCH);
        }
        current=next;
    }

    boolean matches(State s) {
        return current!=null && s.center().equals(current.center()) && s.turns()==current.turns()
                && s.layout()==current.layout();
    }

    static float intensity(int stage,long now) {
        // At reserve power a missing sync pulse briefly kills the image. No full-screen white flashes.
        float strength=1-Math.min(1,Math.max(0,stage)/4f);
        long phase=Math.floorMod(now,9800);
        float dropout=phase<105 ? .97f : phase>255 && phase<315 ? .65f : 0;
        return (.86f+.10f*(float)Math.sin(now*.002))*(1-strength*dropout);
    }

    void draw(Matrix4f model,Matrix4f projection,long now,int stage) {
        float[] color=RenderSystem.getShaderColor().clone();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            for (int i=dirty.nextSetBit(0);i>=0;i=dirty.nextSetBit(i+1)) bake(i);
            // Brightness carries the scan pattern. Opaque depth-tested pixels keep the sky,
            // deck and the far side of the model out of the projected surfaces.
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            float brightness=intensity(stage,now);
            RenderSystem.setShaderColor(brightness,brightness,brightness,1);
            renderMesh(model,projection);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    private void renderMesh(Matrix4f model,Matrix4f projection) {
        for (var batch:mesh) if (batch!=null) {
            batch.bind();
            batch.drawWithShader(model,projection,GameRenderer.getPositionColorShader());
        }
    }

    private void bake(int batch) {
        if (mesh[batch]!=null) { mesh[batch].close(); mesh[batch]=null; }
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        int start=batch*BATCH, end=Math.min(parts.size(),start+BATCH);
        emit(parts,faces,current.installed(),start,end,(x,y,z,rgb,level)->
                out.vertex(x,y,z).color((rgb>>16)*level/255,((rgb>>8)&255)*level/255,
                        (rgb&255)*level/255,255).endVertex());
        var data=out.endOrDiscardIfEmpty();
        if (data!=null) {
            mesh[batch]=new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh[batch].bind();
            mesh[batch].upload(data);
        }
        dirty.clear(batch);
    }

    interface Vertex { void put(float x,float y,float z,int rgb,int brightness); }

    static void emit(List<Part> parts,byte[] faces,BitSet installed,int start,int end,Vertex vertex) {
        for (int i=installed.nextClearBit(start);i<end;i=installed.nextClearBit(i+1)) {
            int mask=faces[i];
            if (mask==0) continue;
            var p=parts.get(i);
            boolean light=p.block().contains("light") || p.block().contains("lantern");
            int rgb=light ? 0xf0ffff : switch (p.side()) {
                case 0 -> 0x31caff;
                case 1 -> 0xffb051;
                default -> 0xa6f7ff;
            };
            for (int side=0;side<6;side++) if ((mask&(1<<side))!=0) {
                int axis=side/2, sign=(side&1)==0?1:-1;
                // u x v points outwards. A thin luminous strip traces the horizontal block courses.
                int u=axis==0?2:0, v=3-u-axis;
                int winding=axis==2 ? sign : -sign;
                int[] normal=AXES[axis], a=AXES[u], b=AXES[v];
                float x=p.x()+normal[0]*sign*.5f, y=p.y()+.5f+normal[1]*sign*.5f, z=p.z()+normal[2]*sign*.5f;
                int shade=light?220:axis==1?(sign>0?142:58):axis==0?89:116;
                quad(vertex,x,y,z,a,b,winding,-.5f,.415f,rgb,shade);
                quad(vertex,x,y,z,a,b,winding,.415f,.5f,rgb,light?255:axis==1?187:240);
            }
        }
    }

    private static void quad(Vertex vertex,float x,float y,float z,int[] a,int[] b,int winding,float bottom,float top,int rgb,int brightness) {
        for (int c=0;c<4;c++) {
            float u=(c==0 || c==3 ? -.5f:.5f)*winding, v=c<2?bottom:top;
            vertex.put(x+a[0]*u+b[0]*v,y+a[1]*u+b[1]*v,z+a[2]*u+b[2]*v,rgb,brightness);
        }
    }

    @Override public void close() {
        for (var v:mesh) if (v!=null) v.close();
    }
}
