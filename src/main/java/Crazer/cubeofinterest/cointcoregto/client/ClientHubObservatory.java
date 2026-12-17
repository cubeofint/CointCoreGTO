package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubObservatoryNetwork;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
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

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubScope.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubObservatory {
    private static final ResourceLocation SKY=ResourceLocation.tryParse("cointcoregto:textures/horizon/orbit.png");
    private static final AABB PANEL=new AABB(X-2.25,113.1,DESK-.08,X+2.25,114.9,DESK+.08);
    private static final List<Shot> practice=new ArrayList<>();
    private static Connection origin;
    private static ClientLevel station;
    private static HubObservatoryNetwork.View view;
    private static long received,frame;
    private static float azimuth,elevation=HOME.pitch(),zoom=1;
    private static boolean open;

    public static void receive(Connection from,HubObservatoryNetwork.View data) {
        var mc=Minecraft.getInstance();
        if (from==null || from!=ClientHub.connection() || !from.isConnected() || !HubOrbitLift.station(mc.level)) return;
        origin=from; station=mc.level; view=data; received=Util.getMillis();
    }

    private static void clear() {
        origin=null; station=null; view=null; open=false; frame=0; practice.clear();
        azimuth=0; elevation=HOME.pitch(); zoom=1;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ClientLevel level && HubOrbitLift.station(level)) clear();
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("observatory").executes(c->{
            var mc=Minecraft.getInstance();
            if (!HubOrbitLift.station(mc.level)) {
                if (mc.player!=null) mc.player.displayClientMessage(Component.literal("Телескоп находится на «Горизонте»."),true);
                return 0;
            }
            open=true;
            return 1;
        }));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (view!=null && (origin!=ClientHub.connection() || station!=mc.level || Util.getMillis()-received>4500)) view=null;
        if (!open) return;
        open=false;
        if (mc.player==null || !HubOrbitLift.station(mc.level)) return;
        if (!nearby()) {
            ClientHubNavigation.start(ClientHubRoute.Target.OBSERVATORY);
            return;
        }
        mc.setScreen(new Lens(null));
        sound();
    }

    private static boolean nearby() {
        var p=Minecraft.getInstance().player;
        return p!=null && HubStationBoard.atDesk(ClientHubBoards.pose(HubStationBoard.OBSERVATORY),
                p.getX(),p.getY(),p.getZ());
    }

    private static ClientHubDisplay display() {
        return ClientHubBoards.display(HubStationBoard.OBSERVATORY,PANEL,1/72f);
    }

    static void archive(Screen parent) { Minecraft.getInstance().setScreen(new Lens(parent)); }
    private static void sound() {
        var p=Minecraft.getInstance().player;
        if (p!=null) p.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.24f,1.3f);
    }

    @SubscribeEvent public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        var mc=Minecraft.getInstance();
        if (!e.isUseItem() || mc.screen!=null || !HubOrbitLift.station(mc.level) || !nearby()) return;
        var eye=mc.player.getEyePosition();
        double range=display().hit(eye,mc.player.getLookAngle(),10);
        if (!Double.isFinite(range) || mc.player.pick(range,1,false).getType()!=HitResult.Type.MISS
                || mc.hitResult!=null && mc.hitResult.getType()==HitResult.Type.ENTITY
                && mc.hitResult.getLocation().distanceToSqr(eye)<range*range) return;
        e.setSwingHand(false);
        e.setCanceled(true);
        open=true;
    }

    static void drive(ClientHubTelescope art,double time) {
        long now=Util.getMillis();
        var aim=Minecraft.getInstance().screen instanceof Lens l && !l.s.archive ? l.s.lens :
                view!=null?view.motor():HOME;
        float k=frame==0 ? 1 : (float)(1-exp(-max(0,now-frame)*.005));
        frame=now;
        azimuth=wrap(azimuth+wrap(aim.yaw()-azimuth)*k);
        elevation+=(aim.pitch()-elevation)*k;
        zoom+=(aim.zoom()-zoom)*k;
        art.telescope(time*.05,azimuth,elevation,zoom,aim.mode());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES ||
                !HubOrbitLift.station(Minecraft.getInstance().level)) return;
        var eye=e.getCamera().getPosition();
        var panel=display();
        if (panel.distance(eye)>46*46 || !e.getFrustum().isVisible(panel.bounds)) return;
        ClientHubBoard.worldPanel(e,panel,CONSOLE);
    }

    private static final ClientHubPanel CONSOLE=new ClientHubPanel() {
        public void glass(ClientHubHorizonArt.Canvas c) {
            c.quad(0,0,0,128,324,128,324,0,0xff07172a);
            c.quad(0,0,0,2,324,2,324,0,0xff51e3f7);
            for (int i=0;i<5;i++) {
                int x=20+i*58;
                int n=ClientHubArrival.local()?practice.size():view==null?0:view.shots().size();
                c.quad(x,74,x,77,x+52,77,x+52,74,i<n?0xff61ffd0:0xff355474);
            }
        }
        public void ink(ClientHubHorizonArt.Canvas c) {
            c.label("ОБСЕРВАТОРИЯ",8,15,308,2.52f,0xffebfeff,true,1);
            c.label("Расследование аварии «Гелиоса»",12,49,300,1.28f,0xffa4bcde,false,1);
            c.label("ПКМ    /    Открыть телескоп",8,92,308,1.67f,0xff66eeff,true,1);
        }
    };

    private static final class Lens extends Screen {
        private final Screen parent;
        private final ClientHubScope s=new ClientHubScope();
        private final ClientHubScopeArt art=new ClientHubScopeArt(s);
        private final Exposure demo=new Exposure();
        private final ClientHubPanel image=new ClientHubPanel() {
            public void glass(ClientHubHorizonArt.Canvas c) { art.optics(c); }
            public void ink(ClientHubHorizonArt.Canvas c) {}
        };
        private float x,y,scale;
        private boolean drag,transmitting;
        private Aim sent;
        private long last=-100;

        Lens(Screen parent) {
            super(Component.literal("Обсерватория «Горизонта»"));
            this.parent=parent;
            s.archive=s.fromWall=parent!=null;
            update();
            if (s.archive && !s.shots.isEmpty()) s.selected=s.shots.get(0).target();
        }
        @Override public boolean isPauseScreen() { return false; }
        @Override protected void init() {
            scale=s.fromWall?ClientHubDisplay.inspectorScale(width,height,W,H)
                    :min((width-10f)/W,(height-10f)/H);
            x=(width-W*scale)/2; y=(height-H*scale)/2;
        }
        private void update() {
            s.local=ClientHubArrival.local();
            s.connected=s.local || view!=null;
            var available=s.local?List.copyOf(practice):view==null?List.<Shot>of():view.shots();
            if (!available.equals(s.shots)) {
                s.shots=available;
                s.cipher=false;
                s.pulse="";
            }
            s.update(Minecraft.getInstance().level.getGameTime(),s.local?ClientHubArrival.stage():view==null?0:view.stage());
            if (s.local) {
                for (var t:TARGETS) if (t.echo!=null) {
                    float age=ClientHubEcho.age(t.echo,0);
                    if (age>=0 && s.stage>=t.stage) s.phases[t.ordinal()]=age/t.echo.duration;
                }
            }
            if (s.archive) return;
            for (int i=0;i<2;i++) {
                var v=ClientHubFreight.sighting(i,Util.getMillis());
                s.flights[i]=v==null?null:new Bearing((float)toDegrees(atan2(v.x,-v.z)),
                        (float)toDegrees(atan2(v.y,hypot(v.x,v.z))));
            }
            s.follow();
        }
        @Override public void tick() {
            if (minecraft.player==null || !HubOrbitLift.station(minecraft.level) ||
                    (!s.fromWall && !nearby()) || s.fromWall && minecraft.player.position().distanceToSqr(
                            ClientHubBoards.center(HubStationBoard.HELIOS))>32*32) {
                minecraft.setScreen(null);
                return;
            }
            update();
            if (s.archive) return;
            if (s.exposing && (!s.connected || s.find(s.selected)!=null || s.centered()!=s.selected)) {
                if (s.find(s.selected)!=null) sound();
                s.exposing=false;
            }
            if (s.local) {
                var t=demo.sample(s.tick,s.exposing?s.selected:null);
                s.elapsed=demo.elapsed(s.tick);
                if (t!=null) {
                    practice.add(new Shot(t,minecraft.player.getGameProfile().getName(),System.currentTimeMillis(),
                            s.phase(t),s.lens));
                    s.shots=List.copyOf(practice);
                    s.exposing=false;
                    sound();
                }
            } else if (s.connected) {
                s.elapsed=s.exposing?view.elapsed():0;
                if (s.tick-last>=4 && (s.exposing || transmitting || !s.lens.equals(sent) || s.tick-last>=100)) {
                    HubObservatoryNetwork.aim(origin,s.lens,s.exposing);
                    last=s.tick;
                    sent=s.lens;
                    transmitting=s.exposing;
                }
            }
        }

        private void cancel() {
            if (transmitting && origin==ClientHub.connection()) HubObservatoryNetwork.aim(origin,s.lens,false);
            transmitting=false;
            demo.stop();
            s.stop();
        }

        @Override public void removed() { cancel(); }
        @Override public void onClose() {
            if (s.cipher) { s.cipher=false; return; }
            if (s.archive && parent==null) { s.archive=false; return; }
            minecraft.setScreen(parent);
        }

        private boolean choose(int code) {
            if (code<0) return false;
            if (code==EXIT) { minecraft.setScreen(null); return true; }
            if (code>=CIPHER) {
                if (!s.key(code)) return false;
                minecraft.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.28f,s.decoded()?1.65f:code==HOLD?.63f:1.16f);
                return true;
            }
            if (code==ARCHIVE) {
                cancel();
                s.cipher=false;
                if (parent!=null) { onClose(); return true; }
                s.archive=!s.archive;
                if (s.archive && s.find(s.selected)==null && !s.shots.isEmpty()) s.selected=s.shots.get(0).target();
            } else if (code<TARGETS.size()) {
                s.select(TARGETS.get(code));
            } else if (s.archive) return false;
            else if (code>=DIAL && code<DIAL+3) s.mode(Mode.values()[code-DIAL]);
            else if (code==LESS || code==MORE) s.zoom(s.lens.zoom()+(code==MORE?1:-1));
            else if (code==SCAN) {
                if (minecraft.player.isSpectator() || minecraft.player.isPassenger()) {
                    minecraft.player.displayClientMessage(Component.literal("Для снимка встаньте у пульта."),false);
                    return true;
                }
                if (!s.begin()) return true;
            } else if (code==CARGO || code==CARGO+1) {
                if (s.flights[code-CARGO]==null) return true;
                s.stop();
                s.freight=code-CARGO;
                s.zoom(4); s.follow();
            } else return false;
            sound();
            return true;
        }

        @Override public boolean mouseClicked(double mx,double my,int button) {
            double a=(mx-x)/scale,b=(my-y)/scale;
            if (button==0 && !s.archive && s.plate().contains(a,b)) {
                drag=true;
                return true;
            }
            return button==0 && choose(s.hit(a,b)) || super.mouseClicked(mx,my,button);
        }
        @Override public boolean mouseReleased(double a,double b,int button) {
            if (button==0) drag=false;
            return super.mouseReleased(a,b,button);
        }
        @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
            if (!drag || s.archive || button!=0) return super.mouseDragged(mx,my,button,dx,dy);
            float k=1/(scale*s.plate().pixels());
            s.pan((float)-dx*k,(float)dy*k);
            return true;
        }
        @Override public boolean mouseScrolled(double a,double b,double delta) {
            return !s.archive && choose(delta>0?MORE:LESS);
        }
        @Override public boolean keyPressed(int key,int scan,int mods) {
            if (!s.archive) {
                if (key>=GLFW_KEY_1 && key<=GLFW_KEY_3) return choose(DIAL+key-GLFW_KEY_1);
                if (key==GLFW_KEY_SPACE) return choose(SCAN);
                if (key==GLFW_KEY_EQUAL || key==GLFW_KEY_MINUS) return choose(key==GLFW_KEY_EQUAL?MORE:LESS);
            }
            if (s.cipher) return super.keyPressed(key,scan,mods);
            if (key==GLFW_KEY_LEFT || key==GLFW_KEY_RIGHT) {
                int d=key==GLFW_KEY_LEFT?-1:1;
                if (s.archive) return choose(floorMod(s.selected.ordinal()+d,TARGETS.size()));
                s.pan(d*3f/s.lens.zoom(),0); return true;
            }
            if (!s.archive && (key==GLFW_KEY_DOWN || key==GLFW_KEY_UP)) {
                s.pan(0,(key==GLFW_KEY_UP?3f:-3f)/s.lens.zoom()); return true;
            }
            return super.keyPressed(key,scan,mods);
        }

        @Override public void render(GuiGraphics g,int mx,int my,float partial) {
            renderBackground(g);
            art.hover=s.hit((mx-x)/scale,(my-y)/scale);
            var p=s.plate();
            var plane=new Matrix4f(g.pose().last().pose()).translate(x,y,30).scale(scale,scale,1);
            g.enableScissor((int)(x+p.x()*scale),(int)(y+p.y()*scale),
                    (int)ceil(x+(p.x()+p.w())*scale),(int)ceil(y+(p.y()+p.h())*scale));
            try {
                if (!s.cipher) {
                    g.pose().pushPose();
                    try {
                        g.pose().translate(x,y,0);
                        g.pose().scale(scale,scale,1);
                        // The panorama wraps horizontally. Split the blit at the anti-meridian.
                        float left=p.left();
                        if (left<0) left+=4096;
                        int first=min(p.span(),round(4096-left));
                        int w=round(p.w()*(float)first/p.span());
                        if (w>0) g.blit(SKY,p.x(),p.y(),w,p.h(),left,p.top(),first,p.height(),4096,2048);
                        if (w<p.w()) g.blit(SKY,p.x()+w,p.y(),p.w()-w,p.h(),0,p.top(),p.span()-first,p.height(),4096,2048);
                        g.flush();
                    } finally { g.pose().popPose(); }
                    ClientHubBoard.panel(plane,image);
                }
            } finally { g.disableScissor(); }
            ClientHubBoard.panel(plane,art);
        }
    }
}
