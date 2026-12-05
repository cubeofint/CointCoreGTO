package Crazer.cubeofinterest.cointcoregto.cosmetic;

import net.minecraftforge.fml.ModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.function.Function;

final class TabDonorPrefix {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:TAB");
    private static final String API_PACKAGE = "me.neznamy.tab.api.";
    private static final String PLACEHOLDER = "%cointcoregto-donor-prefix%";

    private TabDonorPrefix() {}

    static void register() {
        if (!ModList.get().isLoaded("tab")) {
            return;
        }

        try {
            Class<?> tabApi = Class.forName(API_PACKAGE + "TabAPI");
            Object api = tabApi.getMethod("getInstance").invoke(null);
            Method getManager = tabApi.getMethod("getPlaceholderManager");
            Method register = getManager.getReturnType().getMethod("registerPlayerPlaceholder", String.class, int.class, Function.class);
            Method getPlayerId = Class.forName(API_PACKAGE + "TabPlayer").getMethod("getUniqueId");
            Function<Object, String> prefix = player -> formatPrefix(player, getPlayerId);
            Runnable load = () -> {
                try {
                    register.invoke(getManager.invoke(api), PLACEHOLDER, 1000, prefix);
                    LOGGER.info("Registered {} in TAB", PLACEHOLDER);
                } catch (ReflectiveOperationException error) {
                    LOGGER.warn("Could not register the GTO donor prefix in TAB", error);
                }
            };

            // TAB creates a new placeholder manager on each reload.
            Class<?> loadEvent = Class.forName(API_PACKAGE + "event.plugin.TabLoadEvent");
            Class<?> handler = Class.forName(API_PACKAGE + "event.EventHandler");
            Object listener = Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[]{handler}, (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "handle" -> {
                        load.run();
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "GTO donor prefix loader";
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            });
            Method getEventBus = tabApi.getMethod("getEventBus");
            getEventBus.getReturnType().getMethod("register", Class.class, handler)
                    .invoke(getEventBus.invoke(api), loadEvent, listener);
            load.run();
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Could not connect CointCoreGTO to the TAB API", error);
        }
    }

    private static String formatPrefix(Object player, Method getPlayerId) {
        try {
            String prefix = Cosmetics.donorPrefix((UUID) getPlayerId.invoke(player)).stripTrailing();
            return prefix.isEmpty() ? "" : prefix.replace('§', '&') + "&r ";
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not read the TAB player's UUID", error);
        }
    }
}
