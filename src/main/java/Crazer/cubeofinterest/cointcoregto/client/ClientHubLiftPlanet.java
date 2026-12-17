package Crazer.cubeofinterest.cointcoregto.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL30;

import java.io.IOException;

import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL;
import static org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LOD;
import static org.lwjgl.opengl.GL14.GL_TEXTURE_LOD_BIAS;

/** The lift and the overworld sky share the same spherical terrain, sunlight and dust belts. */
final class ClientHubLiftPlanet {
    private static final ResourceLocation NORMAL = ResourceLocation.tryParse("cointcoregto:textures/horizon/lift_normal.png");
    private static final ResourceLocation EXPERT = ResourceLocation.tryParse("cointcoregto:textures/horizon/lift_expert.png");
    private static final Grid NEAR = new Grid(96), FAR = new Grid(40);

    private ClientHubLiftPlanet() {}

    // SimpleTexture normally has only level zero. Filter small coastlines and fissures as the globe recedes.
    private static final class GlobeTexture extends SimpleTexture {
        GlobeTexture(ResourceLocation id) { super(id); }

        @Override public void load(ResourceManager resources) throws IOException {
            super.load(resources);
            if (RenderSystem.isOnRenderThreadOrInit()) filter();
            else RenderSystem.recordRenderCall(this::filter);
        }

