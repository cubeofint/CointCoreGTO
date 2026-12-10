package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubCosmeticLook;
import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import net.minecraft.network.Connection;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.apache.logging.log4j.LogManager;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ClientHubCosmetics {
    private static Bindings bindings;
    private static boolean unavailable;

    private ClientHubCosmetics() {}

    public static void receive(Connection connection, UUID player, String encoded) {
        if (unavailable || ClientHub.connection() != connection || !HubNetwork.isLobby(connection)
                || !ModList.get().isLoaded("coint_ui")) return;
        try {
            if (bindings == null) {
                Class<?> category = Class.forName("com.coint.cosmetics.api.CosmeticCategory");
                Class<?> cache = Class.forName("com.coint.cosmetics.client.ClientCosmeticCache");
                bindings = new Bindings(category.getMethod("byId", String.class), cache.getMethod("set", UUID.class, Map.class));
            }
            var worn = HubCosmeticLook.decode(encoded);
            Map<Object, ItemStack> items = new HashMap<>();
            for (String slot : worn.getAllKeys()) {
                Object category = bindings.category().invoke(null, slot);
                if (category == null) continue;
                ItemStack stack = ItemStack.of(worn.getCompound(slot));
                if (!stack.isEmpty()) items.put(category, stack);
            }
            bindings.update().invoke(null, player, items);
        } catch (ReflectiveOperationException | LinkageError failure) {
            unavailable = true;
            LogManager.getLogger("CointCoreGTO:Hub").warn("Could not connect hub cosmetics to Coint_UI", failure);
        }
    }

    private record Bindings(Method category, Method update) {}
}
