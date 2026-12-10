package Crazer.cubeofinterest.cointcoregto.worldtravel.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.CointCoreGTOKeyMappings;
import Crazer.cubeofinterest.cointcoregto.client.ClientHub;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Entry;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.List;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WorldTravelClient {
    private static KeyMapping worldMap;
    // Keep the existing ID so custom key bindings in options.txt still load.
    private static final KeyMapping OPEN = new KeyMapping("Открыть меню путешествий", new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive() && WorldTravelNetwork.supports(connection())
                    && (!sharesDefaultMapKey() || !Screen.hasShiftDown());
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return KeyConflictContext.IN_GAME.conflicts(other);
        }
    }, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, CointCoreGTOKeyMappings.CATEGORY_CUBECHAT);

    private WorldTravelClient() {}

    @Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerKey(RegisterKeyMappingsEvent event) {
            event.register(OPEN);
        }
    }

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        if (worldMap != null) return;
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (!"gui.xaero_open_map".equals(mapping.getName())) continue;
            worldMap = mapping;
            // Share the stock key only on servers with this menu. Custom bindings keep their own behavior.
            mapping.setKeyConflictContext(new DefaultMapContext(mapping.getKeyConflictContext()));
            break;
        }
    }

    private record DefaultMapContext(IKeyConflictContext original) implements IKeyConflictContext {
        @Override
        public boolean isActive() {
            return original.isActive() && (!sharesDefaultMapKey() || !WorldTravelNetwork.supports(connection())
                    || Screen.hasShiftDown() || Minecraft.getInstance().screen != null);
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return original.conflicts(other);
        }
    }

    private static boolean sharesDefaultMapKey() {
        return worldMap != null && OPEN.isDefault() && worldMap.isDefault() && OPEN.getKey().equals(worldMap.getKey());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !OPEN.consumeClick()) return;
        while (OPEN.consumeClick()) {
            // Coalesce clicks received between two client ticks.
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && client.screen == null && WorldTravelNetwork.supports(connection())) {
            if (ClientHub.onLobby()) ClientHub.request();
            else WorldTravelNetwork.requestOpen();
        }
    }

    static Connection connection() {
        var listener = Minecraft.getInstance().getConnection();
        return listener == null ? null : listener.getConnection();
    }

    public static void receive(Connection connection, List<Entry> entries) {
        Minecraft client = Minecraft.getInstance();
        if (connection() != connection || !connection.isConnected() || client.player == null) return;
        if (client.screen == null || client.screen instanceof WorldTravelScreen)
            client.setScreen(new WorldTravelScreen(connection, entries));
    }
}
