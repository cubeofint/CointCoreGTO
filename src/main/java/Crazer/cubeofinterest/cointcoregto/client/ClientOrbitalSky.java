package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Distant objects in the overworld sky. No camera translation, world geometry or depth writes. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientOrbitalSky {
    private static final ResourceLocation HORIZON = ResourceLocation.tryParse("cointcoregto:textures/horizon/station.png");
    private static final float DISTANCE = 16;

    private ClientOrbitalSky() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        var ground = ClientHub.ground();
        if (ground == ClientHubSky.NONE) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var camera = event.getCamera();
        if (level == null || level.dimension() != Level.OVERWORLD || mc.hasSingleplayerServer()
                || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL
                || !level.dimensionType().effectsLocation().equals(Level.OVERWORLD.location())
                || camera.getFluidInCamera() != FogType.NONE || mc.gui.getBossOverlay().shouldCreateWorldFog()
                || camera.getEntity() instanceof LivingEntity eye
                && (eye.hasEffect(MobEffects.BLINDNESS) || eye.hasEffect(MobEffects.DARKNESS))) return;

        float partial = event.getPartialTick();
        float alpha = ClientHubSky.visibility(level.getSkyDarken(partial), level.getRainLevel(partial));
        if (alpha < .01f) return;
        draw(event.getPoseStack().last().pose(), event.getProjectionMatrix(), ground,
                ground.at(level.getGameTime(), partial), alpha);
    }

    private static Matrix4f place(Matrix4f camera, float yaw, float elevation) {
        return new Matrix4f(camera).rotateY(yaw).rotateX(elevation).translate(0, 0, -DISTANCE);
    }

    private static void draw(Matrix4f camera, Matrix4f projection, ClientHubSky ground, ClientHubSky.View view, float alpha) {
        var globe = place(camera, view.planetYaw(), view.planetElevation()).scale(DISTANCE * ClientHubSky.PLANET_RADIUS);
        var station = place(camera, view.stationYaw(), view.stationElevation()).rotateZ(view.bank())
                .scale(DISTANCE * ClientHubSky.STATION_WIDTH);
        var clip = new Matrix4f();
        boolean planetVisible = projection.mul(globe, clip).testSphere(0, 0, 0, ground.showsExpert() ? 2.06f : 1.24f);
        boolean stationVisible = projection.mul(station, clip).testSphere(0, 0, 0, .56f);
        if (!planetVisible && !stationVisible) return;

        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        float[] color = RenderSystem.getShaderColor();
        float r = color[0], g = color[1], b = color[2], a = color[3];
        try {
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            if (planetVisible) ClientHubLiftPlanet.sky(globe, ground.showsExpert(), view.spin());
            if (stationVisible) station(station, view.pulse());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(r, g, b, a);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> shader);
        }
    }

    // Orthographic view of the Horizon exhibit. Lights are anchored to its 1280 × 640 image.
    private static void station(Matrix4f frame, float pulse) {
        var out = Tesselator.getInstance().getBuilder();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        ClientHubLiftPlanet.bindFiltered(HORIZON);
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        out.vertex(frame, -.5f,  .25f, 0).uv(0, 0).endVertex();
        out.vertex(frame, -.5f, -.25f, 0).uv(0, 1).endVertex();
        out.vertex(frame,  .5f, -.25f, 0).uv(1, 1).endVertex();
        out.vertex(frame,  .5f,  .25f, 0).uv(1, 0).endVertex();
        BufferUploader.drawWithShader(out.end());

        var lights = frame.scale(1/1280f, -1/1280f, 1).translate(-640, -320, 0);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        glow(out, lights, 640, 262, 112, 0x614ad7ff);
        glow(out, lights, 640, 262, 37, 0xc3ebffff);
        glow(out, lights, 449, 363, 68, 0x7821baff);
        glow(out, lights, 854, 336, 68, 0x78ff9631);
        int beacon = (int)(55 + 200 * pulse) << 24 | 0xff5232;
        glow(out, lights, 221, 111, 21, beacon);
        glow(out, lights, 543, 27, 21, beacon);
        glow(out, lights, 923, 57, 21, beacon);
        glow(out, lights, 1136, 184, 21, beacon);
        BufferUploader.drawWithShader(out.end());
    }

    private static void glow(BufferBuilder out, Matrix4f frame, int x, int y, int radius, int color) {
        int transparent = color & 0x00ffffff;
        float px = radius, py = 0;
        for (int i = 1; i <= 16; i++) {
            float angle = i * (Mth.TWO_PI / 16);
            float nx = Mth.cos(angle) * radius, ny = Mth.sin(angle) * radius;
            out.vertex(frame, x, y, 0).color(color).endVertex();
            out.vertex(frame, x+px, y+py, 0).color(transparent).endVertex();
            out.vertex(frame, x+nx, y+ny, 0).color(transparent).endVertex();
            out.vertex(frame, x, y, 0).color(color).endVertex();
            px = nx;
            py = ny;
        }
    }
}
