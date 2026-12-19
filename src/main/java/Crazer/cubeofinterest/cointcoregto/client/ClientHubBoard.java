package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubEchoClock;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubRoster;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubBoardData.*;

/** Suspended above the central aisle. The world displays share the same depth-tested renderer. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubBoard extends ClientHubBoardArt implements ClientHubHorizonArt.Canvas, ClientHubSilhouette.DepthPlot {
    private BufferBuilder hull;

    @Override public void hullVertex(float x,float y,float z,int color) {
        if (hull==null) hull=new BufferBuilder(524288);
        if (!hull.building()) hull.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        hull.vertex(plane,x,y,z).color(color).endVertex();
    }
    private static final float UNIT=1/32f;
    private static final double X=.5,Y=HubOrbitLift.DECK+9.125,Z=122.75;
    private static final AABB BOUNDS=new AABB(X-WIDTH*UNIT/2,Y-HEIGHT*UNIT,Z-.1,X+WIDTH*UNIT/2,Y,Z+.1);
    private static ClientHubBoard art;
    private static Feed feed;
    private static Connection origin;
    private static long preview=-1,refresh;
    private static Frame current;

    private final BufferBuilder mesh=new BufferBuilder(131072);
    private final MultiBufferSource.BufferSource text=MultiBufferSource.immediate(new BufferBuilder(65536));
    private final Matrix4f plane=new Matrix4f(),glyphs=new Matrix4f();

    private ClientHubBoard() {}

    static void receive(Connection sender,HubRoster roster) {
        if (!HubOrbitLift.station(Minecraft.getInstance().level)) return;
        origin=sender;
        feed=Feed.read(roster,Util.getMillis());
        refresh=0;
    }

    private static void clear() {
        feed=null;
        current=null;
        origin=null;
        preview=-1;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) clear();
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stationboard")
                .then(Commands.literal("edit").executes(ctx->ClientHubBoards.edit()))
                .then(Commands.literal("demo").executes(ctx->mode(true)))
                .then(Commands.literal("live").executes(ctx->mode(false))));
    }

    private static int mode(boolean demo) {
        var mc=Minecraft.getInstance();
        if (mc.player==null) return 0;
        if (!HubOrbitLift.station(mc.level)) {
            mc.player.displayClientMessage(Component.literal("Табло доступно на станции «Горизонт»."),true);
            return 0;
        }
        preview=demo?Util.getMillis():-1;
        refresh=0;
        mc.player.displayClientMessage(Component.literal(demo?"Табло · Локальное демо на 90 секунд":
                "Табло · Данные хаба"),true);
        return 1;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        if (!HubOrbitLift.station(mc.level)) return;
        var eye=event.getCamera().getPosition();
        ClientHubDestination.render(event,mc.level,eye);
        var display=ClientHubBoards.display(HubStationBoard.ARRIVALS,BOUNDS,UNIT);
        if (display.distance(eye)>56*56 || !event.getFrustum().isVisible(display.bounds)) return;
        long now=Util.getMillis();
        if (origin!=null && (origin!=ClientHub.connection() || !origin.isConnected())) clear();
        if (preview>=0 && now-preview>=DEMO_MS) { preview=-1; refresh=0; }
        if (current==null || now>=refresh) {
            current=preview>=0?ClientHubBoardData.demo(preview,now):
                    ClientHubBoardData.live(feed,now,ClientHubPower.liveFrame(now).circuits(),
                            ClientHubFreight.cargo(false,now),ClientHubFreight.cargo(true,now));
            if (preview<0 && ClientHubPower.previewing()) current=current.previewPower(ClientHubPower.frame().circuits());
            refresh=now+100;
        }
        if (art==null) art=new ClientHubBoard();
        art.plane.set(display.plane(event.getPoseStack().last().pose(),eye));
        art.interference=preview<0 ? ClientHubEcho.age(HubEchoClock.Event.BOARD,event.getPartialTick()) : -1;
        art.coordinates=ClientHubArrival.stage()>=5;
        art.draw(current,now,null,display);
    }

    static void worldPanel(RenderLevelStageEvent event,ClientHubDisplay display,ClientHubPanel panel) {
        if (art==null) art=new ClientHubBoard();
        art.plane.set(display.plane(event.getPoseStack().last().pose(),event.getCamera().getPosition()));
        art.draw(null,0,panel,display);
    }

    static void panel(Matrix4f plane,ClientHubPanel panel) {
        if (art==null) art=new ClientHubBoard();
        art.plane.set(plane);
        art.draw(null,0,panel,null);
    }

    // Both faces use negative local Z behind the glass. Leave the clipped corners open.
    static void backing(VertexConsumer out,Matrix4f plane,ClientHubDisplay display,boolean arrivals) {
        float w=display.width,h=display.height;
        if (arrivals) {
            strip(out,plane,w,0,8,8,0,0xff040f21);
            strip(out,plane,w,8,0,h-8,0,0xff040f21);
            strip(out,plane,w,h-8,0,h,8,0xff040f21);
        } else {
            strip(out,plane,w,0,0,h,0,0xff06101f);
        }
    }

    private static void strip(VertexConsumer out,Matrix4f plane,float width,float top,float insetTop,
                              float bottom,float insetBottom,int color) {
        out.vertex(plane,insetTop,top,-.5f).color(color).endVertex();
        out.vertex(plane,insetBottom,bottom,-.5f).color(color).endVertex();
        out.vertex(plane,width-insetBottom,bottom,-.5f).color(color).endVertex();
        out.vertex(plane,width-insetTop,top,-.5f).color(color).endVertex();
    }

    private void draw(Frame frame,long now,ClientHubPanel panel,ClientHubDisplay display) {
        var shader=RenderSystem.getShader();
        var color=RenderSystem.getShaderColor();
        float r=color[0],g=color[1],b=color[2],a=color[3];
        try {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            if (display!=null) {
                // Only the backing writes depth. Coplanar glass details must not fight each
                // other, while emissive objects behind a screen must fail the depth test.
                RenderSystem.depthMask(true);
                mesh.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
                backing(mesh,plane,display,panel==null);
                BufferUploader.drawWithShader(mesh.end());
            }
            RenderSystem.depthMask(false);
            mesh.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            if (panel==null) glass(frame,now);
            else panel.glass(this);
            if (hull!=null && hull.building()) {
                RenderSystem.depthMask(true);
                BufferUploader.drawWithShader(hull.end());
                RenderSystem.depthMask(false);
            }
            BufferUploader.drawWithShader(mesh.end());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(r,g,b,a);
            RenderSystem.setShader(()->shader);
        }
        if (panel==null) content(frame,now);
        else panel.ink(this);
        text.endBatch();
    }

    @Override public void quad(float x,float y,float a,float b,float c,float d,float u,float v,int color) {
        mesh.vertex(plane,x,y,0).color(color).endVertex();
        mesh.vertex(plane,a,b,0).color(color).endVertex();
        mesh.vertex(plane,c,d,0).color(color).endVertex();
        mesh.vertex(plane,u,v,0).color(color).endVertex();
    }

    @Override void planet(int x,int y,int radius,int side) {
        var out=text.getBuffer(RenderType.text(ClientLogisticsAtlas.texture()));
        float u=ClientLogisticsAtlas.planetU(side),r=ClientLogisticsAtlas.planetU(side+1);
        float v=ClientLogisticsAtlas.planetV();
        int light=LightTexture.FULL_BRIGHT;
        out.vertex(plane,x-radius,y-radius,.1f).color(-1).uv(u,v).uv2(light).endVertex();
        out.vertex(plane,x-radius,y+radius,.1f).color(-1).uv(u,1).uv2(light).endVertex();
        out.vertex(plane,x+radius,y+radius,.1f).color(-1).uv(r,1).uv2(light).endVertex();
        out.vertex(plane,x+radius,y-radius,.1f).color(-1).uv(r,v).uv2(light).endVertex();
    }

    @Override public void face(java.util.UUID player,int x,int y,int size) {
        var connection=Minecraft.getInstance().getConnection();
        var info=connection==null?null:connection.getPlayerInfo(player);
        var skin=info==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin(player):info.getSkinLocation();
        var out=text.getBuffer(RenderType.text(skin));
        for (int layer=0;layer<=1;layer++) {
            float u=(8+32*layer)/64f, v=8/64f, z=.2f+layer*.02f;
            int light=LightTexture.FULL_BRIGHT;
            out.vertex(plane,x,y,z).color(-1).uv(u,v).uv2(light).endVertex();
            out.vertex(plane,x,y+size,z).color(-1).uv(u,v+.125f).uv2(light).endVertex();
            out.vertex(plane,x+size,y+size,z).color(-1).uv(u+.125f,v+.125f).uv2(light).endVertex();
            out.vertex(plane,x+size,y,z).color(-1).uv(u+.125f,v).uv2(light).endVertex();
        }
    }

    @Override public void label(String value,int x,int y,int width,float size,int color,boolean bold,int align) {
        if (value.isEmpty()) return;
        Font font=Minecraft.getInstance().font;
        var style=bold?ClientHubTabFonts.heading():ClientHubTabFonts.body();
        var line=Component.literal(value).withStyle(style);
        int limit=(int)(width/size);
        if (font.width(line)>limit) {
            var head=font.substrByWidth(line,Math.max(0,limit-font.width(Component.literal("…").withStyle(style))));
            line=Component.literal(head.getString()+"…").withStyle(style);
        }
        float left=x+(width-font.width(line)*size)*align*.5f;
        glyphs.set(plane).translate(left,y,.15f).scale(size,size,1);
        font.drawInBatch(line,0,0,color,false,glyphs,text,Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
    }
}
