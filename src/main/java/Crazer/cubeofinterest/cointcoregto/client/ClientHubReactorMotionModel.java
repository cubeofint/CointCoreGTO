package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.Asset;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** Geometry is shared by the designer's viewport and the hub. No world or inventory writes. */
final class ClientHubReactorMotionModel implements AutoCloseable {
    private static final float RAD=(float)Math.PI/180;
    private static final int LIGHT=LightTexture.FULL_BRIGHT,OVERLAY=OverlayTexture.NO_OVERLAY;
    // Corner bits are X, Y, Z. UV order is upper left, lower left, lower right, upper right.
    private static final int[][] SIDES={{3,1,0,2},{7,5,1,3},{6,4,5,7},{2,0,4,6},{2,6,7,3},{4,0,1,5}};
    private static final int[] SHADE={213,189,228,195,255,158};
    private final Map<Skin,ResourceLocation> textures=new IdentityHashMap<>();
    private final Asset asset;
    private final Minecraft mc=Minecraft.getInstance();

    ClientHubReactorMotionModel(Asset asset) {this.asset=asset;}
    /** A bundled, fully opaque model with no reference-world cells. */
    ClientHubReactorMotionModel() {this.asset=null;}
    static Vec point(int cell,Asset asset) {
        var s=asset.layout();return new Vec(cell/s.depth()%s.width(),cell/s.depth()/s.width(),cell%s.depth());
    }
    private ResourceLocation texture(Skin skin) {
        ResourceLocation existing=textures.get(skin);
        if(existing!=null)return existing;
        try {
            NativeImage img;
            if(skin==null){img=new NativeImage(1,1,false);img.setPixelRGBA(0,0,-1);}
            else {
                // NativeImage.read(byte[]) uses the tiny thread-local LWJGL stack in 1.20.1.
                var bytes=skin.png();
                var buffer=org.lwjgl.system.MemoryUtil.memAlloc(bytes.length);
                try {img=NativeImage.read(buffer.put(bytes).flip());}
                finally {org.lwjgl.system.MemoryUtil.memFree(buffer);}
            }
            var id=mc.getTextureManager().register("coint_project_motion",new DynamicTexture(img));
            textures.put(skin,id);
            return id;
        }catch(IOException ex){throw new IllegalArgumentException("Не удалось прочитать встроенную PNG-текстуру.",ex);}
    }
    void prepare(HubReactorMotion model) {
        for(var skin:model.skins())texture(skin);
        var it=textures.entrySet().iterator();
        while(it.hasNext()){
            var pair=it.next();
            if(pair.getKey()!=null && !model.skins().contains(pair.getKey())) {
                mc.getTextureManager().release(pair.getValue());it.remove();
            }
        }
    }
    public void close(){
        for(var t:textures.values())mc.getTextureManager().release(t);
        textures.clear();
    }
    private static Quaternionf rotation(Vec v) {return new Quaternionf().rotationZYX(v.z()*RAD,v.y()*RAD,v.x()*RAD);}
    static Matrix4f[] matrices(HubReactorMotion model,int time){
        return matrices(model,new Frame(0,model.active(),time,time,false,-1,1));
    }
    static Matrix4f[] matrices(HubReactorMotion model,Frame frame){
        var transforms=new Matrix4f[model.parts().size()];
        var clip=model.clips().get(frame.clip());
        var previous=frame.from()<0?null:model.clips().get(frame.from());
        int time=frame.ms();
        for(int i=0;i<transforms.length;i++){
            var p=model.parts().get(i);
            Vec pos=clip.sample(i,Track.POSITION,time);
            var rot=rotation(clip.sample(i,Track.ROTATION,time).add(p.base()));
            Vec scale=clip.sample(i,Track.SCALE,time);
            if(previous!=null){
                int end=previous.length();
                pos=previous.sample(i,Track.POSITION,end).mix(pos,frame.mix());
                scale=previous.sample(i,Track.SCALE,end).mix(scale,frame.mix());
                rot=rotation(previous.sample(i,Track.ROTATION,end).add(p.base())).slerp(rot,frame.mix());
            }
            pos=pos.add(p.pivot());
            var matrix=p.parent()<0?new Matrix4f():new Matrix4f(transforms[p.parent()]);
            transforms[i]=matrix.translate(pos.x(),pos.y(),pos.z()).rotate(rot)
                    .scale(scale.x(),scale.y(),scale.z()).translate(-p.pivot().x(),-p.pivot().y(),-p.pivot().z());
        }
        return transforms;
    }

