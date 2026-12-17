package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** All viewers use the same station game clock. Only loaded floor tiles are sampled. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientHubDeckLight {
    private static final int RADIUS = 48;
    private static final List<Tile> tiles = new ArrayList<>();
    private static long start = -1;
    private static int centerX, centerZ;
    private record Tile(int x, int z, float arrival, float strength, boolean lamp) {}

    private ClientHubDeckLight() {}

    public static void receive(Connection sender) {
        if (sender != null && sender == ClientHub.connection() && !ClientHubPower.frame().active())
            start(Minecraft.getInstance().level);
    }

    static void ignition(ClientLevel level, int elapsed) {
        start(level);
        start -= elapsed/50;
    }

    static void cancel() { clear(); }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stationwave").executes(context -> {
            var level = Minecraft.getInstance().level;
            if (!HubOrbitLift.station(level)) {
                context.getSource().sendFailure(Component.literal("Световую волну можно посмотреть на станции «Горизонт»."));
                return 0;
            }
            start(level);
            return 1;
        }));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) clear();
    }

    private static void start(ClientLevel level) {
        clear();
        if (HubOrbitLift.station(level)) start = level.getGameTime();
    }

    private static void clear() {
        start = -1;
        tiles.clear();
        centerX = Integer.MIN_VALUE;
    }

    private static void sample(ClientLevel level, int cx, int cz) {
        tiles.clear();
        centerX = cx;
        centerZ = cz;
        var pos = new BlockPos.MutableBlockPos();
        for (int z = cz - RADIUS; z <= cz + RADIUS; z++) {
            for (int x = cx - RADIUS; x <= cx + RADIUS; x++) {
                int d2 = (x-cx)*(x-cx) + (z-cz)*(z-cz);
                if (d2 >= RADIUS*RADIUS) continue;
                pos.set(x, HubOrbitLift.DECK - 1, z);
                if (!level.hasChunkAt(pos)) continue;
                var floor = level.getBlockState(pos);
                if (floor.isAir() || !floor.isCollisionShapeFullBlock(level, pos)) continue;
                boolean lamp = floor.getLightEmission(level, pos) > 0;
                if (!level.isEmptyBlock(pos.move(0, 1, 0))) continue;
                float r = (float)Math.hypot(x, z);
                if (r > 310) continue;
                tiles.add(new Tile(x, z, .24f + ClientHubCircuits.waveDistance(x,z) / 62, Mth.clamp((RADIUS - Mth.sqrt(d2)) / 12, 0, 1), lamp));
            }
        }
    }

    static long pulseAge(long gameTime) { return Math.floorMod(gameTime,300L); }

    static boolean active(ClientLevel level, boolean ceremony) {
        long now=level.getGameTime();
        if (start>=0 && (now<start || now-start>=160)) clear();
        if (start<0 && !ceremony) {
            long age=pulseAge(now);
            if (age<160) start=now-age;
        }
        return start>=0;
    }

    static void render(ClientLevel level, Vec3 eye, float partial, PoseStack pose, MultiBufferSource.BufferSource buffers) {
        float t = (level.getGameTime() - start + partial) / 20f;
        if (t >= 8 || t < 0) { clear(); return; }
        if (eye.y < HubOrbitLift.DECK || eye.y > HubOrbitLift.DECK + 100) return;
        int x = Mth.floor(eye.x), z = Mth.floor(eye.z);
        if (centerX == Integer.MIN_VALUE || Math.abs(centerX-x) > 14 || Math.abs(centerZ-z) > 14)
            sample(level, x, z);
        pose.pushPose();
        try {
            pose.translate(-eye.x, HubOrbitLift.DECK - eye.y, -eye.z);
            Matrix4f matrix = pose.last().pose();
            var mesh = buffers.getBuffer(RenderType.debugQuads());
            float fade = Mth.clamp((8-t)/1.7f, 0, 1);
            for (var tile : tiles) {
                float age = t - tile.arrival;
                if (age < -.28f) continue;
                float head = Math.max(0, 1 - Math.abs(age) / .28f);
                float tail = Mth.clamp(age / .55f + .5f, 0, 1);
                float power = tile.strength * fade;
                boolean right = tile.x > 0;
                float brightness = head * .43f + tail * (tile.lamp ? .64f : .105f);
                int alpha = Math.min(232, (int)(power * brightness * 255));
                if (alpha < 1) continue;
                int rgb = right ? 0xffb438 : 0x37dfff;
                if (tile.lamp) rgb = right ? 0xffe6a3 : 0xb5fbff;
                float u = tile.x, v = tile.z;
                int c = alpha << 24 | rgb;
                float y = .012f;
                mesh.vertex(matrix, u,y,v).color(c).endVertex();
                mesh.vertex(matrix, u,y,v+1).color(c).endVertex();
                mesh.vertex(matrix, u+1,y,v+1).color(c).endVertex();
                mesh.vertex(matrix, u+1,y,v).color(c).endVertex();
                if (tile.lamp) {
                    int glow = ((int)(alpha*.48f) << 24) | rgb;
                    float h = y + .3f + .85f*head;
                    ray(mesh, matrix, u,v+.5f,u+1,v+.5f,h,glow);
                    ray(mesh, matrix, u+.5f,v,u+.5f,v+1,h,glow);
                }
            }
            buffers.endBatch();
        } finally {
            pose.popPose();
        }
    }

    private static void ray(VertexConsumer mesh, Matrix4f mat, float x, float z, float u, float v, float h, int color) {
        int transparent = color & 0xffffff;
        mesh.vertex(mat,x,.014f,z).color(color).endVertex();
        mesh.vertex(mat,u,.014f,v).color(color).endVertex();
        mesh.vertex(mat,u,h,v).color(transparent).endVertex();
        mesh.vertex(mat,x,h,z).color(transparent).endVertex();
    }
}
