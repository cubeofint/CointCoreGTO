package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.Reply;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Textured shell at the local origin. Moving and rotating it only changes a matrix. */
final class ClientHubReactorPreviewMesh implements AutoCloseable {
    private final VertexBuffer solid,glass;
    private final BakedModel atlasGeneration;

    ClientHubReactorPreviewMesh(Reply layout) {
        atlasGeneration=Minecraft.getInstance().getModelManager().getMissingModel();
        var masks=ClientHubReactorPlacement.surfaces(layout.previewParts(),layout.radius(),layout.height());
        var buffer=new BufferBuilder(512*1024);
        solid=bake(buffer,layout,masks,false);
        try {
            glass=bake(buffer,layout,masks,true);
        } catch (RuntimeException error) {
            if (solid!=null) solid.close();
            throw error;
        }
    }

    boolean stale() { return atlasGeneration!=Minecraft.getInstance().getModelManager().getMissingModel(); }

    private record Face(BakedQuad quad,float shade) {}

    private static List<Face> material(String id) {
        var block=ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse(id));
        if (block==null || block.defaultBlockState().isAir())
            throw new IllegalStateException("Нет блока для просмотра "+id);
        var state=block.defaultBlockState();
        var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var random=RandomSource.create(42);
        var result=new ArrayList<Face>();
        // Most cubes have culled faces. Some decor models have unculled faces as well.
        for (int i=0;i<=6;i++) {
            Direction side=i==6?null:Direction.from3DDataValue(i);
            random.setSeed(42);
            for (var quad:model.getQuads(state,side,random,ModelData.EMPTY,null)) {
                float shade=switch (quad.getDirection()) {
                    case DOWN -> .56f;
                    case UP -> 1f;
                    case NORTH,SOUTH -> .88f;
                    case WEST,EAST -> .73f;
                };
                result.add(new Face(quad,!quad.isShade() || state.getLightEmission()>0?1:shade));
            }
        }
        return result;
    }

    private static VertexBuffer bake(BufferBuilder out,Reply layout,int[] masks,boolean glass) {
        var parts=layout.previewParts();
        var palette=new HashMap<String,List<Face>>();
        var pose=new PoseStack();
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
        for (int i=0;i<parts.size();i++) {
            var part=parts.get(i);
            if (masks[i]==0 || ClientHubReactorPlacement.glass(part)!=glass) continue;
            pose.setIdentity();
            pose.translate(part.x()-.5f,part.y(),part.z()-.5f);
            for (Face face:palette.computeIfAbsent(part.block(),ClientHubReactorPreviewMesh::material)) {
                if ((masks[i] & (1<<face.quad.getDirection().ordinal()))==0) continue;
                emit(out,pose,face.quad,face.shade);
            }
        }
        var data=out.endOrDiscardIfEmpty();
        if (data==null) return null;
        var result=new VertexBuffer(VertexBuffer.Usage.STATIC);
        try {
            result.bind();
            result.upload(data);
            return result;
        } catch (RuntimeException error) {
            result.close();
            throw error;
        } finally {
            VertexBuffer.unbind();
        }
    }

    static void emit(BufferBuilder out,PoseStack pose,BakedQuad face,float shade) {
        out.putBulkData(pose.last(),face,shade,shade,shade,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
    }

    void draw(Matrix4f view,Matrix4f projection) {
        int atlas=RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShaderTexture(0,InventoryMenu.BLOCK_ATLAS);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.setShaderColor(1,1,1,1);
            if (solid!=null) {
                solid.bind();
                solid.drawWithShader(view,projection,GameRenderer.getPositionColorTexShader());
            }
            if (glass!=null) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.depthMask(false);
                glass.bind();
                glass.drawWithShader(view,projection,GameRenderer.getPositionColorTexShader());
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0,atlas);
        }
    }

    @Override public void close() {
        if (solid!=null) solid.close();
        if (glass!=null) glass.close();
    }
}
