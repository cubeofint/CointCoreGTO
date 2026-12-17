package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import org.joml.Matrix4f;

import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubEchoClock.*;

/** Visual and ambient channel only. Nothing here enters the dispatch or resonance ledgers. */
final class ClientHubEcho {
    private static Window preview,window;
    private static ClientLevel level;
    private static long sounded=Long.MIN_VALUE, muteUntil;
    private static ClientHubSilhouette wreck,ship;
    private static BufferBuilder sky;

    static void clear() {
        window=null; preview=null; level=null; sounded=Long.MIN_VALUE; muteUntil=0;
    }

    static void commands(RegisterClientCommandsEvent e) {
        var root=Commands.literal("stationecho");
        for (var event:Event.values())
            root.then(Commands.literal(event.name().toLowerCase(Locale.ROOT)).executes(ctx->demo(event)));
        root.then(Commands.literal("off").executes(ctx->demo(null)));
        e.getDispatcher().register(root);
    }

    private static int demo(Event event) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return 0;
        if (!ClientHubArrival.local()) {
            mc.player.displayClientMessage(Component.literal("Просмотр аномалий доступен только в закрытом одиночном мире."),false);
            return 0;
        }
        if (event!=null && (event==Event.UMBRA ? mc.level.dimension()!=UmbraTransit.UMBRA :
                !HubOrbitLift.station(mc.level))) {
            mc.player.displayClientMessage(Component.literal(event==Event.UMBRA?
                    "Для проверки сигнала перейдите в Умбру.":"Для просмотра вернитесь на «Горизонт»."),false);
            return 0;
        }
        clear();
        level=mc.level;
        if (event!=null) {
            preview=new Window(event,mc.level.getGameTime()+20);
            String hint=switch(event) {
                case DRONE -> "Зал прибытия · дрон слева от прохода";
                case BOARD -> "Зал прибытия · верхнее табло";
                case SHIP,STATION -> "Посмотрите на север, над реактором";
                case UMBRA -> "Слушайте сигнал вне добычи";
            };
            mc.player.displayClientMessage(Component.literal(hint),true);
        }
        return 1;
    }

    static void tick(Minecraft mc) {
        if (mc.level==null || mc.player==null) return;
        if (level!=mc.level) { clear(); level=mc.level; }
        boolean umbra=level.dimension()==UmbraTransit.UMBRA;
        if (!umbra && !HubOrbitLift.station(level) || ClientHubArrival.ignition()
                || mc.screen instanceof ClientHubArrival) { window=null; return; }
        long tick=level.getGameTime();
        if (preview!=null && (!ClientHubArrival.local() || tick-preview.start()>=preview.event().duration)) preview=null;
        window=preview==null?at(tick,ClientHubArrival.stage(),umbra):preview.active(tick)?preview:null;
        if (umbra && ClientHubRhythm.current()!=null) muteUntil=tick+40;
        if (window==null || mc.isPaused() || sounded==tick || mc.screen!=null) return;
        int age=(int)(tick-window.start());
        // Once mining interrupts the motif, don't play a misleading tail between beats.
        if (umbra && tick<muteUntil) { muteUntil=window.start()+Event.UMBRA.duration; return; }
        if (window.event()!=Event.UMBRA && window.event()!=Event.DRONE) return;
        if (window.event()==Event.DRONE && (age<30 || age>=110)) return;
        int note=note(umbra?age:age-30);
        if (note==0) return;
        sounded=tick;
        var pos=mc.player.getEyePosition();
        double x=umbra?pos.x:-4.1,y=umbra?pos.y-2:114.6,z=umbra?pos.z:132;
        if (!umbra && pos.distanceToSqr(x,y,z)>18*18) return;
        float volume=umbra && ClientHubMusic.audible()?.13f:.3f;
        level.playLocalSound(x,y,z,note==2?SoundEvents.AMETHYST_BLOCK_CHIME:SoundEvents.NOTE_BLOCK_HAT.get(),
                SoundSource.AMBIENT,volume,note==2?.59f:.79f,false);
    }

    static float age(Event event,float partial) {
        if (window==null || level==null || window.event()!=event || !window.active(level.getGameTime())) return -1;
        return window.age(level.getGameTime(),partial);
    }

    static void sky(ClientLevel world,Matrix4f camera,Matrix4f projection,float partial) {
        if (level!=world || window==null || !HubOrbitLift.station(world)) return;
        boolean vessel=window.event()==Event.SHIP;
        if (!vessel && window.event()!=Event.STATION) return;
        int duration=window.event().duration;
        float tick=age(window.event(),partial);
        float strength=fade(tick,duration);
        if (strength<=0) return;
        float f=tick/duration;
        if (vessel && ship==null) ship=new ClientHubSilhouette(ClientHubSilhouette.Shape.SEAM);
        if (!vessel && wreck==null) wreck=new ClientHubSilhouette(ClientHubSilhouette.Shape.ECHO);
        if (sky==null) sky=new BufferBuilder(262144);
        var transform=new Matrix4f(camera).rotateY(vessel?.48f-.96f*f:.065f-f*.09f)
                .rotateX(vessel?.48f+.12f*f:.51f).translate(0,0,-12).rotateZ(vessel?-.2f:.22f)
                .scale(vessel?.021f:.029f,vessel?-.021f:-.029f,1);
        if (!projection.mul(transform,new Matrix4f()).testAab(-155,-95,-.1f,155,95,.1f)) return;
        var shader=RenderSystem.getShader();
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            sky.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            (vessel?ship:wreck).draw((x,y,a,b,c,d,u,v,color)->{
                sky.vertex(transform,x,y,0).color(color).endVertex();
                sky.vertex(transform,a,b,0).color(color).endVertex();
                sky.vertex(transform,c,d,0).color(color).endVertex();
                sky.vertex(transform,u,v,0).color(color).endVertex();
            },0,0,100,650,vessel?.24:.2*f,vessel?.32:.44,0,
                    strength*(vessel?.77f:.52f),true,tick*.05);
            BufferUploader.drawWithShader(sky.end());
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.setShader(()->shader);
        }
    }
}
