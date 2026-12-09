package Crazer.cubeofinterest.cointcoregto.cards.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;



/** Card suits drawn as filled shapes, independently of small Unicode glyphs in a resource-pack font. */
final class CardSuitRenderer {

    private CardSuitRenderer() {}

    static void draw(GuiGraphics graphics, int suit, float x, float y, float w, float h, int color) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder tess = Tesselator.getInstance().getBuilder();
        tess.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f matrix = graphics.pose().last().pose();
        if (suit == 0) {
            circle(tess, matrix, color, x, y, w, h, 0.28F, 0.29F, 0.24F);
            circle(tess, matrix, color, x, y, w, h, 0.72F, 0.29F, 0.24F);
            triangle(tess, matrix, color, x, y, w, h, 0.06F, 0.35F, 0.94F, 0.35F, 0.5F, 0.97F);
        } else if (suit == 1) {
            triangle(tess, matrix, color, x, y, w, h, 0.5F, 0, 1, 0.5F, 0, 0.5F);
            triangle(tess, matrix, color, x, y, w, h, 0, 0.5F, 1, 0.5F, 0.5F, 1);
        } else {
            if (suit == 2) {
                circle(tess, matrix, color, x, y, w, h, 0.5F, 0.25F, 0.24F);
                circle(tess, matrix, color, x, y, w, h, 0.25F, 0.56F, 0.24F);
                circle(tess, matrix, color, x, y, w, h, 0.75F, 0.56F, 0.24F);
            } else {
                triangle(tess, matrix, color, x, y, w, h, 0.5F, 0.02F, 0.05F, 0.58F, 0.95F, 0.58F);
                circle(tess, matrix, color, x, y, w, h, 0.28F, 0.59F, 0.23F);
                circle(tess, matrix, color, x, y, w, h, 0.72F, 0.59F, 0.23F);
            }
            triangle(tess, matrix, color, x, y, w, h, 0.43F, 0.55F, 0.57F, 0.55F, 0.35F, 0.98F);
            triangle(tess, matrix, color, x, y, w, h, 0.57F, 0.55F, 0.65F, 0.98F, 0.35F, 0.98F);
        }
        BufferUploader.drawWithShader(tess.end());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void circle(BufferBuilder tess, Matrix4f matrix, int color, float x, float y, float w, float h, float cx, float cy, float radius) {
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10, b = (i + 1) * Math.PI / 10;
            triangle(
                tess,
                matrix,
                color,
                x,
                y,
                w,
                h,
                cx,
                cy,
                cx + (float) Math.cos(a) * radius,
                cy + (float) Math.sin(a) * radius,
                cx + (float) Math.cos(b) * radius,
                cy + (float) Math.sin(b) * radius);
        }
    }

    private static void triangle(BufferBuilder tess, Matrix4f matrix, int color, float x, float y, float w, float h, float ax, float ay, float bx,
        float by, float cx, float cy) {
        tess.vertex(matrix, x + ax * w, y + ay * h, 0).color(color | 0xFF000000).endVertex();
        tess.vertex(matrix, x + bx * w, y + by * h, 0).color(color | 0xFF000000).endVertex();
        tess.vertex(matrix, x + cx * w, y + cy * h, 0).color(color | 0xFF000000).endVertex();
    }
}
