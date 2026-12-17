package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView;
import Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.Phase;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientOrbitalReactor.*;

/** Distant objects in the overworld sky. No camera translation, world geometry or depth writes. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientOrbitalSky {
    private static final ResourceLocation HORIZON = ResourceLocation.tryParse("cointcoregto:textures/horizon/station.png");
    private static final ResourceLocation HULL = ResourceLocation.tryParse("cointcoregto:dynamic/orbital_reactor");
    private static DynamicTexture texture;
    private static ClientOrbitalReactor reactor;
    private static HubReactorBuildView painted;
    private static final float DISTANCE = 16;

    private ClientOrbitalSky() {}

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(HULL);
        texture = null;
        reactor = null;
        painted = null;
    }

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
        float skyLight = level.getSkyDarken(partial);
        float alpha = ClientHubSky.visibility(skyLight, level.getRainLevel(partial));
        if (alpha < .01f) return;
        draw(event.getPoseStack().last().pose(), event.getProjectionMatrix(), ground,
                ground.at(level.getGameTime(), partial), alpha, skyLight);
    }

    private static Matrix4f place(Matrix4f camera, float yaw, float elevation) {
        return new Matrix4f(camera).rotateY(yaw).rotateX(elevation).translate(0, 0, -DISTANCE);
    }

    private static void draw(Matrix4f camera, Matrix4f projection, ClientHubSky ground, ClientHubSky.View view,
                             float alpha, float skyLight) {
        var globe = place(camera, view.planetYaw(), view.planetElevation()).scale(DISTANCE * ClientHubSky.PLANET_RADIUS);
        var station = place(camera, view.stationYaw(), view.stationElevation()).rotateZ(view.bank())
                .scale(DISTANCE * ClientHubSky.STATION_WIDTH);
        var clip = new Matrix4f();
        boolean planetVisible = projection.mul(globe, clip).testSphere(0, 0, 0, ground.showsExpert() ? 2.06f : 1.24f);
        boolean stationVisible = projection.mul(station, clip).testSphere(0, 0, 0, .56f);
        int normal = ClientHub.flight(false), expert = ClientHub.flight(true);
        boolean flying = normal >= 0 || expert >= 0;
        if (!planetVisible && !stationVisible && !flying) return;

        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        float[] color = RenderSystem.getShaderColor();
        float r = color[0], g = color[1], b = color[2], a = color[3];
        try {
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            // Oculus replaces both vanilla programs with one flat-color, HDR world program.
            // Leave headroom for bloom, especially on the station's fully powered white hull.
            boolean flat = GameRenderer.getPositionTexColorShader() == GameRenderer.getPositionColorTexShader();
            float gain = flat ? ClientHubSky.shaderGain(skyLight) : 1f;
            RenderSystem.setShaderColor(gain, gain, gain, alpha);
            if (planetVisible) ClientHubLiftPlanet.sky(globe, ground.showsExpert(), view.spin(), flat);
            if (stationVisible) station(station, view.pulse());
            if (flying) {
                var out = Tesselator.getInstance().getBuilder();
                var sky = new Matrix4f(camera).scale(DISTANCE);
                RenderSystem.disableCull();
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                if (normal >= 0) ClientOrbitalFreight.NORMAL.draw(out, sky, ground, view, normal);
                if (expert >= 0) ClientOrbitalFreight.EXPERT.draw(out, sky, ground, view, expert);
                BufferUploader.drawWithShader(out.end());
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(r, g, b, a);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> shader);
        }
    }

    // Keep the installed hull, cargo paths and dock beacons independent of the station lighting.
    private static void station(Matrix4f frame, float pulse) {
        var out = Tesselator.getInstance().getBuilder();
        RenderSystem.disableCull();
        ClientHubLiftPlanet.bindFiltered(HORIZON);
        var power=ClientHubPower.frame().onStation();
        if (power.steady()) {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            out.vertex(frame, -.5f,  .25f, 0).uv(0, 0).endVertex();
            out.vertex(frame, -.5f, -.25f, 0).uv(0, 1).endVertex();
            out.vertex(frame,  .5f, -.25f, 0).uv(1, 1).endVertex();
            out.vertex(frame,  .5f,  .25f, 0).uv(1, 0).endVertex();
        } else {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            ClientOrbitalPower.station(out,frame,power);
        }
        BufferUploader.drawWithShader(out.end());

        var lights = frame.scale(1/1280f, -1/1280f, 1).translate(-640, -320, 0);
        var view = ClientHub.orbit();
        if (view != null && view.built() > 0) hull(out, lights, view);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        if (view != null) workLights(out, lights, view, pulse);
        if (!power.steady()) ClientOrbitalPower.lights(out,lights,power,pulse);
        ClientOrbitalFreight.NORMAL.beacon(out, lights);
        ClientOrbitalFreight.EXPERT.beacon(out, lights);
        int beacon = (int)(55 + 200 * pulse) << 24 | 0xff5232;
        glow(out, lights, 221, 111, 21, beacon);
        glow(out, lights, 543, 27, 21, beacon);
        glow(out, lights, 923, 57, 21, beacon);
        glow(out, lights, 1136, 184, 21, beacon);
        BufferUploader.drawWithShader(out.end());
    }

    private static void hull(BufferBuilder out, Matrix4f frame, HubReactorBuildView view) {
        if (painted != view && !view.sameHull(painted)) {
            if (painted == null || painted.layout() != view.layout())
                reactor = new ClientOrbitalReactor(view.parts());
            if (texture == null) {
                texture = new DynamicTexture(WIDTH, HEIGHT, false);
                Minecraft.getInstance().getTextureManager().register(HULL, texture);
            }
            int[] pixels = reactor.paint(view.owned());
            var image = texture.getPixels();
            for (int i = 0; i < pixels.length; i++) {
                int argb = pixels[i];
                image.setPixelRGBA(i % WIDTH, i / WIDTH,
                        (argb & 0xff00ff00) | ((argb & 255) << 16) | ((argb >> 16) & 255));
            }
            texture.upload();
            texture.setFilter(true, false);
        }
        painted = view;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, HULL);
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        out.vertex(frame, LEFT, TOP, 0).uv(0, 0).endVertex();
        out.vertex(frame, LEFT, TOP + HEIGHT, 0).uv(0, 1).endVertex();
        out.vertex(frame, LEFT + WIDTH, TOP + HEIGHT, 0).uv(1, 1).endVertex();
        out.vertex(frame, LEFT + WIDTH, TOP, 0).uv(1, 0).endVertex();
        BufferUploader.drawWithShader(out.end());
    }

    private static void workLights(BufferBuilder out, Matrix4f frame, HubReactorBuildView view, float pulse) {
        if (view.phase() == Phase.BUILDING && ClientHub.recentOrbit()) {
            var parts = view.parts();
            for (int index : view.targets()) {
                if (index < 0) continue;
                var part = parts.get(index);
                int u = (int)Math.round(x(part)), v = (int)Math.round(y(part));
                glow(out, frame, u, v, 14 + (int)(pulse * 10), part.side() == 1 ? 0xbaff9d32 : 0xba45dfff);
                glow(out, frame, u, v, 6, 0xfaffffff);
            }
        }
        if ((view.phase() == Phase.IGNITION || view.phase() == Phase.ONLINE)
                && view.built() == view.parts().size()) {
            int cy = (int)Math.round(y(0, view.coreY(), 0));
            boolean starting = view.phase() == Phase.IGNITION;
            glow(out, frame, 640, cy, starting ? 75 + (int)(pulse * 72) : 112, 0x614ad7ff);
            glow(out, frame, 640, cy, 37, 0xc3ebffff);
            glow(out, frame, 640, cy, 13, 0xffffffff);
        }
    }

    static void glow(VertexConsumer out, Matrix4f frame, int x, int y, int radius, int color) {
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
