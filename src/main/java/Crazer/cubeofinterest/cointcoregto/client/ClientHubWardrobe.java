package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubNetwork;
import Crazer.cubeofinterest.cointcoregto.HubWardrobeNetwork;
import Crazer.cubeofinterest.cointcoregto.HubWardrobeNetwork.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;

import java.util.List;

public final class ClientHubWardrobe {
    private static Screen menuOrigin;
    private static Connection openRequest;

    private ClientHubWardrobe() {}

    public static boolean open() {
        return send(Action.OPEN, "", "", false);
    }

    public static boolean refresh() {
        return send(Action.REFRESH, "", "", false);
    }

    public static boolean wear(Object packet) {
        if (!HubNetwork.isLobby(ClientHub.connection())) return false;
        try {
            Class<?> type = packet.getClass();
            return send(Action.WEAR, (String) type.getMethod("itemId").invoke(packet),
                    (String) type.getMethod("variant").invoke(packet), false);
        } catch (ReflectiveOperationException | LinkageError failure) {
            unavailable(failure);
            return true;
        }
    }

    public static boolean unequip(Object category) {
        if (!HubNetwork.isLobby(ClientHub.connection())) return false;
        try {
            String slot = category == null ? "" : (String) category.getClass().getMethod("id").invoke(category);
            return send(Action.UNEQUIP, slot, "", false);
        } catch (ReflectiveOperationException | LinkageError failure) {
            unavailable(failure);
            return true;
        }
    }

    public static boolean trail(String item, boolean enabled) {
        return send(Action.TRAIL, item, "", enabled);
    }

    private static boolean send(Action action, String id, String variant, boolean enabled) {
        Connection connection = ClientHub.connection();
        if (!HubNetwork.isLobby(connection)) return false;
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (ClientHub.connection() != connection) return;
            if (!HubWardrobeNetwork.supports(connection)) {
                if (action == Action.OPEN) notice("Гардероб на этом хабе пока недоступен.");
                return;
            }
            if (action == Action.OPEN) {
                menuOrigin = client.screen;
                openRequest = connection;
            }
            HubWardrobeNetwork.request(action, id, variant == null ? "" : variant, enabled);
        });
        return true;
    }

    public static void receive(Connection connection, HubWardrobeNetwork.Reply reply) {
        Minecraft client = Minecraft.getInstance();
        if (ClientHub.connection() != connection || !HubNetwork.isLobby(connection)) return;
        if (reply.open()) {
            boolean stillRequested = openRequest == connection && client.screen == menuOrigin;
            openRequest = null;
            menuOrigin = null;
            if (!stillRequested) return;
        }
        if (!reply.message().isEmpty()) {
            notice(reply.message());
            return;
        }
        try {
            Class.forName("com.coint.cosmetics.client.ClientMenuData").getMethod("set", List.class, List.class)
                    .invoke(null, reply.medals(), reply.usable());
            if (reply.open() && !Boolean.TRUE.equals(Class.forName("com.coint.cosmetics.client.mui.CosmeticMui")
                    .getMethod("open", boolean.class).invoke(null, false))) {
                notice("Интерфейс косметики сейчас недоступен.");
            }
        } catch (ReflectiveOperationException | LinkageError failure) {
            unavailable(failure);
        }
    }

    private static void unavailable(Throwable failure) {
        LogManager.getLogger("CointCoreGTO:Hub").warn("Could not open or update the Coint_UI wardrobe", failure);
        Minecraft.getInstance().execute(() -> notice("Интерфейс косметики сейчас недоступен."));
    }

    private static void notice(String message) {
        SystemToast.addOrUpdate(Minecraft.getInstance().getToasts(), SystemToast.SystemToastIds.PERIODIC_NOTIFICATION,
                Component.literal("Косметика"), Component.literal(message));
    }
}
