package Crazer.cubeofinterest.cointcoregto;

import org.apache.logging.log4j.LogManager;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static Crazer.cubeofinterest.cointcoregto.HubChatRelay.Kind.*;

/** Server-thread only. The hub advertises a short-lived opt-in over the addressed inbox.
 * Neither the public chat relay nor the client roster carries monitoring data. */
final class HubChatMonitor {
    static final UUID INBOX = new UUID(0, 0);
    private static final UUID SERVICE = new UUID(0, 1);
    private final HubConfig.Settings settings;
    private final Predicate<HubChatRelay.Direct> send;
    private BooleanSupplier ready = () -> false;
    private Consumer<String> log;
    private boolean local, pm;
    private long expires, nextWarning;

    HubChatMonitor(HubConfig.Settings settings, Predicate<HubChatRelay.Direct> send) {
        this.settings = settings;
        this.send = send;
    }

    void configure(boolean local, boolean pm, BooleanSupplier ready, Consumer<String> log) {
        if (!settings.lobby()) throw new IllegalStateException("Only the hub owns the Discord log");
        this.local = local;
        this.pm = pm;
        this.ready = ready;
        this.log = log;
    }

    // Called with the five-second roster refresh, even on an empty lobby.
    void refresh() {
        if (!settings.lobby() || log == null) return;
        String flags = ready.getAsBoolean() ? (local ? "L" : "") + (pm ? "P" : "") : "";
        post(settings.defaultGame(), LOG_SETTINGS, flags);
        post(settings.expert(), LOG_SETTINGS, flags);
    }

    private void post(String destination, HubChatRelay.Kind kind, String body) {
        var copy = new HubChatRelay.Direct(UUID.randomUUID(), settings.node(), destination, SERVICE, INBOX,
                "", body, kind);
        if (send.test(copy) || kind == LOG_SETTINGS) return;
        long now = System.nanoTime();
        if (nextWarning == 0 || now - nextWarning >= 0) {
            nextWarning = now + TimeUnit.SECONDS.toNanos(30);
            LogManager.getLogger("CointCoreGTO:HubChat").warn("Chat log unavailable on {}, skipping log copies", settings.node());
        }
    }

    boolean receive(HubChatRelay.Direct letter, long now) {
        switch (letter.kind()) {
            case TEXT, DELIVERED, UNAVAILABLE -> { return false; }
        }
        if (!letter.to().equals(settings.node()) || !INBOX.equals(letter.target()) || !SERVICE.equals(letter.sender()))
            return true;
        if (letter.kind() == LOG_SETTINGS) {
            if (!settings.lobby() && settings.hub().equals(letter.from())) {
                local = letter.body().equals("L") || letter.body().equals("LP");
                pm = letter.body().equals("P") || letter.body().equals("LP");
                expires = now + TimeUnit.SECONDS.toNanos(15);
            }
        } else if (settings.lobby() && (settings.defaultGame().equals(letter.from()) || settings.expertNode(letter.from()))) {
            record(letter.kind(), letter.body());
        }
        return true;
    }

    void local(String line) {
        record(LOG_LOCAL, HubChat.label(settings, settings.node()) + line);
    }

    void message(String from, String sender, String target, String text) {
        String path = HubChat.label(settings, from);
        if (!settings.node().equals(from)) path += "→ " + HubChat.label(settings, settings.node());
        record(LOG_PM, path + "[PM] " + sender + " -> " + target + ": " + text);
    }

    private void record(HubChatRelay.Kind kind, String line) {
        if (!(kind == LOG_LOCAL && local || kind == LOG_PM && pm)) return;
        if (settings.lobby()) {
            if (ready.getAsBoolean()) log.accept(line.replaceAll("§.", "").replaceAll("[\\p{Cntrl}\\u2028\\u2029]+", " "));
        } else if (expires != 0 && System.nanoTime() - expires < 0) {
            post(settings.hub(), kind, line);
        }
    }
}