    private void block(PoseStack pose,MultiBufferSource buffers,int index) {
        var state=Block.stateById(asset.states()[index]);
        if(state.isAir() || state.hasBlockEntity())return;
        Vec pos=point(asset.cells()[index],asset);
        pose.pushPose();
        try {
            pose.translate(pos.x()-.5,pos.y()-.5,pos.z()-.5);
            mc.getBlockRenderer().renderSingleBlock(state,pose,buffers,LIGHT,OVERLAY);
        }finally{pose.popPose();}
    }
    void draw(PoseStack pose,MultiBufferSource buffers,HubReactorMotion model,Matrix4f[] transforms,boolean reference) {
        if(reference && asset!=null){
            var mask=model.cells();
            int step=(asset.cells().length+1023)/1024;
            for(int i=0;i<asset.cells().length;i+=Math.max(1,step))if(!mask.get(asset.cells()[i]))block(pose,buffers,i);
        }
        if(transforms==null)return; // Only the static reference before the first threshold.
        for(int i=0;asset!=null && i<model.parts().size();i++) {
            var p=model.parts().get(i);
            if(p.cells().isEmpty())continue;
            pose.pushPose();
            try{
                pose.mulPoseMatrix(transforms[i]);
                for(int cell:p.cells()){
                    int index=Arrays.binarySearch(asset.cells(),cell);
                    if(index>=0)block(pose,buffers,index);
                }
            }finally{pose.popPose();}
        }
        var corners=new Vector3f[8];
        Arrays.setAll(corners,i->new Vector3f());
        var m=new Matrix4f();
        ResourceLocation last=null;
        com.mojang.blaze3d.vertex.VertexConsumer out=null;
        for(var cube:model.cubes()){
            var p=cube.pivot();
            m.set(pose.last().pose()).mul(transforms[cube.part()]).translate(p.x(),p.y(),p.z())
                    .rotate(rotation(cube.rotation())).translate(-p.x(),-p.y(),-p.z());
            var a=cube.from();var b=cube.to();
            for(int i=0;i<8;i++)m.transformPosition((i&1)==0?a.x():b.x(),(i&2)==0?a.y():b.y(),(i&4)==0?a.z():b.z(),corners[i]);
            for(int i=0;i<6;i++) {
                var f=cube.faces().get(i);
                if(f.skin()==-2)continue;
                var loc=texture(f.skin()<0?null:model.skins().get(f.skin()));
                if (loc!=last) {
                    out=buffers.getBuffer(asset==null ? RenderType.entityCutoutNoCull(loc) : RenderType.entityTranslucent(loc));
                    last=loc;
                }
                int color=f.skin()<0?0xffffff&cube.color():0xffffff,shade=SHADE[i];
                for(int j=0;j<4;j++) {
                    var v=corners[SIDES[i][j]];int uv=(j+f.turn())%4;
                    out.vertex(v.x,v.y,v.z).color((color>>16)*shade/255,((color>>8)&255)*shade/255,(color&255)*shade/255,255)
                            .uv(uv<2?f.u():f.u2(),uv==0||uv==3?f.v():f.v2()).overlayCoords(OVERLAY).uv2(LIGHT).normal(0,1,0).endVertex();
                }
            }
        }
    }
}