        private void filter() {
            bind();
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 7);
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MAX_LOD, 7);
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_LOD_BIAS, -.65f);
            GL30.glGenerateMipmap(GL_TEXTURE_2D);
            setFilter(true, true);
        }
    }

    // Fixed latitude mesh and sunlight. Scroll the longitude continuously across the UV seam.
    private enum Surface { LIT, FULL, SHADOW }

    private record Point(float x, float y, float z, float u, float v, int light) {
        void emit(BufferBuilder out, Matrix4f matrix, float rotation, Surface pass) {
            if (pass == Surface.SHADOW) {
                float daylight = ((light >> 16) & 255) / 255f;
                out.vertex(matrix, x, y, z).uv(.25f + daylight * .5f, Gradients.row(Gradients.SHADOW)).endVertex();
            } else {
                out.vertex(matrix, x, y, z).uv(u + rotation, v).color(pass == Surface.FULL ? -1 : light).endVertex();
            }
        }
    }

    private static final class Grid {
        final int count;
        final float[] sin, cos;
        final Point[][] rows;

        Grid(int count) {
            this.count = count;
            sin = new float[count+1];
            cos = new float[count+1];
            for (int i = 0; i <= count; i++) {
                double angle = (i % count) * 2 * Math.PI / count;
                sin[i] = (float)Math.sin(angle);
                cos[i] = (float)Math.cos(angle);
            }
            rows = new Point[count/2+1][count+1];
            for (int j = 0; j < rows.length; j++) {
                float y = cos[j], radius = sin[j];
                for (int i = 0; i <= count; i++) {
                    float x = -radius * sin[i], z = -radius * cos[i];
                    float sun = Math.max(0, -.59f*x + .69f*y + .36f*z + .055f);
                    int day = Math.min(255, 40 + (int)(238*Math.sqrt(sun)));
                    int light = 0xff000000 | day<<16 | Math.min(255,day+7)<<8 | Math.min(255,day+32);
                    rows[j][i] = new Point(x, y, z, i/(float)count, j*2f/count, light);
                }
            }
        }

        void surface(BufferBuilder out, Matrix4f matrix, float rotation, Surface pass) {
            for (int j = 1; j < rows.length; j++) {
                Point[] top = rows[j-1], bottom = rows[j];
                for (int i = 1; i <= count; i++) {
                    top[i-1].emit(out, matrix, rotation, pass);
                    bottom[i-1].emit(out, matrix, rotation, pass);
                    bottom[i].emit(out, matrix, rotation, pass);
                    top[i].emit(out, matrix, rotation, pass);
                }
            }
        }

        void band(BufferBuilder out, Matrix4f matrix, float r0, float h0, float r1, float h1, int gradient) {
            float v = Gradients.row(gradient);
            for (int i = 1; i <= count; i++) {
                out.vertex(matrix, r0*cos[i-1], h0, r0*sin[i-1]).uv(.25f, v).endVertex();
                out.vertex(matrix, r0*cos[i], h0, r0*sin[i]).uv(.25f, v).endVertex();
                out.vertex(matrix, r1*cos[i], h1, r1*sin[i]).uv(.75f, v).endVertex();
                out.vertex(matrix, r1*cos[i-1], h1, r1*sin[i-1]).uv(.75f, v).endVertex();
            }
        }
    }

    static void bindFiltered(ResourceLocation id) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (textures.getTexture(id, null) == null) textures.register(id, new GlobeTexture(id));
        RenderSystem.setShaderTexture(0, id);
    }

    private static Matrix4f surface(Grid grid, BufferBuilder out, Matrix4f matrix, boolean expert, float turns,
                                    boolean flat) {
        // Oculus maps both textured color shaders to POSITION_TEX_COLOR. UV must precede color.
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        bindFiltered(expert ? EXPERT : NORMAL);
        var frame = new Matrix4f(matrix).rotateZ(expert ? .37f : -.16f)
                .rotateX(expert ? ClientHubSky.RING_TILT : .07f);
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        grid.surface(out, frame, turns - (int)turns, expert || flat ? Surface.FULL : Surface.LIT);
        BufferUploader.drawWithShader(out.end());
        // A flat color per triangle produces a sawtooth along the terminator. Only the
        // ocean planet needs a night side, sampled from the same ramp as its atmosphere.
        if (flat && !expert) {
            Gradients.begin(out);
            grid.surface(out, frame, 0, Surface.SHADOW);
            BufferUploader.drawWithShader(out.end());
        }
        return frame;
    }

    static void sky(Matrix4f matrix, boolean expert, float turns, boolean flat) {
        var out = Tesselator.getInstance().getBuilder();
        RenderSystem.enableCull();
        var frame = surface(NEAR, out, matrix, expert, turns, flat);
        RenderSystem.disableCull();
        Gradients.begin(out);
        atmosphere(NEAR, out, new Matrix4f(matrix).rotateX((float)Math.PI/2), ClientHubSky.PLANET_RADIUS, expert);
        if (expert) SkyRings.draw(out, frame);
        BufferUploader.drawWithShader(out.end());
    }

    static float radius(float boarding) { return 1.08f * (1 - .34f*boarding); }

    static void draw(PoseStack pose, boolean expert, float seconds, float ride, float boarding, float height,
                     double dx, double dy, double dz) {
        float distance = (float)Math.sqrt(dx*dx + dy*dy + dz*dz);
        float radius = radius(boarding);
        if (distance <= radius) return;
        var grid = distance < 15 ? NEAR : FAR;

        var out = Tesselator.getInstance().getBuilder();
        var previousShader = RenderSystem.getShader();
        float[] color = RenderSystem.getShaderColor();
        float red = color[0], green = color[1], blue = color[2], alpha = color[3];
        int previousTexture = RenderSystem.getShaderTexture(0);
        pose.pushPose();
        try {
            pose.translate(0, height, 0);
            pose.scale(radius, radius, radius);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1,1,1,1);
            float turns = seconds / (expert ? 30f : 24f) + .35f*ride*ride;
            var frame = surface(grid, out, pose.last().pose(), expert, turns, false);

            // Keep the planet's depth, so the far side of the rings disappears behind it.
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            Gradients.begin(out);
            pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float)dx, (float)dy, (float)dz));
            atmosphere(grid, out, pose.last().pose(), radius / distance, expert);
            if (expert) rings(grid, out, frame);
            BufferUploader.drawWithShader(out.end());
        } finally {
            pose.popPose();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(red, green, blue, alpha);
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.setShader(() -> previousShader);
        }
    }

    // The apparent limb lies on the tangent circle, not on the equator when seen at arm's length.
    private static void atmosphere(Grid grid, BufferBuilder out, Matrix4f matrix, float h, boolean expert) {
        float r = (float)Math.sqrt(1-h*h);
        int base = expert ? Gradients.ATMOSPHERE : 0;
        float inner = h + .42f*(1-h);
        float mid = h + .19f*(1-h);
        float r0 = (float)Math.sqrt(1-inner*inner);
        float r1 = (float)Math.sqrt(1-mid*mid);
        // Move the inner bands just ahead of the surface so their chords cannot clip into it.
        float offset = .038f*(1-h);
        grid.band(out,matrix,r0,inner+offset,r1,mid+offset,base);
        grid.band(out,matrix,r1,mid+offset,r,h,base+1);
        grid.band(out,matrix,r,h,r*1.019f,h,base+2);
        grid.band(out,matrix,r*1.019f,h,r*1.086f,h,base+3);
        grid.band(out,matrix,r*1.086f,h,r*1.23f,h,base+4);
    }

    // Narrow bright edges, fine dust and a gap between the two outer belts.
    private static final Belt[] BELTS = {
            new Belt(1.21f, 0x00ff8817, 1.25f, 0x80ffc45c),
            new Belt(1.25f, 0xffffda85, 1.278f, 0xc0ff9328),
            new Belt(1.278f, 0x72e38924, 1.37f, 0x12ffbd41),
            new Belt(1.33f, 0x9dffbd4e, 1.34f, 0x5dcc631b),
            new Belt(1.375f, 0x53ff960e, 1.41f, 0xf5ffd278),
            new Belt(1.41f, 0xffffe39b, 1.45f, 0xa0ff9918),
            new Belt(1.46f, 0x52ff8917, 1.59f, 0x93f69423),
            new Belt(1.59f, 0xc3ffc260, 1.67f, 0x36ff971d),
            new Belt(1.68f, 0xe3ffbb4a, 1.71f, 0x3cfb720f),
            new Belt(1.83f, 0x81ff9420, 1.905f, 0x5affc458),
            new Belt(1.905f, 0xebffd779, 1.94f, 0xaeff9425),
            new Belt(1.95f, 0x65fe8411, 2.025f, 0x39ffbf56),
            new Belt(2.03f, 0x98ffbb43, 2.05f, 0x4ffd8518)
    };

    private record Belt(float inner, int innerColor, float outer, int outerColor) {}

    // Some shader packs use flat vertex colors. Sample the two ends of each gradient
    // at texel centres so the texture filter interpolates RGB and opacity across both triangles.
    private static final class Gradients {
        static final int ATMOSPHERE = 5, RINGS = 2 * ATMOSPHERE;
        static final int SHADOW = RINGS + BELTS.length;
        private static final int ROWS = SHADOW + 1;
        private static ResourceLocation texture;

        static float row(int index) { return (index + .5f) / ROWS; }

        static void begin(BufferBuilder out) {
            if (texture == null) {
                var ramp = new DynamicTexture(2, ROWS, false);
                fill(ramp, 0, 0x126cff, 0xaafaff);
                fill(ramp, ATMOSPHERE, 0xff400a, 0xffba57);
                for (int i = 0; i < BELTS.length; i++)
                    put(ramp, RINGS + i, BELTS[i].innerColor, BELTS[i].outerColor);
                put(ramp, SHADOW, 0xff020719, 0x00020719);
                ramp.upload();
                ramp.setFilter(true, false);
                texture = Minecraft.getInstance().getTextureManager().register("coint_planet_gradients", ramp);
            }
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, texture);
            out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        }

        private static void fill(DynamicTexture ramp, int start, int haze, int rim) {
            int[] colors = {haze, haze|0x58000000, rim|0xc8000000, haze|0x93000000, haze|0x38000000, haze};
            for (int i = 0; i < ATMOSPHERE; i++) put(ramp, start + i, colors[i], colors[i + 1]);
        }

        private static void put(DynamicTexture ramp, int row, int inner, int outer) {
            var image = ramp.getPixels();
            image.setPixelRGBA(0, row, abgr(inner));
            image.setPixelRGBA(1, row, abgr(outer));
        }

        private static int abgr(int argb) {
            return (argb & 0xff00ff00) | ((argb & 255) << 16) | ((argb >> 16) & 255);
        }
    }

    private static void rings(Grid grid, BufferBuilder out, Matrix4f frame) {
        for (int i = 0; i < BELTS.length; i++)
            grid.band(out, frame, BELTS[i].inner, 0, BELTS[i].outer, 0, Gradients.RINGS + i);
    }

    // The sky is rendered before terrain, so it must never leave the sphere in the depth buffer.
    // The distant observer has a fixed angle to the rings; pre-clip their hidden arcs once.
    private record Arc(float x, float z, float u, float v) {
        static Arc point(float radius, float u, float v, int index) {
            double start = ClientHubSky.arcStart(radius);
            double angle = start + (Math.PI - 2*start) * index / NEAR.count;
            return new Arc((float)Math.cos(angle)*radius, (float)Math.sin(angle)*radius, u, v);
        }

        void emit(BufferBuilder out, Matrix4f frame) {
            out.vertex(frame, x, 0, z).uv(u, v).endVertex();
        }
    }

    private static final class SkyRings {
        static final Arc[] QUADS = make();

        private static Arc[] make() {
            Arc[] points = new Arc[BELTS.length * NEAR.count * 4];
            int n = 0;
            for (int k = 0; k < BELTS.length; k++) {
                var b = BELTS[k];
                float v = Gradients.row(Gradients.RINGS + k);
                var inner = Arc.point(b.inner, .25f, v, 0);
                var outer = Arc.point(b.outer, .75f, v, 0);
                for (int i = 1; i <= NEAR.count; i++) {
                    var nextInner = Arc.point(b.inner, .25f, v, i);
                    var nextOuter = Arc.point(b.outer, .75f, v, i);
                    points[n++] = inner;
                    points[n++] = nextInner;
                    points[n++] = nextOuter;
                    points[n++] = outer;
                    inner = nextInner;
                    outer = nextOuter;
                }
            }
            return points;
        }

        static void draw(BufferBuilder out, Matrix4f frame) {
            for (var point : QUADS) point.emit(out, frame);
        }
    }
}
