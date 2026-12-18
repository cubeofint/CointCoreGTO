package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubReactor {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:Reactor");
    private static volatile HubReactor active;

    final MinecraftServer server;
    final HubConfig.Settings settings;
    final HubReactorSite builder;
    final HubReactorWorldSite installation;
    final HubObservatoryNetwork.Station telescope=new HubObservatoryNetwork.Station();
    final HubReactorMenu menu = new HubReactorMenu();
    final HubGuideService guide = new HubGuideService();
    final HubGateRepair gate = new HubGateRepair(this);
    final HubReactorArchitect architect;
    final HubReactorStore store;
    final HubReactorAdmin admin = new HubReactorAdmin();
    private final ThreadPoolExecutor worker;
    private final Set<UUID> busy = new HashSet<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private long tick, nextRead, lastRead = -1000, nextWarning;
    private boolean reading, changing;
    private HubReactorPlan progress;
    private HubReactorQuota daily;
    private UUID invited, announced;
    private long releaseRetry, pendingNotice;
    private boolean releasing;
    private static final class Board {
        HubReactorPlan scored;
        HubReactorScores scores;
        boolean loading;
        long nextRead;
    }
    private final Map<UUID, Board> boards = new HashMap<>();
    final HubReactorNetwork.Views views = new HubReactorNetwork.Views();
    final HubReactorGridService grid;
    final HubReactorExpeditionService expeditions;
    final HubReactorFreight freight;
    final HubReactorDispatchService dispatch;
    final HubReactorReplayService history;
    final HubResonance resonance;
    private final HubReactorAnnouncements announcements = new HubReactorAnnouncements();
    HubReactorShift shift = HubReactorShift.at(System.currentTimeMillis());
    private long announcedShift = Long.MIN_VALUE;

    private HubReactor(MinecraftServer server, HubConfig.Settings settings, ClusterConfig cluster) {
        this.server = server;
        this.settings = settings;
        // A Heart phrase can end for the entire lobby on the same tick. Leave room for
        // one receipt per slot in addition to the usual work, still on a single FIFO worker.
        int capacity=64+(settings.lobby()?Math.min(512,Math.max(0,server.getMaxPlayers())):0);
        this.worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(capacity),task->{
            Thread thread=new Thread(task,"CointCoreGTO-Reactor");
            thread.setDaemon(true);
            return thread;
        });
        this.builder = settings.lobby() ? HubReactorSite.get(server.overworld()) : null;
        this.installation = settings.lobby() ? HubReactorWorldSite.get(server.overworld()) : null;
        this.architect = settings.lobby() ? new HubReactorArchitect(this) : null;
        this.freight = settings.lobby() ? HubReactorFreight.get(server.overworld()) : null;
        this.store = new HubReactorStore(() -> HubStore.connect(cluster), settings.hub(), settings.defaultGame(), settings.expert());
        this.dispatch = new HubReactorDispatchService(this);
        this.history = new HubReactorReplayService(this);
        this.grid = new HubReactorGridService(this, new HubReactorGridStore(store));
        this.expeditions = new HubReactorExpeditionService(this,new HubReactorExpeditionStore(store));
        this.resonance = new HubResonance(this);
    }

    static HubReactor get(MinecraftServer server) {
        HubReactor service = active;
        return service != null && service.server == server ? service : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void start(ServerStartedEvent event) {
        if (!event.getServer().isDedicatedServer() || !HubService.enabled(event.getServer())) return;
        try {
            var cluster = ClusterConfig.load();
            var s = HubConfig.read(cluster);
            if (s.expert().isEmpty() || s.defaultGame().isEmpty() || s.defaultGame().equals(s.hub())) return;
            if (!s.lobby() && !s.node().equals(s.defaultGame()) && !s.expertNode(s.node())) return;
            active = new HubReactor(event.getServer(), s, cluster);
            if (!s.lobby() && net.minecraftforge.fml.ModList.get().isLoaded("gtceu"))
                LOG.info("Reactor grid connected to {} GT machine definitions", ReactorMachineBonuses.install());
            LOG.info("Reactor project ready on {}", s.node());
        } catch (Exception failure) {
            LOG.error("Cannot initialize the reactor project", failure);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        var reactor = get(event.getServer());
        if (reactor == null) return;
        active = null;
        reactor.history.close();
        if (reactor.architect != null) reactor.architect.library.flush();
        // Pending receipts survive shutdown in player data and are retried on that node.
        reactor.worker.shutdownNow();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var reactor = get(event.getServer());
        if (reactor != null) reactor.update();
    }

    private void update() {
        if (installation != null) shift = HubReactorShift.at(System.currentTimeMillis());
        admin.tick(this);
        tick++;
        if (tick % 20 == 0) guide.tick(this);
        if (pendingNotice != 0 && tick >= pendingNotice) {
            pendingNotice = 0;
            if (progress != null && progress.waitingForSite() && !progress.site.paused() && fresh()
                    && !announcements.coveringLaunch(progress)) {
                server.getPlayerList().broadcastSystemMessage(Component.literal(
                        "Реактор · Все материалы собраны! Запуск и голосование пройдут после подтверждения готовности из хаба.")
                        .withStyle(ChatFormatting.AQUA), false);
            }
        }
        if (progress != null && progress.launch != null && !progress.waitingForSite() && progress.project == HubReactorChain.REACTOR
                && !progress.run.equals(announced)) announceLaunch(progress);
        if (tick % 40 == 0) views.clean(tick);
        if (!reading && tick >= nextRead) {
            reading = true;
            nextRead = tick + (progress == null ? 120 : 60);
            async(() -> store.poll(settings.lobby(),settings.node()), snapshot -> {
                reading = false;
                daily = snapshot.quota();
                accept(snapshot.plan());
                if (snapshot.noticeFailure() != null) warn(snapshot.noticeFailure());
                else if (installation == null) announcements.receive(snapshot.notice());
            }, () -> {
                reading = false;
                nextRead = tick + 200;
                lastRead = -1000;
            });
        }
        grid.tick();
        resonance.tick();
        expeditions.tick();
        if (installation != null) {
            installation.tick(this, changing);
            telescope.tick(this);
            if (tick % 20 == 0 && fresh() && progress != null)
                menu.publish(progress.run, installation.buildView(progress, shift));
            releaseLaunch();
        }
        announcements.tick(this);
        if (architect != null) architect.tick(changing);
        if (freight != null) freight.tick(this);
        dispatch.tick();
        history.tick();
        if (!fresh()) return;
        if (builder != null) {
            if (tick % 4 == 0 && !changing && shift.allows(progress) && !progress.site.gui() && !progress.site.paused())
                builder.tick(server.overworld(), progress, tick);
        } else if (tick % 40 == 0) {
            cooldown.entrySet().removeIf(entry -> entry.getValue() <= tick);
            for (var player : server.getPlayerList().getPlayers()) {
                UUID user = player.getUUID();
                if (busy.contains(user) || cooldown.containsKey(user) || !canUseInventory(player)) continue;
                if (HubReactorEscrow.pending(player)) {
                    submit(player);
                    break;
                }
            }
        }
    }

    void constructionStarted(BlockPos center) {
        if (progress == null || progress.site.demo() || announcedShift == shift.start()) return;
        announcedShift = shift.start();
        server.getPlayerList().broadcastSystemMessage(Component.literal("Мировые проекты · Дроны начали сборку · "
                + center.toShortString() + " · " + shift.status()).withStyle(ChatFormatting.AQUA), false);
    }

    /** Cached on the server tick. Never touch the database from a machine or player event. */
    static HubReactorGrid.Bonus gridBonus() {
        var service = active;
        return service == null ? null : service.grid.bonus;
    }

    static int gridPercent(HubReactorGrid.Bonus bonus) {
        var service=active;
        return service==null ? 0 : service.grid.activeRules.percent(bonus);
    }

    boolean fresh() { return tick - lastRead <= 320; }
    boolean readyToMount() { return fresh() && !changing && !releasing; }
    boolean releasingLaunch() { return releasing; }

    private void releaseLaunch() {
        if (progress == null || !progress.waitingForSite() || progress.site.paused()
                || !readyToMount() || tick < releaseRetry) return;
        UUID run = progress.run;
        boolean installed = installation.boundTo(run);
        if (installed && !installation.readyForLaunch()) return;
        releasing = true;
        async(() -> store.releaseLaunch(run, installed), plan -> {
            releasing = false;
            accept(plan);
        }, () -> {
            releasing = false;
            releaseRetry = tick + 60;
            nextRead = 0;
        });
    }

    @SubscribeEvent
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var service = get(player.server);
            if (service != null && service.grid.bonus == HubReactorGrid.Bonus.MINING) service.grid.syncMining(player);
        }
    }

    @SubscribeEvent
    public static void onMining(PlayerEvent.BreakSpeed event) {
        if (event.getEntity() instanceof ServerPlayer player && get(player.server) != null
                && gridBonus() == HubReactorGrid.Bonus.MINING && event.getNewSpeed() > 0)
            event.setNewSpeed(event.getNewSpeed() * (1+gridPercent(HubReactorGrid.Bonus.MINING)/100f));
    }
    long clock() { return tick; }
    void refreshRules() {
        nextRead=0;
        expeditions.refresh();
    }
    HubReactorPlan progress() { return progress; }

    // Load only while a stats tab is being viewed. Coalesce all viewers on this node.
    HubReactorScores standings() {
        return standings(progress);
    }

    HubReactorScores standings(HubReactorPlan snapshot) {
        if (snapshot == null || progress == null || !fresh() || progress.find(snapshot.site.id()) != snapshot) return null;
        Board b = boards.computeIfAbsent(snapshot.site.id(), ignored -> new Board());
        if (snapshot.sameBuild(b.scored)) return b.scores;
        if (!b.loading && tick >= b.nextRead) {
            b.loading = true;
            b.nextRead = tick + 60;
            async(() -> store.scores(snapshot, installation!=null), scores -> {
                b.loading = false;
                b.scored = snapshot;
                b.scores = scores;
            }, () -> {
                b.loading = false;
                b.scored = null;
                b.scores = null;
                b.nextRead = tick + 120;
            });
        }
        // An older row index can refer to a different item after editing the manifest.
        return b.scored!=null && b.scored.rows.equals(snapshot.rows) ? b.scores : null;
    }

    HubHorizonArchive.Roll memorial(HubReactorPlan snapshot) {
        var scores=standings(snapshot);
        var board=boards.get(snapshot.site.id());
        return scores!=null && board!=null && snapshot.sameBuild(board.scored) ? scores.memorial : null;
    }

    private void announceLaunch(HubReactorPlan plan) {
        int at = plan.launch.position();
        if (at >= HubReactorLaunch.DURATION) {
            announced = plan.run;
            return;
        }
        if (at < 0) {
            if (plan.run.equals(invited)) return;
            invited = plan.run;
        } else {
            announced = plan.run;
        }
        if (announcements.coveringLaunch(plan)) return;
        var text = Component.literal(at < 0 ? "Все материалы для реактора собраны! Запуск через " + HubReactorLaunch.timer(at)
                : "В меню мировых проектов началась трансляция запуска реактора.").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("\n" + HubReactorLaunch.credit(plan.launch.player(), plan.launch.side()))
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal("  [Смотреть в меню]").withStyle(style -> style.withColor(ChatFormatting.GOLD)
                        .withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/project watch"))));
        server.getPlayerList().broadcastSystemMessage(text, false);
    }

    void accept(HubReactorPlan snapshot) {
        lastRead = tick;
        var previous = progress;
        progress = snapshot;
        if (snapshot == null || !snapshot.waitingForSite()) pendingNotice = 0;
        else if (previous != null && previous.run.equals(snapshot.run) && !previous.waitingForSite())
            pendingNotice = tick + 140; // allow one poll each on the hub and game server for an unmounted run
        if (snapshot == null || previous == null || !previous.run.equals(snapshot.run)) {
            boards.clear();
            expeditions.reset();
        }
        if (builder != null && (snapshot == null || !snapshot.sameBuild(previous))) builder.changed();
        if (snapshot == null || previous == null) return;
        if (!snapshot.site.id().equals(previous.site.id())) {
            if (snapshot.run.equals(previous.run))
                server.getPlayerList().broadcastSystemMessage(Component.literal("Мировые проекты · Открыт сбор · "
                        + snapshot.project.title + " · /project").withStyle(ChatFormatting.AQUA), false);
            return;
        }
        if (snapshot.project == HubReactorChain.REACTOR && snapshot.launch != null) return;
        if (snapshot.phased() && previous.phased() && !snapshot.complete() && snapshot.phase() > previous.phase()) {
            var phase = HubReactorPhase.ALL.get(snapshot.phase());
            server.getPlayerList().broadcastSystemMessage(Component.literal("Аврора · Обе ноды завершили поставки. "
                    + "Открыт этап " + (phase.ordinal()+1) + "/9 · " + phase.label() + "  ")
                    .withStyle(ChatFormatting.AQUA).append(HubReactorAnnouncements.link("Открыть", "/project")), false);
            return;
        }
        if (snapshot.overall() / 2500 > previous.overall() / 2500) {
            String text = snapshot.complete() ? (snapshot.site.gui() ?
                    (snapshot.project == HubReactorChain.REACTOR ? "Ядро запущено!" : "Проект завершён!") + " Спасибо Normal и Expert."
                    : "Все материалы собраны! Финальная сборка в хабе.")
                    : "Собрано " + snapshot.overall() / 100 + "% материалов. /project";
            server.getPlayerList().broadcastSystemMessage(Component.literal(snapshot.project.title + " · " + text)
                    .withStyle(ChatFormatting.AQUA), false);
        }
    }

    void create(BlockPos pos, boolean demo, Consumer<String> message) {
        if (!settings.lobby() || !fresh() || changing || progress != null) {
            message.accept("Проект уже существует или база ещё не готова. Проверь /project.");
            return;
        }
        String issue = HubReactorSite.check(server.overworld(), pos);
        if (issue != null) {
            message.accept(issue);
            return;
        }
        UUID id;
        try {
            id = builder.bind(server.overworld());
        } catch (java.io.IOException error) {
            warn(error);
            message.accept("Не удалось сохранить привязку к миру. Стройка не запущена.");
            return;
        }
        var site = new Site(id, pos.getX(), pos.getY(), pos.getZ(), demo, false);
        change(() -> store.create(site), "Стройка началась на " + pos.toShortString(), message);
    }

    void startGui(boolean demo, Consumer<String> message) {
        if (!settings.lobby() || !fresh() || changing) {
            message.accept("Дождись ответа базы в хабе.");
            return;
        }
        if (progress != null && (!progress.site.demo() || (progress.site.gui() && demo))) {
            message.accept("Проект уже запущен. Прогресс сохранён.");
            return;
        }
        if (progress != null && !progress.site.paused()) {
            message.accept("Сначала поставь демо на паузу через /project pause.");
            return;
        }
        if (progress != null && progress.waitingForSite() && installation.boundTo(progress.run)) {
            message.accept("Сначала разбери корпус демо в разделе «Площадка реактора».");
            return;
        }
        if (progress != null && progress.showScheduled()) {
            message.accept("Дождись завершения запуска реактора. /project watch");
            return;
        }
        change(() -> store.startGui(demo), "Открыт новый сбор через /project · " + (demo ? "демо" : "полный"), message);
    }

    void advance(HubReactorChain target, Consumer<String> message) {
        if (HubReactorChain.reactorOnly()) {
            message.accept("В этом сезоне строим только реактор.");
            return;
        }
        if (progress != null && progress.waitingForSite()) {
            message.accept("Ожидаем сборку корпуса и запуск реактора в хабе. /project status");
            return;
        }
        if (progress != null && progress.launching()) {
            message.accept("Дождись завершения запуска реактора. /project watch");
            return;
        }
        if (!settings.lobby() || !fresh() || changing || progress == null || !progress.canAdvance(target)) {
            message.accept("Доступен только следующий этап после 100% на обеих нодах. Проверь /project status и паузу.");
            return;
        }
        UUID expected = progress.site.id();
        change(() -> store.advance(expected, target), "Начат проект «" + target.title + "». Прошлые поставки сохранены.", message);
    }

    String dismantle(BlockPos center) {
        if (builder == null || !fresh() || changing || progress == null)
            return "Проверь состояние проекта в хабе через /project.";
        return builder.dismantle(server.overworld(), progress, center);
    }

    String demoResetBlocker() {
        if (installation == null || architect == null || !readyToMount() || progress == null || !progress.canResetDemo())
            return "Обнови данные и проверь паузу демо.";
        if (installation.bound()) return "Сначала разбери корпус в разделе «Площадка реактора».";
        if (architect.library.unavailable()) return "Библиотека чертежей недоступна. Сброс заблокирован.";
        if (architect.library.hasMount(progress.run)) return "Сначала разбери постройки демо в разделе «Чертежи».";
        return "";
    }

    void resetDemo(UUID actor, Consumer<String> message) {
        String blocker = demoResetBlocker();
        if (!blocker.isEmpty()) {
            message.accept(blocker);
            return;
        }
        UUID expected = progress.site.id();
        change(() -> store.resetDemo(expected, actor),
                "Демо сброшено. Реактор · 0% · Пауза. Настройки сохранены. Размести площадку и возобнови сбор.", message);
    }

    void pause(boolean paused, Consumer<String> message) {
        if (!settings.lobby() || !fresh() || changing || progress == null
                || (!paused && !progress.site.gui() && !builder.matches(progress.site.id()))) {
            message.accept("Проверь состояние проекта и привязку мира через /project.");
            return;
        }
        UUID id = progress.site.id();
        change(() -> store.pause(id, paused), paused ? "Проект на паузе." : "Проект возобновлён.", message);
    }

    private void change(Callable<HubReactorPlan> query, String success, Consumer<String> message) {
        changing = true;
        async(query, result -> {
            changing = false;
            accept(result);
            message.accept(success);
        }, () -> {
            changing = false;
            nextRead = 0;
            lastRead = -1000;
            message.accept("Нет подтверждения от базы. Проверь /project перед повтором.");
        });
    }

    static boolean canUseInventory(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()
                && !ClusterTransferGuard.isLocked(player);
    }

    boolean cooling(UUID player) { return busy.contains(player) || cooldown.getOrDefault(player,0L)>tick; }

    HubReactorQuota.View quota(UUID player,Author author,int index) {
        if (daily==null || progress==null || progress.site.demo() || !daily.stage.equals(progress.site.id())) return null;
        var row=progress.rows.get(index);
        return daily.view(player,author.team(),row.ledgerKey(),row.goal(progress.side(settings.node())));
    }

    Author contributor(ServerPlayer player) {
        if (settings.lobby() || progress==null || progress.site.demo() || progress.complete()) return null;
        return currentAuthor(player);
    }

    Author currentAuthor(ServerPlayer player) {
        if (settings.lobby()) return null;
        try {
            return HubReactorTeams.capture(player);
        } catch (RuntimeException | LinkageError error) {
            warn(error);
            return null;
        }
    }

    String blocked(ServerPlayer player) {
        if (settings.lobby()) return "Материалы принимают на Normal и Expert.";
        if (!fresh()) return "Нет свежего ответа от базы. Инвентарь не изменён.";
        if (progress == null || progress.site.paused()) return "Сбор материалов закрыт.";
        if (!progress.site.demo() && !progress.complete() && (daily==null || !daily.stage.equals(progress.site.id())))
            return "Обновляем дневные квоты. Подожди пару секунд.";
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL || !canUseInventory(player))
            return "Для сдачи нужен режим выживания. Закрой меню и дождись конца перехода.";
        if (busy.contains(player.getUUID()) || HubReactorEscrow.pending(player))
            return "Предыдущая поставка ещё обрабатывается. Для возврата оставь свободную ячейку.";
        if (cooldown.getOrDefault(player.getUUID(), 0L) > tick) return "Подожди пару секунд перед новой поставкой.";
        return "";
    }

    String give(ServerPlayer player, int requested) {
        return give(player, requested, null);
    }

    String give(ServerPlayer player, int requested, HubReactorMaterial selected) {
        return give(player,requested,selected,null);
    }

    String give(ServerPlayer player, int requested, HubReactorMaterial selected, UUID mission) {
        if (mission != null || selected != null && selected.requiresZenith())
            return "Для этого груза нужен орбитальный комплекс «Зенит».";
        String denied = blocked(player);
        if (!denied.isEmpty()) return denied;
        String item;
        int count;
        HubReactorMaterial mat = selected;
        if (selected == null) {
            item = HubReactorEscrow.item(player.getMainHandItem());
            int phase=progress.phase();
            for (var row:progress.rows) {
                if (phase>=0 && row.phase().ordinal()!=phase) continue;
                if (row.id().equals(item)) { mat=row; break; }
                if (mat==null && HubReactorEscrow.matches(row,item,player.getMainHandItem())) mat=row;
            }
            if (mat==null) return "Возьми обычный материал из списка /project в основную руку.";
            count = player.getMainHandItem().getCount();
        } else {
            if (!progress.site.gui() || requested < 1 || requested > 64) return "Проверь проект и количество.";
            var stock = HubReactorEscrow.stock(player, selected);
            if (stock.count() < requested) return "В инвентаре уже меньше материала.";
            item = stock.id();
            count = stock.count();
        }
        if (mat.requiresZenith() || HubReactorMaterial.projectComponent(item))
            return "Для этого груза нужен орбитальный комплекс «Зенит».";
        int side = progress.side(settings.node());
        int index=progress.rows.indexOf(mat);
        if (index<0) return "Состав изменился. Обнови проект.";
        if (!progress.open(index)) return "Приём этого ресурса сейчас закрыт. Проверь этап в /project.";
        int remaining = progress.remaining(side,index);
        if (remaining == 0) return "На этом сервере материал уже собран.";
        int amount = Math.min(64, Math.min(remaining, count));
        if (requested > 0) amount = Math.min(amount, requested);
        try {
            var author=HubReactorTeams.capture(player);
            var q=quota(player.getUUID(),author,index);
            if (q!=null) {
                if (q.changed()) return q.status();
                if (q.left()==0) return "Квота на сегодня исчерпана. Завтра "+q.tomorrow()+"% с 00:00 МСК.";
                amount=Math.min(amount,q.left());
            }
            var delivery = new Delivery(UUID.randomUUID(), progress.site.id(), player.getUUID(), settings.node(),
                    item, amount, author,mat.ledgerKey(),mat.tag());
            HubReactorEscrow.take(player, delivery, selected != null);
        } catch (RuntimeException | LinkageError failure) {
            LOG.error("Could not prepare reactor receipt for {}", player.getUUID(), failure);
            return "Не удалось подготовить поставку. Проверь /project.";
        }
        submit(player);
        return "На проверке · " + mat.label() + " × " + amount;
    }

    void submit(ServerPlayer player) {
        UUID id = player.getUUID();
        cooldown.put(id, tick + 300);
        HubReactorEscrow.Ticket ticket;
        try {
            ticket = HubReactorEscrow.save(player);
            if (!settings.node().equals(ticket.delivery().node())) throw new IllegalStateException("Different delivery node");
        } catch (RuntimeException error) {
            warn(error);
            return;
        }
        busy.add(id);
        async(() -> {
            ticket.verify();
            return store.deliver(ticket.delivery());
        }, result -> {
            busy.remove(id);
            if (result.quota()!=null && (daily==null || !daily.merge(result.quota()))) {
                daily=null;
                nextRead=0;
            }
            accept(result.progress());
            if (result.accepted() > 0 && ticket.delivery().network()) guide.refresh(id, HubGuide.CARGO);
            if (result.expedition() && HubReactorExpedition.enabled()) expeditions.refresh();
            var current = server.getPlayerList().getPlayer(id);
            if (current == null || !canUseInventory(current)) return;
            if (!HubReactorEscrow.finish(current, ticket, result.accepted())) {
                current.sendSystemMessage(Component.literal("Мировые проекты · Освободи ячейку для возврата. Повтор через 15 секунд."));
                return;
            }
            cooldown.put(id, tick + 40);
            // Each line of a flight is independently replayable under its original UUID.
            if (HubReactorEscrow.pending(current)) submit(current);
            int refund = ticket.delivery().amount() - result.accepted();
            var resource=ticket.delivery().item();
            String unit=HubReactorMaterial.liquid(resource)?" мБ":" шт.";
            if (HubGateStore.repair(ticket.delivery())) {
                current.sendSystemMessage(Component.literal("Ремонт врат · Принято "+result.accepted()+" шт."
                        +(refund>0?" · Возвращено "+refund+" шт.":"")).withStyle(ChatFormatting.AQUA));
                return;
            }
            String notice = "Принято " + result.accepted() + unit + " · " + HubReactorMaterial.registryId(resource)
                    + (refund > 0 ? (ticket.delivery().network()?" · Забери в МЭ-приёмнике ":" · возвращено ") + refund + unit : "");
            if (result.expedition() && HubReactorExpedition.enabled()) {
                current.sendSystemMessage(Component.literal("Экспедиция · " + notice).withStyle(ChatFormatting.AQUA));
                views.notify(current,this,notice);
                return;
            }
            var source = progress.find(ticket.delivery().project());
            String summary = source == null ? "Прошлый проект · " + notice
                    : source.project.title + " · " + notice + " · всего " + source.overall() / 100 + "%";
            if (result.quota()!=null && source!=null) {
                var op=ticket.delivery();
                int idx=op.index(source.rows);
                if (idx>=0) {
                    var q=result.quota().view(id,op.author().team(),op.requirement(),
                            source.rows.get(idx).goal(source.side(op.node())));
                    if (q.left()==0) summary+="\n"+q.status();
                }
            }
            current.sendSystemMessage(Component.literal(summary)
                    .withStyle(refund>0 ? ChatFormatting.GOLD : ChatFormatting.GREEN));
            if (source == progress) views.notify(current, this, notice);
        }, () -> {
            busy.remove(id);
            var current = server.getPlayerList().getPlayer(id);
            if (current != null) {
                current.sendSystemMessage(Component.literal(
                        "Мировые проекты · Нет подтверждения. Сохранили номер поставки, повторим автоматически."));
                views.notify(current, this, "Нет подтверждения. Повторим автоматически.");
            }
        });
    }

    private void warn(Throwable error) {
        if (tick < nextWarning) return;
        nextWarning = tick + 1200;
        LOG.warn("Reactor operation failed on {}", settings.node(), error);
    }

    <T> void async(Callable<T> task, Consumer<T> success, Runnable fail) {
        try {
            worker.execute(() -> {
                try {
                    T result = task.call();
                    callback(() -> success.accept(result));
                } catch (Exception | LinkageError error) {
                    callback(() -> { warn(error); fail.run(); });
                }
            });
        } catch (RejectedExecutionException full) {
            fail.run();
        }
    }

    void callback(Runnable action) {
        if (active == this) server.execute(() -> {
            if (active != this) return;
            try { action.run(); }
            catch (RuntimeException error) { warn(error); }
        });
    }
}
