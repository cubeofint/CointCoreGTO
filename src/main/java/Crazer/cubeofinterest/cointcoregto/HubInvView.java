package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.invview.InvViewService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Inventory data uses the addressed relay and is never published in the chat feed. */
public final class HubInvView {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:InvView");
    private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(8);
    private static final String TOO_LARGE = "too_large";
    private static final String FAILED = "failed";

    private record Request(UUID id, HubPrivateChat.Contact contact, ServerPlayer viewer,
                           AbstractContainerMenu menu, long expires) {
        boolean matches(HubChatRelay.Direct response) {
            return id.equals(response.id()) && contact.uuid().equals(response.sender())
                    && contact.node().equals(response.from());
        }

        boolean active() {
            return viewer.isAlive() && viewer.server.getPlayerList().getPlayer(viewer.getUUID()) == viewer
                    && viewer.containerMenu == menu && InvViewService.canView(viewer);
        }
    }

    private final MinecraftServer server;
    private final HubConfig.Settings settings;
    private final HubChatRelay relay;
    private final HubPrivateChat chat;
    private final Map<UUID, Request> pending = new HashMap<>();

    HubInvView(MinecraftServer server, HubConfig.Settings settings, HubChatRelay relay, HubPrivateChat chat) {
        this.server = server;
        this.settings = settings;
        this.relay = relay;
        this.chat = chat;
    }

    public static List<String> onlineNames(MinecraftServer server, UUID viewer) {
        var chat = HubChat.direct(server);
        if (chat == null) return List.of();
        return chat.current().stream().filter(contact -> !contact.uuid().equals(viewer))
                .map(HubPrivateChat.Contact::name).toList();
    }

    public static boolean openRemote(ServerPlayer viewer, String name) {
        var chat = HubChat.forServer(viewer.server);
        if (chat == null || !InvViewService.canView(viewer)) return false;
        return chat.inventoryView.request(viewer, name);
    }

    private boolean request(ServerPlayer viewer, String name) {
        HubPrivateChat.Contact contact = chat.current().stream()
                .filter(row -> row.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (contact == null) return false;
        UUID viewerId = viewer.getUUID();
        if (contact.uuid().equals(viewerId)) {
            notice(viewer, "Нельзя открыть свой инвентарь.");
            return true;
        }
        if (!HubInvViewNetwork.supports(viewer)) {
            notice(viewer, "Для межсерверного просмотра обновите CointCoreGTO на клиенте.");
            return true;
        }
        if (pending.containsKey(viewerId)) {
            notice(viewer, "Дождитесь ответа на предыдущий запрос.");
            return true;
        }
        UUID id = UUID.randomUUID();
        var letter = new HubChatRelay.Direct(id, settings.node(), contact.node(), viewerId, contact.uuid(),
                viewer.getGameProfile().getName(), "", HubChatRelay.Kind.INV_REQUEST);
        if (relay.sendDirect(letter)) {
            pending.put(viewerId, new Request(id, contact, viewer, viewer.containerMenu, System.nanoTime() + TIMEOUT));
        } else {
            notice(viewer, "Связь с сервером игрока недоступна.");
        }
        return true;
    }

    void receive(HubChatRelay.Direct message) {
        if (!settings.node().equals(message.to())) return;
        if (message.kind() == HubChatRelay.Kind.INV_REQUEST) {
            reply(message);
        } else {
            openResponse(message);
        }
    }

    private void reply(HubChatRelay.Direct request) {
        ServerPlayer target = server.getPlayerList().getPlayer(request.target());
        String payload = "";
        if (target != null && target.isAlive() && HubRoster.visible(target)) {
            try {
                byte[] snapshot = HubInvViewSnapshot.capture(target);
                payload = snapshot.length <= HubInvViewNetwork.MAX_DATA
                        ? Base64.getEncoder().encodeToString(snapshot) : TOO_LARGE;
            } catch (IOException | RuntimeException error) {
                payload = FAILED;
                LOG.warn("Could not capture inventory on {} for {}", settings.node(), request.target(), error);
            }
        }
        relay.sendDirect(new HubChatRelay.Direct(request.id(), settings.node(), request.from(), request.target(),
                request.sender(), "", payload, HubChatRelay.Kind.INV_RESULT));
    }

    private void openResponse(HubChatRelay.Direct response) {
        Request request = pending.get(response.target());
        if (request == null || !request.matches(response)) return;
        pending.remove(response.target());
        if (System.nanoTime() >= request.expires() || !request.active()) return;

        ServerPlayer viewer = request.viewer();
        String payload = response.body();
        if (payload.isBlank()) {
            notice(viewer, "Игрок больше недоступен на этом сервере.");
        } else if (TOO_LARGE.equals(payload)) {
            notice(viewer, "Инвентарь слишком большой для передачи. Откройте его на сервере игрока.");
        } else if (FAILED.equals(payload) || payload.length() > HubInvViewNetwork.MAX_ENCODED) {
            notice(viewer, "Сервер игрока не смог подготовить инвентарь.");
        } else {
            try {
                String node = settings.hub().equals(response.from()) ? "Хаб"
                        : settings.expertNode(response.from()) ? "Expert" : "Normal";
                HubInvViewNetwork.open(viewer, request.contact().name(), node, Base64.getDecoder().decode(payload));
            } catch (IllegalArgumentException invalid) {
                notice(viewer, "Получены некорректные данные инвентаря.");
            }
        }
    }

    static void expire(MinecraftServer server) {
        var chat = HubChat.forServer(server);
        if (chat == null || chat.inventoryView.pending.isEmpty()) return;
        long now = System.nanoTime();
        chat.inventoryView.pending.values().removeIf(request -> {
            if (!request.active()) return true;
            if (now < request.expires()) return false;
            notice(request.viewer(), "Сервер игрока не ответил на запрос инвентаря.");
            return true;
        });
    }

    private static void notice(ServerPlayer viewer, String text) {
        viewer.sendSystemMessage(Component.literal("§3[COINT] §c" + text));
    }
}
