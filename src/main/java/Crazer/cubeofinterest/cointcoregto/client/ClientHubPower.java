package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubRailCabin;
import Crazer.cubeofinterest.cointcoregto.HubMonorail;
import Crazer.cubeofinterest.cointcoregto.HubOrbitPower;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubCircuits.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubPower {
    private static ClientHubCircuits clock = new ClientHubCircuits();
    private static Frame current = Frame.OFF;
    private static float light = 1;
    private static long soundAt, reportAt;
    private static int oldSector = -1;
    private static boolean demo;

    private ClientHubPower() {}

    public static void receive(Connection sender, HubOrbitPower state) {
        if (sender != null && sender == ClientHub.connection() && sender.isConnected())
            clock.receive(state, Util.getMillis());
    }

    static Frame frame() { return current; }
    static boolean previewing() { return demo; }

    static boolean canBoard() {
        if (!HubStationSystems.rail(current.circuits())) return false;
        long now = Util.getMillis();
        var local = Minecraft.getInstance().getSingleplayerServer();
        return local != null ? !local.isPublished() && clock.previewing(now) && now >= clock.railFrom()
                : HubStationSystems.rail(liveFrame(now).circuits());
    }

    static Frame liveFrame(long now) {
        var frame = clock.liveAt(now);
        return HubOrbitLift.station(Minecraft.getInstance().level) ? frame.onStation() : frame;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clock = new ClientHubCircuits();
        current = Frame.OFF;
        reset();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && HubOrbitLift.station(level)) {
            clock = new ClientHubCircuits();
            current = Frame.OFF;
            reset();
        }
    }

    private static void reset() {
        HubRailCabin.clientPower(false,0);
        var local = Minecraft.getInstance().getSingleplayerServer();
        if (local != null) HubMonorail.preview(local,0,0);
        ClientHubPowerLights.clear();
        light = 1;
        oldSector = -1;
        soundAt = reportAt = 0;
        demo = false;
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stationpower")
                .executes(ctx -> command(-2))
                .then(Commands.literal("demo").executes(ctx -> command(10)))
                .then(Commands.literal("launch").executes(ctx -> command(11)))
                .then(Commands.literal("live").executes(ctx -> command(-1)))
                .then(Commands.argument("circuits", IntegerArgumentType.integer(0,9))
                        .executes(ctx -> command(IntegerArgumentType.getInteger(ctx,"circuits")))));
    }

    private static int command(int mode) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        if (!HubOrbitLift.station(mc.level)) {
            mc.player.displayClientMessage(Component.literal("Просмотр энергосистемы доступен на станции «Горизонт»."),false);
            return 0;
        }
        long now = Util.getMillis();
        if (mode != -2) {
            clock.preview(mode,now);
            var local = mc.getSingleplayerServer();
            if (local != null) HubMonorail.preview(local,clock.railFrom(),now+TIMEOUT);
            ClientHubDeckLight.cancel();
        }
        var state = clock.at(now).onStation();
        String status = state.circuits()+"/9 · "+HubStationSystems.system(state.circuits());
        String note = clock.previewing(now) ? "Локальный просмотр · "+status+" · /stationpower live" : "Горизонт · "+status;
        mc.player.displayClientMessage(Component.literal(note), false);
        return 1;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long now = Util.getMillis();
        Frame last = current;
        current = clock.at(now);
        var mc = Minecraft.getInstance();
        if (!HubOrbitLift.station(mc.level) || mc.player == null) return;
        current = current.onStation();
        HubRailCabin.clientPower(HubStationSystems.rail(current.circuits()),mc.level.getGameTime());
        boolean preview = clock.previewing(now);
        boolean sourceChanged = demo != preview;
        if (sourceChanged) {
            ClientHubDeckLight.cancel();
            last = Frame.OFF;
        }
        demo = preview;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        int zone = sector((int)Math.round(eye.x-.5),(int)Math.round(eye.z-.5));
        float radius = waveDistance(eye.x-.5,eye.z-.5);
        float watts = current.power(zone,radius);
        light += (watts-light) * .26f;
        boolean switching = current.launch() < 0 && last.active() && current.circuits()>last.circuits();
        boolean flash = last.launch()<HubOrbitPower.FLASH && current.launch()>=HubOrbitPower.FLASH
                && current.launch()<HubOrbitPower.FLASH+8000;
        if (flash) {
            ClientHubDeckLight.ignition(mc.level,current.launch()-HubOrbitPower.FLASH);
            if (current.launch()<HubOrbitPower.FLASH+350)
                sound(mc.level,eye,SoundEvents.BEACON_ACTIVATE,.6f,.68f);
        } else if (switching) {
            message("В сети · "+HubStationSystems.system(current.circuits())+" · "+current.circuits()+"/9");
            sound(mc.level,eye,SoundEvents.BEACON_POWER_SELECT,.34f,1.12f);
        } else if (current.launch()>=9600 && current.launch()<10000 && last.launch()<9600) {
            sound(mc.level,eye,SoundEvents.BEACON_DEACTIVATE,.46f,.65f);
        } else if (oldSector != zone && current.launch()<0 && now>=reportAt && mc.screen==null && !mc.player.isSpectator()) {
            message(NAMES[zone]+" · "+(HubStationSystems.lightsAt(zone,radius)<=current.circuits()?"В сети":
                    current.circuits()==0?HubStationSystems.system(0):"Резервное питание"));
            reportAt = now + 2500;
        }
        oldSector = zone;
        if (current.steady()) {
            if (!last.steady() || sourceChanged) ClientHubPowerLights.clear();
            return;
        }
        ClientHubPowerLights.tick(mc.level,eye,current);
        if (watts<.2f && current.launch()<0 && now>=soundAt) {
            soundAt = now + 5800;
            sound(mc.level,eye,SoundEvents.BEACON_AMBIENT,.17f,.52f);
        }
    }

    private static void sound(ClientLevel level, Vec3 pos, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(pos.x, pos.y, pos.z, sound, SoundSource.BLOCKS, volume, pitch, false);
    }

    private static void message(String text) {
        Minecraft.getInstance().player.displayClientMessage(Component.literal("Горизонт · "+text),true);
    }

    // Only the station dimension uses this lightmap. Preserve the bright end for signs and route markers.
    static void adjust(int blockLight, Vector3f color) {
        if (current.steady()) return;
        float reserve = (1-light)*(1-.32f*blockLight/15);
        float dim = 1-.46f*current.blackout();
        color.mul((1-.53f*reserve)*dim,(1-.62f*reserve)*dim,(1-.47f*reserve)*dim);
    }
}
