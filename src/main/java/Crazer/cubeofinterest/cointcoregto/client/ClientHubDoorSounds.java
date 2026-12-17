package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.HubRailLine.*;

/** Local sounds for the shuttle airlock and the eight synchronized monorail cars. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubDoorSounds {
    static final SoundEvent SEAL=cue("close"), RELEASE=cue("open");
    // The sample's latch lands at 1.10 s. Match the rail's shorter 18-tick travel.
    private static final float RAIL_PITCH=1.10f*20/(DWELL-CLOSE);
    private static long sounded=Long.MIN_VALUE;

    private static SoundEvent cue(String action) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.tryParse("cointcoregto:horizon_door_"+action));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || !HubOrbitLift.station(mc.level)) {
            sounded=Long.MIN_VALUE;
            return;
        }
        if (mc.isPaused() || !HubStationSystems.rail(ClientHubPower.frame().circuits())) return;
        long now=mc.level.getGameTime();
        int phase=Math.floorMod(now,PERIOD);
        // Allow one tick of clock correction. Never replay a closing sound for the same departure.
        if (phase<CLOSE || phase>CLOSE+1 || sounded==now-phase) return;
        sounded=now-phase;
        if (mc.screen instanceof ClientHubArrival) return;
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        double angle=Math.round(Math.atan2(eye.x-.5,eye.z-.5)/STEP)*STEP;
        double x=x(angle), y=FLOOR+1.6, z=z(angle);
        if (eye.distanceToSqr(x,y,z)<16*16)
            mc.level.playLocalSound(x,y,z,SEAL,SoundSource.BLOCKS,.52f,RAIL_PITCH,false);
    }
}
