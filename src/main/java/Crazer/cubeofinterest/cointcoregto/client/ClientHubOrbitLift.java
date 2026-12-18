package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubOrbitLift.*;

/** The server owns the timer and the transfer. No client command or address is derived from the animation. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID, value=Dist.CLIENT)
public final class ClientHubOrbitLift {
    private static final HubOrbitLift[] PADS = values();
    private static MultiBufferSource.BufferSource buffers;
    private static Flight flight;
    private static long cancelledUntil;

    private ClientHubOrbitLift() {}

    private record Flight(ClientLevel level, HubOrbitLift pad, long start, boolean preview) {}

    public static void receive(Connection sender, HubOrbitLift pad, int elapsed, boolean preview) {
        if (sender != ClientHub.connection()) return;
        var level = Minecraft.getInstance().level;
        cancelledUntil = elapsed < 0 && flight != null ? net.minecraft.Util.getMillis() + 1500 : 0;
        flight = !station(level) || elapsed < 0 || elapsed >= DURATION ? null
                : new Flight(level, pad, level.getGameTime() - elapsed, preview);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { flight = null; cancelledUntil = 0; }

    static boolean departing(Minecraft mc) { return progress(mc,0)>0 || flight!=null; }

    private static float boarding(float ride) {
        float t = Mth.clamp(ride * 3f, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private static float height(float time, float boarding) {
        return 3f + .11f * Mth.sin(1.8f * time) + boarding * .63f;
    }

    static double intersect(Vec3 delta, Vec3 look, double radius) {
        double along = delta.dot(look);
        double d = radius * radius - (delta.lengthSqr() - along * along);
        if (along <= 0 || d < 0) return -1;
        return Math.max(0, along-Math.sqrt(d));
    }

    @SubscribeEvent public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.screen != null || mc.player == null || !station(mc.level)
                || mc.player.isPassenger() || mc.player.isSpectator() || !mc.player.isAlive()) return;
        var eye = mc.player.getEyePosition();
        var pad = eye.x < 0 ? NORMAL : EXPERT;
        if (!pad.nearby(eye) || !pad.installed(mc.level)) return;
        float partial = mc.getFrameTime(), ride = progress(mc,partial);
        float time = (mc.level.getGameTime() % 72000 + partial) / 20f;
        float boarding = boarding(flight != null && flight.pad == pad ? ride : 0);
        Vec3 center = new Vec3(pad.x+.5, DECK+height(time,boarding), Z+.5);
        double range = intersect(center.subtract(eye),mc.player.getLookAngle(),ClientHubLiftPlanet.radius(boarding));
        if (range < 0 || range > 10 || mc.player.pick(range,1,false).getType() != HitResult.Type.MISS
                || mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY
                && mc.hitResult.getLocation().distanceToSqr(eye) < range*range) return;
        event.setSwingHand(false);
        event.setCanceled(true);
        var connection = ClientHub.connection();
        if (!HubNetwork.guide(connection,pad,Guide.OPEN)) {
            mc.player.displayClientMessage(Component.literal("Для просмотра маршрута обновите мод на хабе."),true);
            return;
        }
        mc.setScreen(new ClientHubLiftGuide(connection,ClientHubDestination.of(pad)));
    }

    private static float progress(Minecraft mc, float partial) {
        if (flight == null) return 0;
        if (mc.level != flight.level || mc.player == null || mc.player.isSpectator()
                || mc.level.getGameTime() - flight.start > DURATION + 5) {
            flight = null;
            return 0;
        }
        return Mth.clamp((mc.level.getGameTime() - flight.start + partial) / DURATION, 0, 1);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (!station(mc.level)) { flight = null; return; }
        var eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        if (!ClientHubPower.frame().steady()) {
            if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(131072));
            ClientHubPowerLights.render(mc.level, eye, event.getPartialTick(), pose, buffers);
        }
        var power=ClientHubPower.frame();
        if (ClientHubDeckLight.active(mc.level,power.launch()>=0 && !power.steady())) {
            if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(131072));
            ClientHubDeckLight.render(mc.level, eye, event.getPartialTick(), pose, buffers);
        }
        float fraction = progress(mc, event.getPartialTick());
        if (flight == null && ClientHubNavigation.visible(mc)) {
            if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(131072));
            ClientHubNavigation.render(eye, event.getPartialTick(), pose, buffers);
        }
        float time = (mc.level.getGameTime() % 72000 + event.getPartialTick()) / 20f;
        for (HubOrbitLift pad : PADS) {
            double x = pad.x + .5, z = Z + .5;
            double distance = eye.distanceToSqr(x, DECK + 3, z);
            if (distance > 72 * 72 || !event.getFrustum().isVisible(
                    new AABB(x - 4, DECK, z - 4, x + 4, DECK + 7, z + 4)) || !pad.installed(mc.level)) continue;
            if (buffers == null) buffers = MultiBufferSource.immediate(new BufferBuilder(131072));
            pose.pushPose();
            try {
                pose.translate(x - eye.x, DECK - eye.y, z - eye.z);
                float ride = flight != null && flight.pad == pad ? fraction : 0;
                float boarding = boarding(ride);
                float height = height(time,boarding);
                ClientHubLiftPlanet.draw(pose, pad == EXPERT, time, ride, boarding, height,
                        eye.x - x, eye.y - DECK - height, eye.z - z);
                var art = new ClientHubReactorEffectModel(pose, buffers.getBuffer(RenderType.debugQuads()));
                art.lift(pad == EXPERT, time, ride, distance < 30 * 30, height);
            } finally {
                pose.popPose();
                buffers.endBatch();
            }
        }
    }

    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui || !station(mc.level) || mc.player == null || mc.player.isSpectator()) return;
        float p = progress(mc, event.getPartialTick());
        var g = event.getGuiGraphics();
        int mid = g.guiWidth() / 2;
        if (flight == null) {
            if (mc.options.keyPlayerList.isDown() || mc.options.renderDebug) return;
            ClientHubNavigation.overlay(mc, g);
            var pad = mc.player.getX() < 0 ? NORMAL : EXPERT;
            double d = mc.player.distanceToSqr(pad.x + .5, DECK, Z + .5);
            boolean cancelled = net.minecraft.Util.getMillis() < cancelledUntil;
            if (!cancelled && (d > 100 || !pad.installed(mc.level))) return;
            boolean inside = pad.inside(mc.player.getX(),mc.player.getY(),mc.player.getZ());
            String hint = cancelled ? "Лифт · Отправление отменено" : inside ?
                    "Для повторной посадки выйдите из круга" : pad.title + "  ·  ПКМ по планете для справки  ·  Для посадки войдите в круг";
            if (!cancelled && !inside && mc.font.width(hint)>g.guiWidth()-24)
                hint=pad.title+"  ·  ПКМ по планете  /  В круг для посадки";
            int half = mc.font.width(hint) / 2 + 7;
            int y = g.guiHeight() - (ClientHubNavigation.current()==null?85:106);
            g.fill(mid-half, y-4, mid+half, y+13, 0xd0051021);
            g.drawCenteredString(mc.font, hint, mid, y, pad == NORMAL ? 0xff70ecff : 0xffffbd62);
            return;
        }
        var pad = flight.pad;
        int color = pad == NORMAL ? 0xff50e6ff : 0xffffaf49;
        int w = Math.min(228, g.guiWidth() - 16), x = mid - w / 2;
        // Leave the Jade tooltip above the crosshair and the hotbar below the route clear.
        int h = Mth.clamp(g.guiHeight() / 2 - 115, 32, 62);
        int y = Math.max(g.guiHeight() / 2 + 6, g.guiHeight() - h - 112);
        g.fill(x-1,y-1,x+w+1,y+h+33,0xea060f1e);
        String label = (flight.preview ? "Пробный рейс" : "Горизонт") + "  →  " + pad.title;
        g.drawString(mc.font,label,x+6,y+3,color,false);
        String eta = (int)Math.ceil((1-p)*DURATION/20f) + " с";
        g.drawString(mc.font,eta,x+w-6-mc.font.width(eta),y+3,0xffedf6ff,false);
        ClientLogisticsMap.departure(g,x,y+14,w,h,mc.level.getGameTime()*50L,pad == NORMAL ? 0 : 1,p*p*(3-2*p));
        g.fill(x,y+h+14,x+w,y+h+16,0xff233a54);
        g.fill(x,y+h+14,x+Math.round(w*p),y+h+16,color);
        g.drawCenteredString(mc.font,"ПКМ по планете  ·  Выйдите для отмены",mid,y+h+20,0xffd5ecff);
    }
}
