package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubProtocol;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientHubLogin {
    private static final AtomicReference<ServerData> EXPECTED = new AtomicReference<>();
    private static final Map<Connection, Boolean> TRAVEL = Collections.synchronizedMap(new WeakHashMap<>());

    private ClientHubLogin() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(HubProtocol::registerMarker);
    }

    static void expect(ServerData target) {
        EXPECTED.set(target);
    }

    public static void attach(Connection connection, ServerData target) {
        if (target != null && EXPECTED.compareAndSet(target, null)) {
            // Forge can construct the login listener before Netty has attached a channel.
            TRAVEL.put(connection, true);
        }
    }

    public static boolean fromTravel(Connection connection) {
        return Boolean.TRUE.equals(TRAVEL.remove(connection));
    }
}
