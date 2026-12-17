package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Set;

/** Optional Forge WorldEdit 7.2 provider. Never link its classes on a minimal server. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubWorldEdit {
    private static final Set<String> BUILD = Set.of(
            "worldedit.wand", "worldedit.wand.toggle", "worldedit.tool.selwand", "worldedit.tool.selwand.equip",
            "worldedit.selection.pos", "worldedit.selection.hpos", "worldedit.selection.size",
            "worldedit.selection.expand", "worldedit.selection.contract", "worldedit.selection.shift",
            "worldedit.selection.outset", "worldedit.selection.inset", "worldedit.selection.chunk",
            "worldedit.region.set", "worldedit.region.replace", "worldedit.region.walls", "worldedit.region.faces",
            "worldedit.region.center", "worldedit.region.line", "worldedit.region.stack", "worldedit.region.move",
            "worldedit.region.hollow", "worldedit.region.overlay", "worldedit.region.smooth",
            "worldedit.clipboard.copy", "worldedit.clipboard.cut", "worldedit.clipboard.paste",
            "worldedit.clipboard.rotate", "worldedit.clipboard.flip", "worldedit.clipboard.clear",
            "worldedit.generation.sphere", "worldedit.generation.cylinder", "worldedit.generation.pyramid",
            "worldedit.history.undo", "worldedit.history.undo.self", "worldedit.history.redo",
            "worldedit.history.redo.self", "worldedit.history.clear", "worldedit.help");

    private HubWorldEdit() {}

    static boolean allows(boolean lobby, boolean events, String permission) {
        return lobby && events && BUILD.contains(permission);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void start(ServerStartedEvent event) {
        if (!ModList.get().isLoaded("worldedit") || !HubService.isLobby(event.getServer())
                && !HubOrbitLift.station(event.getServer().overworld())) return;
        var logger = LogManager.getLogger("CointCoreGTO:Hub");
        try {
            Class<?> forge = Class.forName("com.sk89q.worldedit.forge.ForgeWorldEdit");
            Class<?> provider = Class.forName("com.sk89q.worldedit.forge.ForgePermissionsProvider");
            Object mod = forge.getField("inst").get(null);
            Object original = forge.getMethod("getPermissionsProvider").invoke(mod);
            if (original == null) throw new IllegalStateException("Missing WorldEdit provider");
            Object wrapper = Proxy.newProxyInstance(provider.getClassLoader(), new Class<?>[]{provider},
                    (proxy, method, args) -> {
                        if (method.getName().equals("hasPermission") && args[0] instanceof ServerPlayer player
                                && args[1] instanceof String permission) {
                            if (HubOrbitLift.station(player.level())) {
                                if (!HubProtection.stationBuilder(player)) return false;
                                if (!HubProtection.stationOperator(player)) return allows(true,true,permission);
                            } else if (!player.hasPermissions(2) && HubService.hasEvents(player)) {
                                return allows(HubService.isLobby(player.server), true, permission);
                            }
                        }
                        try {
                            return method.invoke(original, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
            forge.getMethod("setPermissionsProvider", provider).invoke(mod, wrapper);
            logger.info("Hub WorldEdit building permissions enabled for events");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logger.error("Could not install Hub WorldEdit building permissions", failure);
        }
    }
}
