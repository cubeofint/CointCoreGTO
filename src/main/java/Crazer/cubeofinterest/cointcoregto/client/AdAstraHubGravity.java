package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import earth.terrarium.adastra.api.events.AdAstraEvents.GravityTickEvent;
import earth.terrarium.adastra.api.events.AdAstraEvents.ZeroGravityTickEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AdAstraHubGravity {
    private AdAstraHubGravity() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        if (ModList.get().isLoaded("ad_astra")) {
            event.enqueueWork(() -> {
                GravityTickEvent.register((level, entity, travel, pos) -> useAdAstraGravity(entity));
                ZeroGravityTickEvent.register((level, entity, travel, pos) -> useAdAstraGravity(entity));
            });
        }
    }

    private static boolean useAdAstraGravity(LivingEntity entity) {
        // The lightweight hub does not send Ad Astra planet data. Use vanilla movement for its local player.
        return !(entity instanceof LocalPlayer player && HubNetwork.isLobby(player.connection.getConnection()));
    }
}
