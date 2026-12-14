package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.*;

final class HubReactorGridService {
    private final HubReactor owner;
    private final HubReactorGridStore store;
    private Snapshot snapshot;
    private HubReactorPlan checked;
    private boolean built;
    private boolean reading;
    private long nextRead, lastRead = -1000;
    private UUID announcedRun;
    private long announcedRound;
    private Phase announcedPhase;
    volatile Bonus bonus;
    volatile HubReactorRules activeRules=HubReactorRules.defaults(false);

    HubReactorGridService(HubReactor owner, HubReactorGridStore store) {
        this.owner = owner;
        this.store = store;
    }

    private boolean eligible() {
        var p = owner.progress();
        if (p != checked) {
            checked = p;
            built = p != null && p.reactorBuilt();
        }
        return p != null && built && !p.launching();
    }

    private boolean current() {
        return snapshot != null && owner.fresh() && eligible() && snapshot.run().equals(owner.progress().run)
                && owner.clock() - lastRead <= 300;
    }

    Panel panel(UUID viewer) {
        return current() ? snapshot.panel(viewer, System.nanoTime()) : null;
    }

    void tick() {
        if (!eligible() || snapshot != null && !snapshot.run().equals(owner.progress().run)) {
            snapshot = null;
            nextRead = 0;
        }
        long tick = owner.clock();
        long now = System.nanoTime();
        if (eligible() && owner.fresh() && !reading && tick >= nextRead) {
            var p = owner.progress();
            reading = true;
            owner.async(() -> store.sync(p,owner.settings.lobby(),null), result -> {
                reading = false;
                accept(result.state());
            }, () -> {
                reading = false;
                lastRead = -1000;
                nextRead = owner.clock() + 100;
            });
        }
        Bonus previous = bonus;
        Bonus active = !owner.settings.lobby() && current() ? snapshot.active(now) : null;
        if (active!=null) activeRules=snapshot.rules();
        if (active != previous) bonus = active;
        // Prediction of block breaking needs the same expiry on the client, including late arrivals.
        boolean miningChanged = (previous == Bonus.MINING) != (active == Bonus.MINING);
        if (miningChanged || active == Bonus.MINING && tick % 100 == 0) {
            for (var player : owner.server.getPlayerList().getPlayers()) syncMining(player);
        }
    }

    void syncMining(ServerPlayer player) {
        int left = bonus == Bonus.MINING && current() ? snapshot.left(System.nanoTime()) : 0;
        HubReactorGridNetwork.mining(player, Math.min(15000,left),activeRules.percent(Bonus.MINING));
    }

    void vote(ServerPlayer player, long round, Bonus choice, Consumer<Boolean> complete) {
        var p = owner.progress();
        if (!current() || snapshot.round() != round || snapshot.phase() != Phase.VOTE
                || snapshot.left(System.nanoTime()) == 0) {
            complete.accept(false);
            return;
        }
        var vote = new HubReactorGridStore.Ballot(round,player.getUUID(),choice);
        owner.async(() -> store.sync(p,owner.settings.lobby(),vote), result -> {
            accept(result.state());
            complete.accept(result.accepted());
        }, () -> complete.accept(false));
    }

    private void accept(Snapshot next) {
        if (next == null || !eligible() || !next.run().equals(owner.progress().run)) {
            snapshot = null;
            nextRead = owner.clock() + 30;
            return;
        }
        snapshot = next;
        lastRead = owner.clock();
        int remaining = next.left(System.nanoTime());
        nextRead = lastRead + Math.max(1, Math.min((remaining + 49) / 50, next.phase() == Phase.VOTE ? 60 : 160));
        if (remaining == 0 || next.run().equals(announcedRun) && next.round() == announcedRound && next.phase() == announcedPhase)
            return;
        boolean initial = announcedRun == null;
        announcedRun = next.run();
        announcedRound = next.round();
        announcedPhase = next.phase();
        if (initial && next.phase() != Phase.VOTE) return;
        String note = switch (next.phase()) {
            case VOTE -> "Выберите один общий бонус для Normal и Expert. Осталось " + timer(remaining);
            case ACTIVE -> {
                var winner = next.active(System.nanoTime());
                yield winner == null ? "" : winner.description + " " + next.rules().amount(winner) + " на Normal и Expert · " + timer(remaining);
            }
            case CHARGE -> "Бонус завершён. Реактор накапливает заряд.";
            case SKIPPED -> "Голосов нет. Заряд сохранён до следующего голосования.";
        };
        if (note.isEmpty()) return;
        var link = Component.literal("  [Энергосистема]").withStyle(s -> s.withColor(ChatFormatting.GOLD)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/project energy")));
        owner.server.getPlayerList().broadcastSystemMessage(Component.literal("Реактор · " + note)
                .withStyle(ChatFormatting.AQUA).append(link),false);
    }

    String status() {
        if (!eligible()) return "Энергосистема откроется после запуска реактора.";
        if (!current()) return "Энергосистема · Ожидаем данные хаба.";
        var s = snapshot;
        var winner = s.counts().winner(s.round());
        String state = switch (s.phase()) {
            case VOTE -> "Голосование";
            case ACTIVE -> winner.title + " " + s.rules().amount(winner);
            case CHARGE -> "Зарядка";
            case SKIPPED -> "Без голосов";
        };
        var v = s.counts();
        return "Энергосистема · " + state + " · " + timer(s.left(System.nanoTime()))
                + " · Разгон " + v.speed() + " · Экономия " + v.economy() + " · Добыча " + v.mining();
    }
}
