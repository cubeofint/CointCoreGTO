package Crazer.cubeofinterest.cointcoregto.cards.client;

import Crazer.cubeofinterest.cointcoregto.cards.Cards;
import Crazer.cubeofinterest.cointcoregto.cards.TileCardTable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import org.joml.Matrix4f;

final class RenderCardTable implements BlockEntityRenderer<TileCardTable> {
    private static final int BACK = 0xFF4A2E1A;
    private static final int BACK_INNER = 0xFF6B4226;
    private static final int EDGE = 0xFFF4F0E6;
    private final Font font;

    RenderCardTable(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
    }

    @Override
    public void render(TileCardTable table, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        if (table.top < 0) return;
        poses.pushPose();
        poses.translate(0.5, 1.004, 0.5);
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < 3; i++)
            card(poses, vertices, -0.12F, 0, 0.16F, 0.24F, 8 + i * 4, i * 0.004F, BACK, BACK_INNER);

        int suit = Cards.suit(table.top);
        int color = suit < Cards.SUITS ? GuiCardTable.SUIT_COLORS[suit] : 0xFF2A2A2A;
        card(poses, vertices, 0.1F, 0, 0.16F, 0.24F, -6, 0, EDGE, color);
        for (int seat = 0; seat < table.counts.length; seat++) {
            poses.pushPose();
            poses.mulPose(Axis.YP.rotationDegrees(seat * 360F / table.counts.length));
            int shown = Math.min(table.counts[seat], 9);
            for (int c = 0; c < shown; c++) {
                float spread = c - (shown - 1) / 2F;
                card(poses, vertices, spread * 0.035F, 0.38F, 0.09F, 0.13F, spread * 6F, c * 0.0015F, BACK, BACK_INNER);
            }
            poses.popPose();
        }
        poses.translate(0.1, 0.002, 0);
        poses.mulPose(Axis.YP.rotationDegrees(-6));
        poses.mulPose(Axis.XP.rotationDegrees(90));
        poses.scale(0.012F, 0.012F, 0.012F);
        String label = GuiCardTable.shortLabel(table.top);
        font.drawInBatch(label, -font.width(label) / 2F, -4, 0xFFFFFF, false, poses.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
        poses.popPose();
    }

    private static void card(PoseStack poses, VertexConsumer vertices, float x, float z, float w, float h,
                             float degrees, float y, int border, int fill) {
        poses.pushPose();
        poses.translate(x, y, z);
        poses.mulPose(Axis.YP.rotationDegrees(degrees));
        Matrix4f matrix = poses.last().pose();
        quad(vertices, matrix, w / 2, h / 2, 0, border);
        quad(vertices, matrix, w * 0.4F, h / 2 - w * 0.1F, 0.0007F, fill);
        poses.popPose();
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix, float x, float z, float y, int argb) {
        vertices.vertex(matrix, -x, y, -z).color(argb).endVertex();
        vertices.vertex(matrix, -x, y, z).color(argb).endVertex();
        vertices.vertex(matrix, x, y, z).color(argb).endVertex();
        vertices.vertex(matrix, x, y, -z).color(argb).endVertex();
    }
}
