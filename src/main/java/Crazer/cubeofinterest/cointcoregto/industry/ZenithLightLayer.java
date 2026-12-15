package Crazer.cubeofinterest.cointcoregto.industry;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Add light after the opaque cabin and glass, depth tested against the world. */
abstract class ZenithLightLayer extends RenderType {
    private static final RenderType LIGHT = create("cointcoregto_zenith_light", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 65536, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource SOURCE =
            MultiBufferSource.immediate(new BufferBuilder(65536));

    private ZenithLightLayer() {
        super("cointcoregto_zenith_light", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                65536, false, false, () -> {}, () -> {});
    }

    static VertexConsumer vertices() { return SOURCE.getBuffer(LIGHT); }
    static void finish() { SOURCE.endBatch(); }
}
