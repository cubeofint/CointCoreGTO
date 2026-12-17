package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubHorizonNetwork;
import Crazer.cubeofinterest.cointcoregto.HubHorizonStory;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubReactorLaunch;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubArrivalArt.*;

/** Local cockpit. The player stays at the actual spawn throughout, including when the scene is skipped. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubArrival extends Screen {
    private static final ResourceLocation SKY=ResourceLocation.tryParse("cointcoregto:textures/horizon/orbit.png");
    private static Connection sender;
    private static ClientLevel source;
    private static UUID offered,completed;
    private static boolean replay;
    private static int installed;
    private static long last;
    private final UUID ticket;
    private final ClientLevel world;
    private final String name;
    private final ClientHubSilhouette hull=new ClientHubSilhouette(ClientHubSilhouette.Shape.HORIZON);
    private final int stage;
    private final long start;
    private long previous=-1;
    private boolean done;
    private float scale,halfW,halfH;

    private ClientHubArrival(Minecraft mc, UUID ticket) {
        super(Component.literal("Прибытие на «Горизонт»"));
        world=mc.level;
        name=mc.player.getGameProfile().getName();
        this.ticket=ticket;
        stage=stage();
        start=Util.getMillis();
    }

    public static void receive(Connection from,HubHorizonStory.Feed feed) {
        var mc=Minecraft.getInstance();
        if (from==null || from!=ClientHub.connection() || !from.isConnected() || mc.level==null) return;
        if (!HubOrbitLift.station(mc.level) && mc.level.dimension()!=UmbraTransit.UMBRA) return;
        if (sender!=from || source!=mc.level) clear();
        sender=from;
        source=mc.level;
        installed=feed.stage();
        last=Util.getMillis();
        offered=feed.ticket();
    }

    static boolean local() {
        var server=Minecraft.getInstance().getSingleplayerServer();
        return server!=null && !server.isPublished();
    }

    static int stage() {
        if (local() && ClientHubPower.previewing()) return ClientHubPower.frame().onStation().circuits();
        return source==Minecraft.getInstance().level && sender==ClientHub.connection()
                && Util.getMillis()-last<16_000 ? installed : 0;
    }

    static boolean ignition() {
        int ignition=ClientHubPower.frame().launch();
        return ignition>=0 && ignition<HubReactorLaunch.DURATION;
    }

    private static void clear() {
        sender=null; source=null; offered=null; completed=null; installed=0; replay=false;
        ClientHubEcho.clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ClientLevel) clear();
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("stationarrival").executes(c->{
            var mc=Minecraft.getInstance();
            if (mc.player==null || !HubOrbitLift.station(mc.level)) {
                if (mc.player!=null) mc.player.displayClientMessage(Component.literal("Просмотр доступен на «Горизонте»."),true);
                return 0;
            }
            replay=true;
            return 1;
        }));
        ClientHubEcho.commands(e);
    }

    private static boolean safe(Minecraft mc) {
        var p=mc.player;
        return p!=null && p.isAlive() && !p.isPassenger() && !p.isSleeping() && !p.isSpectator()
                && HubOrbitLift.station(mc.level) && !ClientHubOrbitLift.departing(mc) && !ignition();
    }

    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (sender!=null && (sender!=ClientHub.connection() || source!=mc.level || !sender.isConnected())) clear();
        ClientHubEcho.tick(mc);
        if (!replay && (offered==null || offered.equals(completed) || Util.getMillis()-last>=16000)) return;
        if (mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive()) return;
        boolean manual=replay;
        replay=false;
        if (!safe(mc) || !mc.level.hasChunkAt(mc.player.blockPosition())) return;
        if (!manual && !mc.player.onGround() && !mc.player.getAbilities().flying) return;
        mc.setScreen(new ClientHubArrival(mc,offered!=null && !offered.equals(completed)?offered:null));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        scale=Math.min(width/580f,height/340f);
        halfW=width/(2*scale);
        halfH=height/(2*scale);
    }

    @Override public void tick() {
        if (world!=minecraft.level || !safe(minecraft)) {
            minecraft.setScreen(null);
            return;
        }
        long ms=Util.getMillis()-start;
        if (previous<0) minecraft.player.playSound(SoundEvents.BEACON_AMBIENT,.31f,.68f);
        if (previous<4200 && ms>=4200) minecraft.player.playSound(SoundEvents.NOTE_BLOCK_CHIME.get(),.22f,1.3f);
        if (previous<DOCK && ms>=DOCK) minecraft.player.playSound(SoundEvents.PISTON_EXTEND,.42f,.58f);
        if (previous<SEALED && ms>=SEALED) minecraft.player.playSound(SoundEvents.IRON_DOOR_CLOSE,.46f,.64f);
        if (previous<OPEN && ms>=OPEN) minecraft.player.playSound(SoundEvents.IRON_DOOR_OPEN,.37f,.8f);
        previous=ms;
        if (ms>=FINISH) finish();
    }

    private void finish() {
        if (done || minecraft.screen!=this) return;
        done=true;
        minecraft.setScreen(null);
        if (world!=minecraft.level || !safe(minecraft)) return;
        if (ticket!=null && ticket.equals(offered) && sender==ClientHub.connection() && sender.isConnected()) {
            completed=ticket;
            HubHorizonNetwork.arrived(ticket);
        }
        if (ticket==null && ClientHubNavigation.current()!=null) return;
        ClientHubNavigation.start(stage==9?ClientHubRoute.Target.MEMORIAL:ClientHubRoute.Target.REACTOR);
        minecraft.player.displayClientMessage(Component.literal(stage==9?
                "Горизонт · Стена инженеров   /   Архив «Гелиоса» — /helios":
                "Горизонт · Следуйте за дорожкой к «Авроре»   /   Список поставок — /project"),false);
    }

    @Override public void onClose() { finish(); }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key==GLFW.GLFW_KEY_ESCAPE || key==GLFW.GLFW_KEY_SPACE) {
            finish();
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    private boolean hover(double x,double y) {
        return skip((float)(x/scale-halfW),(float)(y/scale-halfH),halfH);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==0 && hover(x,y)) { finish(); return true; }
        return super.mouseClicked(x,y,button);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        long ms=Util.getMillis()-start;
        if (ms<SEALED) {
            // Fixed angular size of the two home worlds, even when the viewport is not 16:9.
            int span=(int)Math.min(3600,halfW*3.86);
            int tall=(int)Math.min(1600,halfH*3.86);
            float drift=1-(float)ClientHubTransitMesh.ease(ms/12000d);
            g.blit(SKY,0,0,width,height,2048-span*.5f+drift*106,848-tall*.5f+drift*80,
                    span,tall,4096,2048);
        }
        g.flush();
        var plane=new Matrix4f(g.pose().last().pose()).translate(width*.5f,height*.5f,30).scale(scale,scale,1);
        ClientHubBoard.panel(plane,new ClientHubArrivalArt(hull,name,stage,ms,halfW,halfH,hover(mx,my)));
    }
}
