package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** One cancellable fallback between two vanilla ConnectScreens. Never restarts a PLAY session. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientHubRetry extends Screen {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:Hub");
    private final Screen parent;
    private final ServerData relay;
    private final long startAt = Util.getMillis() + 1500;

    private ClientHubRetry(Screen parent, ServerData relay) {
        super(Component.literal("Основной маршрут недоступен"));
        this.parent = parent;
        this.relay = relay;
    }

    enum Failure {
        CONNECT, TIMEOUT, EOF, SOCKET, SERVER_REFUSAL, MOD_MISMATCH, OTHER;

        static Failure of(ClientHubLogin.Attempt attempt) {
            Connection link = attempt.connection.get();
            if (attempt.declined) return SERVER_REFUSAL;
            // DNS or TCP failed before the login listener was created.
            if (link == null) return CONNECT;
            if (!(link.getPacketListener() instanceof ClientHandshakePacketListenerImpl)) return OTHER;
            if (link.channel() != null && NetworkHooks.getModMismatchData(link) != null) return MOD_MISMATCH;
            return reason(link.getDisconnectedReason());
        }

        static Failure reason(Component reason) {
            if (reason == null) return EOF;
            if (!(reason.getContents() instanceof TranslatableContents text)) return OTHER;
            return switch (text.getKey()) {
                case "disconnect.timeout" -> TIMEOUT;
                case "disconnect.endOfStream" -> EOF;
                case "disconnect.genericReason" -> {
                    if (text.getArgs().length != 1 || !(text.getArgs()[0] instanceof String detail)) yield OTHER;
                    // Vanilla Connection.exceptionCaught embeds the Java exception in a literal argument.
                    yield detail.startsWith("Internal Exception: java.net.SocketException:")
                            || detail.startsWith("Internal Exception: java.net.SocketTimeoutException:")
                            || detail.startsWith("Internal Exception: java.io.IOException:")
                            || detail.startsWith("Internal Exception: java.nio.channels.ClosedChannelException")
                            ? SOCKET : OTHER;
                }
                default -> OTHER;
            };
        }

        String retryAddress(String target) {
            return switch (this) {
                case CONNECT, TIMEOUT, EOF, SOCKET -> ClientHubLogin.mirrorFor(target);
                default -> "";
            };
        }
    }

    // Before Coint_UI wraps vanilla disconnect screens. Leave Forge's mismatch screen alone.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void opening(ScreenEvent.Opening event) {
        var attempt = ClientHubLogin.current(event.getCurrentScreen());
        if (attempt == null || event.getNewScreen() == null
                || event.getNewScreen().getClass() != DisconnectedScreen.class) return;
        Failure failure = Failure.of(attempt);
        String address = failure.retryAddress(attempt.target.ip);
        LOGGER.warn("GTO login failed route={} reason={} retry={}",
                ClientHubLogin.route(attempt.target.ip), failure, address.isEmpty() ? "none" : "mirror");
        if (!address.isEmpty()) {
            event.setNewScreen(new ClientHubRetry(attempt.parent, new ServerData(attempt.target.name, address, false)));
        }
    }

    @SubscribeEvent
    public static void closing(ScreenEvent.Closing event) {
        ClientHubLogin.closed(event.getScreen());
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(width / 2 - 80, height / 2 + 22, 160, 20).build());
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void tick() {
        if (minecraft.screen == this && minecraft.level == null && Util.getMillis() >= startAt)
            ClientHubLogin.connect(parent, relay);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 18, 0xffe6eefb);
        graphics.drawCenteredString(font, "Подключаемся через зеркало…", width / 2, height / 2, 0xff59deff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
