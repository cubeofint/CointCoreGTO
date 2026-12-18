package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorAdmin;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.util.HashSet;
import java.util.Objects;

@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class PaletteClient {
    private static PaletteBook last = PaletteBook.EMPTY;

    static void receive(Connection connection, PaletteNetwork.Sync sync) {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.getConnection().getConnection() != connection || !connection.isConnected())
            return;
        try {
            var next = PaletteBook.decode(sync.book());
            update(next);
            ClientHubReactorAdmin.materialServer(connection);
            if (!sync.open().isEmpty()) {
                mc.setScreen(new PaletteEditorScreen(PaletteCatalog.view(next.revision(), sync.open(), sync.message())));
            }
        } catch (RuntimeException bad) {
            LogManager.getLogger("CointCoreGTO:Palette").error("Cannot display server palette", bad);
        }
    }

    private static void update(PaletteBook next) {
        if (last.equals(next)) return;
        var ids = new HashSet<>(last.machines().keySet());
        ids.addAll(next.machines().keySet());
        ids.removeIf(id -> Objects.equals(last.machines().get(id), next.machines().get(id)));
        // Integrated server and renderer share the same patterns. Only the server writes them in singleplayer.
        if (!Minecraft.getInstance().hasSingleplayerServer()) ProjectMaterial.publish(PaletteCatalog.validate(next));
        last = next;
        if (ids.removeIf(id -> id.startsWith("project_zenith_"))) ids.add(PaletteCatalog.ZENITH);
        if (ids.contains(PaletteCatalog.ZENITH)) ZenithProjection.refreshMaterials();
        PaletteClientCache.refresh(ids);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientHubReactorAdmin.materialServer(null);
        if (!Minecraft.getInstance().hasSingleplayerServer()) update(PaletteBook.EMPTY);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void integratedStopped(ServerStoppedEvent event) {
        // Recreate default EMI pages only after the integrated server has released its overrides.
        Minecraft.getInstance().execute(() -> update(PaletteBook.EMPTY));
    }
}
