package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubOrbitLift.DECK;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubGuidance.*;
import static java.lang.Math.*;

/** Local guidance only. The server still owns boarding and arrival. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubNavigation {
    private static ClientHubNavigation trip;
    private static boolean openMap;
    private final LocalPlayer player;
    private final ClientLevel level;
    private final ClientHubGuidance guide;
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private int cooldown;
    private HubStationBoard.Pose last;

    private ClientHubNavigation(LocalPlayer player,ClientLevel level,ClientHubRoute.Target target) {
        this.player=player;
        this.level=level;
        guide=new ClientHubGuidance(target);
    }

    static ClientHubGuidance current() { return trip==null?null:trip.guide; }
    static void stop() { trip=null; }

    static void start(ClientHubRoute.Target target) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || !HubOrbitLift.station(mc.level)) return;
        trip=new ClientHubNavigation(mc.player,mc.level,target);
        mc.setScreen(null);
        mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(),.38f,1.3f);
        trip.update();
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stationnav").executes(ctx->{
            var mc=Minecraft.getInstance();
            if (mc.player==null) return 0;
            if (!HubOrbitLift.station(mc.level)) {
                mc.player.displayClientMessage(Component.literal("Навигация доступна на станции «Горизонт»."),true);
                return 0;
            }
            // Let the chat screen finish closing before opening the chart.
            openMap=true;
            return 1;
        }).then(Commands.literal("stop").executes(ctx->{
            stop();
            var player=Minecraft.getInstance().player;
            if (player!=null) player.displayClientMessage(Component.literal("Маршрут отключён"),true);
            return 1;
        })));
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        openMap=false;
        stop();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            openMap=false;
            if (trip!=null && trip.level==event.getLevel()) stop();
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || (trip==null && !openMap)) return;
        var mc=Minecraft.getInstance();
        if (openMap) {
            openMap=false;
            if (mc.player!=null && HubOrbitLift.station(mc.level) && mc.screen==null)
                ClientHubLogistics.openNavigation();
        }
        if (trip==null) return;
        if (mc.level!=trip.level || mc.player!=trip.player || !trip.player.isAlive()) stop();
        else if (!mc.isPaused() && --trip.cooldown<=0) trip.update();
    }

    private Tile check(int x,int z) {
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if (chunk==null) return Tile.UNKNOWN;
        pos.set(x,DECK-1,z);
        var floor=chunk.getBlockState(pos);
        if (!floor.isCollisionShapeFullBlock(level,pos) || !floor.getFluidState().isEmpty()) return Tile.BLOCKED;
        for (int h=0;h<=1;h++) {
            pos.setY(DECK+h);
            var state=chunk.getBlockState(pos);
            if (!state.isAir() && (!state.getFluidState().isEmpty() ||
                    !state.getCollisionShape(level,pos).isEmpty())) return Tile.BLOCKED;
        }
        return Tile.CLEAR;
    }

    private void update() {
        cooldown=4;
        var id=ClientHubRoute.board(guide.target);
        if (id!=null && !ClientHubBoards.saved(id).equals(last)) {
            last=ClientHubBoards.saved(id);
            int goal=ClientHubRoute.destination(guide.target,last);
            if (goal<0) {
                player.displayClientMessage(Component.literal("Рядом с табло нет доступного участка палубы"),true);
                stop();
                return;
            }
            guide.destination(goal);
        }
        if (guide.update(player.getBlockX(),player.getBlockZ(),player.getY()-DECK,this::check)==Status.ARRIVED) {
            player.displayClientMessage(Component.literal("Вы на месте · "+guide.target.title),true);
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.45f,1.3f);
            stop();
        }
    }

    static boolean visible(Minecraft mc) {
        return trip!=null && trip.level==mc.level && trip.player==mc.player && !mc.options.hideGui
                && trip.guide.status()==Status.READY;
    }

    static void render(Vec3 eye,float partial,PoseStack pose,MultiBufferSource.BufferSource buffers) {
        var nav=trip.guide;
        pose.pushPose();
        try {
            pose.translate(.5-eye.x,DECK-eye.y,.5-eye.z);
            var matrix=pose.last().pose();
            var out=buffers.getBuffer(RenderType.debugQuads());
            double time=(trip.level.getGameTime()%72000+partial)/20.0;
            ClientHubTrail.draw(nav.path(),nav.start(),nav.end(),nav.target.color,time,
                    (x,y,z,c)->out.vertex(matrix,x,y,z).color(c).endVertex());
        } finally {
            pose.popPose();
            buffers.endBatch();
        }
    }

    static void overlay(Minecraft mc,GuiGraphics g) {
        if (trip==null || trip.player!=mc.player || trip.level!=mc.level) return;
        var nav=trip.guide;
        String suffix=switch (nav.status()) {
            case OFF_DECK -> "Вернитесь на палубу Y "+DECK;
            case WAIT -> "Загрузка палубы";
            case DETOUR -> "Ищем обход";
            default -> nav.remaining()+" м";
        };
        String arrow="";
        if (nav.status()==Status.READY) {
            var path=nav.path();
            int i=min(nav.start()+3,nav.end());
            double yaw=atan2(mc.player.getX()-path.x(i)-.5,path.z(i)+.5-mc.player.getZ());
            int turn=(int)round((yaw-toRadians(mc.player.getYRot()))*4/PI);
            arrow="↑↗→↘↓↙←↖".charAt(floorMod(turn,8))+"  ";
        }
        int color=0xff000000|nav.target.color;
        String label=arrow+nav.target.title+"  ·  "+suffix;
        // Vanilla paints the selected item and action bar 59 and 68 pixels above the bottom.
        int mid=g.guiWidth()/2,y=g.guiHeight()-85,half=mc.font.width(label)/2+8;
        g.fill(mid-half,y-4,mid+half,y+12,0xda061426);
        g.fill(mid-half,y-4,mid-half+2,y+12,color);
        g.drawCenteredString(mc.font,label,mid,y,color);
    }
}
