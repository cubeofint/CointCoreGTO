package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.State;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubHorizon.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubHorizonArt.*;
import static org.lwjgl.glfw.GLFW.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubHorizon {
    private static final float UNIT=1/48f;
    private static final double Y=FLOOR+5.25, Z=WALL_Z+.5;
    private static final AABB LEFT=bounds(false), RIGHT=bounds(true);
    private static Connection origin;
    private static ClientLevel station;
    private static ClientHubHologram ghost;
    private static Projection projection;
    private static View feed;
    private static long projected, received;
    private static Boolean open;

    private static AABB bounds(boolean helios) {
        double x=.5+(helios?WALL_X:-WALL_X);
        return new AABB(x-W*UNIT/2,Y-H*UNIT,Z-.05,x+W*UNIT/2,Y,Z+.05);
    }

    private static ClientHubDisplay display(boolean helios) {
        return ClientHubBoards.display(helios?HubStationBoard.HELIOS:HubStationBoard.MEMORIAL,
                helios?RIGHT:LEFT,UNIT);
    }

    public static void receive(Connection sender,Object packet) {
        var mc=Minecraft.getInstance();
        if (sender==null || sender!=ClientHub.connection() || !sender.isConnected() || !HubOrbitLift.station(mc.level)) return;
        if (origin!=sender || station!=mc.level) clear();
        origin=sender;
        station=mc.level;
        long now=Util.getMillis();
        if (packet instanceof View data) {
            feed=data; received=now;
        } else if (packet instanceof Projection p) {
            projection=p; projected=now;
            if (ghost!=null) ghost.update(p);
        }
    }

    static boolean project(State s,Matrix4f pose,Matrix4f perspective,long now) {
        if (projection==null || now-projected>12000 || origin!=ClientHub.connection()
                || station!=Minecraft.getInstance().level) return false;
        if (ghost==null) {
            ghost=new ClientHubHologram();
            ghost.update(projection);
        }
        if (!ghost.matches(s)) return false;
        var model=new Matrix4f(pose).translate(0,-s.coreY()-.5f,0);
        ghost.draw(model,perspective,now,ClientHubPower.liveFrame(now).onStation().circuits());
        return true;
    }

    private static void release() {
        projection=null;
        if (ghost!=null) {
            var old=ghost;
            ghost=null;
            Minecraft.getInstance().execute(old::close);
        }
    }

    private static void clear() {
        release();
        feed=null; origin=null; station=null; open=null;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ClientLevel level && HubOrbitLift.station(level)) clear();
    }

    private static boolean local() {
        var server=Minecraft.getInstance().getSingleplayerServer();
        return server!=null && !server.isPublished();
    }

    private static View view() {
        if (local()) return new View(ClientHubPower.frame().onStation().circuits(),false,List.of());
        return feed;
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("memorial").executes(c->inspect(false)));
        e.getDispatcher().register(Commands.literal("helios").executes(c->inspect(true)));
    }

    private static int inspect(boolean helios) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || !HubOrbitLift.station(mc.level)) {
            if (mc.player!=null) mc.player.displayClientMessage(Component.literal("Архив находится на станции «Горизонт»."),true);
            return 0;
        }
        open=helios;
        return 1;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (origin!=null && (origin!=ClientHub.connection() || station!=mc.level || !origin.isConnected())) clear();
        long now=Util.getMillis();
        if (projection!=null && now-projected>12000) release();
        if (feed!=null && now-received>12000) feed=null;
        if (open==null || mc.player==null || !HubOrbitLift.station(mc.level)) return;
        boolean helios=open;
        open=null;
        if (display(helios).distance(mc.player.getEyePosition())>14*14) {
            ClientHubNavigation.start(helios?ClientHubRoute.Target.HELIOS:ClientHubRoute.Target.MEMORIAL);
            return;
        }
        mc.setScreen(new Inspector(helios));
        chime();
    }

    @SubscribeEvent public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        var mc=Minecraft.getInstance();
        if (!e.isUseItem() || mc.screen!=null || mc.player==null || !HubOrbitLift.station(mc.level)) return;
        var eye=mc.player.getEyePosition();
        var look=mc.player.getLookAngle();
        double wall=display(false).hit(eye,look,10),archive=display(true).hit(eye,look,10);
        double range=Math.min(wall,archive);
        if (!Double.isFinite(range)) return;
        var trace=mc.player.pick(range,1,false);
        if (trace.getType()!=HitResult.Type.MISS || mc.hitResult!=null && mc.hitResult.getType()==HitResult.Type.ENTITY
                && mc.hitResult.getLocation().distanceTo(eye)<range) return;
        e.setSwingHand(false);
        e.setCanceled(true);
        inspect(archive<wall);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || !HubOrbitLift.station(Minecraft.getInstance().level)) return;
        var eye=e.getCamera().getPosition();
        long now=Util.getMillis();
        for (int i=0;i<2;i++) {
            var panel=display(i==1);
            if (panel.distance(eye)>56*56 || !e.getFrustum().isVisible(panel.bounds)) continue;
            ClientHubBoard.worldPanel(e,panel,new ClientHubHorizonArt(view(),i==1,false,false,local(),0,-1,now,0));
        }
    }

    private static void chime() {
        var p=Minecraft.getInstance().player;
        if (p!=null) p.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.28f,1.24f);
    }

    private static final class Inspector extends Screen {
        private final boolean helios;
        private long started=Util.getMillis();
        private int index;
        private UUID selected;
        private boolean timeline;
        private float scale, x, y;

        Inspector(boolean helios) {
            super(Component.literal(helios?"Чёрный ящик «Гелиоса»":"Стена инженеров"));
            this.helios=helios;
        }

        @Override public boolean isPauseScreen() { return false; }
        @Override protected void init() {
            scale=ClientHubDisplay.inspectorScale(width,height,W,H);
            x=(width-W*scale)/2; y=(height-H*scale)/2;
        }

        @Override public void tick() {
            if (!HubOrbitLift.station(minecraft.level) || minecraft.player==null
                    || display(helios).distance(minecraft.player.getEyePosition())>16*16) {
                onClose();
                return;
            }
            var v=view();
            if (helios) {
                if (v==null || index>=v.unlocked()) { index=0; started=Util.getMillis(); }
            } else if (v!=null) {
                index=0;
                for (int i=0;i<v.seasons().size();i++) if (v.seasons().get(i).run().equals(selected)) index=i;
            }
        }

        private int hit(double mx,double my) {
            double a=(mx-x)/scale,b=(my-y)/scale;
            if (a>=409 && a<435 && b>=8 && b<30) return 11;
            var v=view();
            if (helios) {
                if (a>=270 && a<399 && b>=8 && b<30) return 13;
                int i=(int)((a-13)/47);
                if (a>=13 && (a-13)%47<44 && b>=208 && b<230 && i<9) return i;
            } else {
                if (a>=288 && a<435 && b>=207 && b<231) return 12;
                if (v!=null && v.seasons().size()>1 && b>=8 && b<30) {
                    if (a>=267 && a<289) return 9;
                    if (a>=378 && a<400) return 10;
                }
            }
            return -1;
        }

        private boolean select(int action) {
            var v=view();
            if (action==11) { onClose(); return true; }
            if (action==13 && helios) ClientHubObservatory.archive(this);
            else if (action==12 && !helios) timeline=!timeline;
            else if (!helios && (action==9 || action==10) && v!=null && v.seasons().size()>1) {
                index=Math.floorMod(index+(action==10?1:-1),v.seasons().size());
                selected=v.seasons().get(index).run();
            } else if (helios && v!=null && action>=0 && action<9 && action<v.unlocked()) {
                index=action;
                started=Util.getMillis();
            } else return false;
            chime();
            return true;
        }

        @Override public boolean mouseClicked(double mx,double my,int button) {
            return button==0 && select(hit(mx,my)) || super.mouseClicked(mx,my,button);
        }

        @Override public boolean keyPressed(int key,int scan,int mods) {
            if (key==GLFW_KEY_RIGHT || key==GLFW_KEY_LEFT) {
                int step=key==GLFW_KEY_RIGHT?1:-1;
                return select(helios?index+step:step>0?10:9);
            }
            if (key==GLFW_KEY_SPACE) {
                if (!helios) return select(12);
                var v=view();
                var tape=v==null?null:ClientHubHelios.read(v.unlocked(),index);
                if (tape!=null) {
                    long now=Util.getMillis(),length=tape.length()*36L;
                    started=now-started<length ? now-length : now;
                    return true;
                }
            }
            return super.keyPressed(key,scan,mods);
        }

        @Override public void render(GuiGraphics graphics,int mx,int my,float partial) {
            renderBackground(graphics);
            graphics.flush();
            long now=Util.getMillis();
            var plane=new Matrix4f(graphics.pose().last().pose()).translate(x,y,30).scale(scale,scale,1);
            ClientHubBoard.panel(plane,new ClientHubHorizonArt(view(),helios,true,timeline,local(),
                    index,hit(mx,my),now,Math.max(0,now-started)));
        }
    }
}
