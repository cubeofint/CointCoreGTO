package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorAurora;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import Crazer.cubeofinterest.cointcoregto.HubReactorDispatchNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Panel;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Route;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpeditionNetwork;
import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Bonus;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Phase;
import Crazer.cubeofinterest.cointcoregto.HubReactorGridNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Directory;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Query;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Report;
import Crazer.cubeofinterest.cointcoregto.HubReactorScores;
import Crazer.cubeofinterest.cointcoregto.HubReactorScores.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ClientHubReactor extends Screen {
    private static final int TEXT = 0xfff0f6ff, MUTED = 0xffa3b8d5, BLUE = 0xff55def8, GOLD = 0xffffbc60;
    private static final int GREEN = 0xff61edc6, BORDER = 0xff29405c;
    private int first, cargoFirst, billFirst;
    // Visible positions map to the unfiltered server bill. Identical item IDs can appear in different phases.
    private List<Integer> visibleRows=List.of();
    private int previewPhase = -1;
    private final ClientLogisticsReactor preview = new ClientLogisticsReactor();
    private final java.util.BitSet previewBlocks = new java.util.BitSet();
    private int previewNormal=-1, previewExpert=-1;
    private static final int[] NO_DRONES = {};
    private final Connection connection;
    private final java.util.Map<String,ItemStack> icons=new java.util.HashMap<>();
    private final long started = Util.getMillis();
    private Frame view;
    private int x, y, w, h, rowH, table, rowWidth, selected, amount, ticks, received, until;
    private String notice = "";
    private boolean waiting;
    private Control minus, plus, max, give;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM  HH:mm").withZone(ZoneId.of("Europe/Moscow"));
    private final boolean statsEnabled;
    private Query query;
    private Page stats;
    private int statsReceived;
    private Control previous, next;
    private Directory directory;

    boolean acceptsReplay(Connection link, java.util.UUID token) {
        return connection==link && directory!=null && directory.current().window().equals(token);
    }

    private HubReactorChain focus;
    private boolean overview, bill;
    private ClientHubReactorLaunch launch;
    private Control watch, replay, gate;
    private int rail;
    private boolean energy;
    private final ClientReactorCharge chargeCamera = new ClientReactorCharge();
    private boolean expedition;
    private Panel mission;
    private long missionReceived;
    private int cargoIndex, flightWait;
    private final Control[] flightRows = new Control[3];
    private HubReactorGrid.Panel grid;
    private long gridReceived;
    private int votingUntil, voteNoticeUntil;
    private String voteNotice = "";
    private final Control[] choices = new Control[HubReactorGrid.OPTIONS.size()];
    private static Connection miningServer;
    private static long miningUntil;
    private static int miningPercent;

    public static void mining(Connection connection, int millis,int percent) {
        if (connection != ClientHub.connection() || !connection.isConnected()) return;
        miningPercent=percent;
        miningServer = connection;
        miningUntil = Util.getMillis() + millis;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientHubReactorAdmin.reset();
        miningServer = null;
        miningUntil = 0;
    }

    @SubscribeEvent
    public static void miningSpeed(PlayerEvent.BreakSpeed event) {
        if (miningServer != null && miningServer == ClientHub.connection() && event.getEntity() == Minecraft.getInstance().player
                && Util.getMillis() < miningUntil && event.getNewSpeed() > 0) event.setNewSpeed(event.getNewSpeed() * (1+miningPercent/100f));
    }

    private ClientHubReactor(Connection connection, Frame frame) {
        super(Component.literal("Мировые проекты"));
        this.connection = connection;
        statsEnabled = HubReactorNetwork.supportsScores(connection);
        this.view = frame;
        focus = frame.project();
        selectStock();
    }

    private void selectStock() {
        var rows=materials();
        int phase=view.phased()?displayedPhase():-1;
        visibleRows=java.util.stream.IntStream.range(0,rows.size())
                .filter(i->phase<0 || rows.get(i).phase().ordinal()==phase).boxed().toList();
        selected = visibleRows.get(0);
        Frame frame = view;
        for (int i:visibleRows) {
            if (frame.phased()) {
                if (frame.side()<0 || frame.rows().get(i).amount(frame.side()) < rows.get(i).goal(frame.side())) {
                    selected=i;
                    break;
                }
                continue;
            }
            if (frame.limit(i) > 0) { selected = i; break; }
        }
        first=visibleRows.indexOf(selected)/5*5;
        amount = frame.limit(selected);
    }

    public static void receive(Connection connection, Directory data) {
        receive(connection,data,null);
    }

    public static void receive(Connection connection, HubReactorNetwork.Broadcast packet) {
        receive(connection,packet.data(),packet);
    }

    private static void receive(Connection connection, Directory data, HubReactorNetwork.Broadcast packet) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || connection != ClientHub.connection() || !connection.isConnected()) return;
        Frame frame = data.current();
        if (frame.open()) {
            var screen = new ClientHubReactor(connection,frame);
            screen.directory = data;
            screen.overview = true;
            if (packet != null) {
                screen.launch = new ClientHubReactorLaunch(packet);
                if (packet.watch()) screen.launch.watch();
            }
            client.setScreen(screen);
        } else if (client.screen instanceof ClientHubReactor screen && screen.connection == connection
                && screen.directory != null && screen.directory.current().window().equals(data.replaces())) {
            var old = screen.directory.current();
            if (!old.window().equals(frame.window())) {
                // A new collection got a fresh window. Never carry the previous material or action into it.
                screen.grid = null;
                screen.mission = null;
                screen.billFirst=screen.first=0;
                screen.previewPhase=-1;
                screen.votingUntil = screen.voteNoticeUntil = 0;
                screen.directory = data;
                screen.view = frame;
                boolean keepShow = packet != null && screen.launch != null && screen.launch.watching()
                        && old.demo() == frame.demo() && frame.project().ordinal() > old.project().ordinal();
                if (!keepShow) screen.launch = packet == null ? null : new ClientHubReactorLaunch(packet);
                screen.focus = frame.project();
                screen.waiting = false;
                screen.until = 0;
                screen.received = screen.ticks;
                if (screen.expedition && old.demo()==frame.demo() && frame.project().ordinal()>old.project().ordinal())
                    screen.openExpedition();
                else if (!keepShow) screen.toMap();
                return;
            }
            if (frame.sequence() < old.sequence()) return;
            boolean startedChanged=screen.directory.started()!=data.started();
            screen.directory = data;
            boolean available = screen.launch == null && packet != null;
            if (available) screen.launch = new ClientHubReactorLaunch(packet);
            else if (packet != null) screen.launch.sync(packet.position());
            if (frame.sequence() > old.sequence()) screen.waiting = false;
            screen.received = screen.ticks;
            if (screen.overview) {
                boolean refresh=old.phase()!=frame.phase() || !old.rules().equals(frame.rules()) || startedChanged;
                screen.view = frame;
                if (refresh) {
                    screen.billFirst=0;
                    if (screen.directory.started()) screen.bill=false;
                    screen.rebuildWidgets();
                }
            }
            else if (screen.focus == frame.project()) receive(connection,frame);
            else screen.view = data.detail(screen.focus);
            if (screen.expedition && !frame.notice().isBlank()) {
                screen.notice=frame.notice();
                screen.until=screen.ticks+40;
            }
            if (available && screen.focus == HubReactorChain.REACTOR && screen.query == null)
                screen.rebuildWidgets();
        }
    }

    public static void receive(Connection connection, Frame frame) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || connection != ClientHub.connection() || !connection.isConnected()) return;
        if (frame.open()) {
            client.setScreen(new ClientHubReactor(connection, frame));
        } else if (client.screen instanceof ClientHubReactor screen && screen.connection == connection
                && screen.view.window().equals(frame.window()) && frame.sequence() >= screen.view.sequence()) {
            if (frame.sequence() > screen.view.sequence()) screen.waiting = false;
            boolean refresh=screen.view.phase()!=frame.phase() || !screen.view.rules().equals(frame.rules());
            screen.view = frame;
            screen.received = screen.ticks;
            if (!frame.notice().isBlank()) {
                screen.notice = frame.notice();
                screen.until = screen.ticks + 50;
            }
            if (refresh) {
                screen.selectStock();
                screen.rebuildWidgets();
            } else screen.updateButtons();
        }
    }

    public static void receive(Connection connection, Report report) {
        if (Minecraft.getInstance().screen instanceof ClientHubReactor screen
                && screen.connection == connection && connection == ClientHub.connection() && connection.isConnected()
                && report.query().equals(screen.query)) {
            screen.stats = report.page();
            screen.statsReceived = screen.ticks;
            screen.updateButtons();
        }
    }

    public static void receive(Connection connection, HubReactorGridNetwork.Update data) {
        if (!(Minecraft.getInstance().screen instanceof ClientHubReactor s) || connection != s.connection
                || connection != ClientHub.connection() || !connection.isConnected() || s.directory == null
                || !s.directory.current().window().equals(data.window())) return;
        s.grid = data.panel();
        s.gridReceived = Util.getMillis();
        switch (data.kind()) {
            case OPEN -> s.openEnergy();
            case SAVED, REJECTED -> {
                s.votingUntil = 0;
                s.voteNoticeUntil = s.ticks + 50;
                s.voteNotice = data.kind() == HubReactorGridNetwork.Kind.SAVED ? "Голос учтён" : "Голос не принят. Проверьте время голосования.";
            }
            default -> {}
        }
        if (s.energy) s.updateEnergy();
    }

    public static void receive(Connection connection, HubReactorExpeditionNetwork.Update data) {
        if (!HubReactorExpedition.enabled()) return;
        if (!(Minecraft.getInstance().screen instanceof ClientHubReactor s) || connection != s.connection
                || connection != ClientHub.connection() || !connection.isConnected() || s.directory == null
                || !s.directory.current().window().equals(data.window())) return;
        var old=s.mission;
        s.mission=data.panel();
        s.missionReceived=Util.getMillis();
        boolean change=old==null ? s.mission!=null : s.mission==null || !old.mission().equals(s.mission.mission())
                || old.phase()!=s.mission.phase() || !java.util.Objects.equals(old.rules(),s.mission.rules());
        if (data.open() || change && s.expedition) s.openExpedition();
        else if (s.expedition) s.updateFlight();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (connection != ClientHub.connection() || !connection.isConnected()) { onClose(); return; }
        ticks++;
        if (energy) updateEnergy();
        if (expedition) updateFlight();
        if (launch != null) {
            if (watch != null && ticks % 5 == 0) watch.setMessage(Component.literal(launch.action()));
            if (launch.watching()) {
                launch.tick();
                if (launch.finished() && !gate.visible) {
                    gate.visible = replay.visible = true;
                }
            }
        }
        if (ticks % 40 == 0) HubReactorNetwork.request(directory == null ? view : directory.current(), -1, 0);
        if (query != null && ticks % (stats == null ? 8 : 40) == 0) HubReactorNetwork.request(query);
        if (!expedition && ticks - received == 120) updateButtons();
    }

    @Override protected void init() {
        give = previous = next = watch = null;
        if (expedition) {
            initFlight();
            return;
        }
        if (energy) {
            initEnergy();
            return;
        }
        if (launch != null && launch.watching()) {
            int y = height-30;
            button(width-36,10,24,20,"×",this::toMap,-1);
            replay = button(width/2-126,y,105,22,"Ещё раз",()->{
                launch.replay();
                gate.visible = replay.visible = false;
            },-1);
            gate = button(width/2-16,y,142,22,HubReactorChain.reactorOnly()?"К реактору":"Орбитальные врата",()->{
                focus = HubReactorChain.reactorOnly()?HubReactorChain.REACTOR:HubReactorChain.GATE;
                previewPhase=-1;
                toMap();
            },-2);
            gate.visible = replay.visible = launch.finished();
            return;
        }
        if (overview) {
            initMap();
            return;
        }
        w = Math.min(544, width - 12);
        int nav = statsEnabled ? 26 : 0;
        rowH = Math.max(20, Math.min(34, (height - 121 - nav) / 5));
        h = 109 + 5 * rowH;
        x = (width - w) / 2;
        y = (height - h - nav) / 2 + nav;
        int left = w < 388 ? 0 : (int)(w * .34f);
        table = x + 10 + left;
        rowWidth = x + w - 10 - table;
        button(x+w-30, y+7-nav, 21, 20, "×", this::onClose, -1);
        if (directory != null) button(x+10,y+7-nav,23,20,"‹",this::toMap,-1)
                .setTooltip(Tooltip.create(Component.literal("Все проекты")));
        if (statsEnabled) navigation();
        if (query != null) {
            statsControls();
            updateButtons();
            return;
        }
        if (view.phased()) {
            button(table,y+35,17,16,"‹",()->changePhase(-1),-1).active=displayedPhase()>0;
            button(table+46,y+35,17,16,"›",()->changePhase(1),-1).active=displayedPhase()+1<HubReactorPhase.ALL.size();
        }
        if (visibleRows.size()>5) pageButton(table+(view.phased()?66:3),y+35,first,5,visibleRows.size(),()->scrollMaterials(1));
        for (int i=0;i<5 && first+i<visibleRows.size();i++) {
            int index=visibleRows.get(first+i);
            var mat=materials().get(index);
            Control row = button(table,y+53+i*rowH,rowWidth,rowH-2,name(mat),()->select(index),index);
            row.refreshQuota();
        }
        int by = y+h-34, bx = x+w-10;
        int cta = w < 388 ? 82 : 112;
        give = button(bx-cta, by, cta, 24, "Сдать", this::submit, -2);
        if (hasLaunch()) watch = button(x+10,by,116,24,launch.action(),this::watch,-1);
        bx -= cta + 6;
        max = button(bx-42, by, 42, 24, "Макс.", () -> { amount = view.limit(selected); updateButtons(); }, -1);
        plus = button(bx-71, by, 24, 24, "+", () -> { amount++; updateButtons(); }, -1);
        minus = button(bx-125, by, 24, 24, "−", () -> { amount--; updateButtons(); }, -1);
        updateButtons();
    }

    private Control button(int x, int y, int w, int h, String text, Runnable click, int row) {
        return addRenderableWidget(new Control(x,y,w,h,text,click,row));
    }

    private boolean stale() { return ticks - received >= 120 || !view.online(); }
    private boolean readOnly() { return view.side() < 0 || view.progress(view.side()) == 10000; }

    private void updateButtons() {
        if (previous != null) {
            previous.active = query.page() > 0;
            next.active = stats != null && query.page() + 1 < stats.pages();
        }
        if (give == null) return;
        int limit = view.limit(selected);
        amount = Math.min(limit, Math.max(amount, 1));
        var material=materials().get(selected);
        boolean zenith=material.requiresZenith();
        boolean available = !zenith && !waiting && !stale() && view.blocked().isEmpty() && limit > 0;
        minus.visible = plus.visible = max.visible = !readOnly() && !zenith;
        give.active = readOnly() || available;
        minus.active = available && amount > 1;
        plus.active = max.active = available && amount < limit;
        give.setMessage(Component.literal(readOnly() ? (directory == null ? "Закрыть" : "К проектам") : waiting ? "Ожидание"
                : view.paused() ? "Пауза" : view.phased() && material.phase().ordinal()!=view.phase() ? "Приём закрыт"
                : material.resonance() ? "В хабе"
                : zenith ? "Через «Зенит»" : "Сдать" + (amount > 0 ? " × " + amount : "")));
    }

    private void submit() {
        if (readOnly()) { if (directory == null) onClose(); else toMap(); return; }
        if (!give.active || waiting || stale() || amount < 1 || amount > view.limit(selected)) return;
        waiting = true;
        updateButtons();
        HubReactorNetwork.request(view, selected, amount);
    }

    static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x+2, y, x+w-2, y+h, color);
        g.fill(x+1, y+1, x+2, y+h-1, color);
        g.fill(x+w-2, y+1, x+w-1, y+h-1, color);
        g.fill(x, y+2, x+1, y+h-2, color);
        g.fill(x+w-1, y+2, x+w, y+h-2, color);
    }

    private void label(GuiGraphics g, String text, int x, int y, int color, int width, boolean right) {
        Component value = Component.literal(text).withStyle(ClientHubTabFonts.body());
        if (font.width(value) > width) {
            var head = font.substrByWidth(value, Math.max(0, width - font.width(Component.literal("…").withStyle(value.getStyle()))));
            value = Component.literal(head.getString() + "…").withStyle(value.getStyle());
        }
        g.drawString(font, value, right ? x + width - font.width(value) : x, y, color, false);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, int fraction, int color) {
        g.fill(x,y,x+w,y+h,0xff293c55);
        if (fraction > 0) g.fill(x,y,x+Math.max(1,w*fraction/10000),y+h,color);
    }

    private static String pct(int value) { return value/100 + "%"; }
    private int numberWidth() {
        int width=rowWidth < 295 ? 61 : 69;
        return view.phased() && visibleRows.size()>5?Math.min(width,(rowWidth-124)/2):width;
    }

    private void changePhase(int delta) {
        int index=displayedPhase()+delta;
        if (index<0 || index>=HubReactorPhase.ALL.size() || waiting) return;
        previewPhase=index==view.phase()?-1:index;
        until=0;
        selectStock();
        rebuildWidgets();
    }

    private String feedback() {
        if (stale()) return "Нет свежих данных. Открой /project заново.";
        if (ticks < until) return notice;
        if (assembling()) return view.paused() ? "Сборка реактора на паузе."
                : "Материалы собраны. После сборки в хабе начнётся запуск реактора.";
        if (hasLaunch()) return launch.caption();
        if (view.overall() == 10000) return view.project() == HubReactorChain.REACTOR ?
                "Реактор запущен. Спасибо участникам обоих серверов!" : "Проект завершён. Спасибо участникам обоих серверов!";
        if (view.paused()) return "Сбор приостановлен.";
        var material=materials().get(selected);
        if (view.phased() && material.phase().ordinal()!=view.phase()) {
            int index=material.phase().ordinal();
            return index<view.phase() ? "Этап завершён на обоих серверах."
                    : "Сначала завершите этап "+HubReactorPhase.ALL.get(view.phase()).label();
        }
        if (material.resonance())
            return view.rows().get(selected).normal()==material.normal()
                    ?"Кристаллы этапа собраны. Излишки не переносятся."
                    :"Общая цель · Врата в хабе · Расписание и итоги в /resonance";
        if (view.side() == -1) return "Для сдачи материалов перейди на Normal или Expert.";
        if (!view.blocked().isEmpty()) return view.blocked();
        if (view.progress(view.side()) == 10000) return "Все цели твоего сервера выполнены.";
        if (view.rows().get(selected).amount(view.side()) == materials().get(selected).goal(view.side()))
            return "Для твоего сервера этот материал уже собран.";
        var q=view.rows().get(selected).quota();
        if (q!=null) return q.status()+(q.left()==0 && !q.changed()?" в 00:00 МСК":"");
        if (materials().get(selected).requiresZenith()) return "Отправь груз из МЭ-сети через «Зенит» на своей базе.";
        if (amount == 0) return "В инвентаре нет подходящих предметов.";
        return "Выбранные предметы будут списаны из инвентаря.";
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (launch != null && launch.watching()) {
            launch.render(g,font,width,height);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        g.fillGradient(0,0,width,height,0x99010713,0xc7020918);
        if (expedition) {
            renderFlight(g,mouseX,mouseY);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        if (energy) {
            renderEnergy(g,mouseX,mouseY);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        if (overview) {
            renderMap(g);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        int topY = y - (statsEnabled ? 26 : 0);
        box(g,x,topY,w,h+y-topY,0xff375274);
        box(g,x+1,topY+1,w-2,h+y-topY-2,0xff091224);
        int edge = x+w-10;
        heading(g, topY);
        g.fill(x+10,y+33,edge,y+34,BORDER);
        if (query != null) {
            renderStats(g,mouseX,mouseY);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        int col = numberWidth(), end = y+51+5*rowH;
        if (table > x+10) {
            int l = x+10, wide = table-l-9;
            box(g,l,y+40,wide,end-y-40,0xff102039);
            label(g, view.project()==HubReactorChain.REACTOR?"Реактор":"Прогресс", l+9,y+49,TEXT,wide-55,false);
            label(g, pct(view.overall()),l+wide-51,y+49,GREEN,42,true);
            bar(g,l+9,y+62,wide-18,3,view.overall(),GREEN);
            int top = y+68, bottom = end-45;
            int mid = l+wide/2;
            for (int i = 0; i < 50; i++) {
                int px = l + 5 + (i*71)%(wide-10), py = top+((i*37)%(bottom-top));
                g.fill(px,py,px+1,py+1,0xff284463);
            }
            if (view.phased()) drawBlueprint(g,l+2,top,wide-4,bottom-top,view.progress(0),view.progress(1),
                    hasLaunch() && !pendingIgnition());
            else ClientHubReactorAtlas.model(g,view.project(),mid,(top+bottom)/2,Math.min(wide, bottom-top+4),
                    view.progress(0),view.progress(1),(Util.getMillis()-started)/1000f,ignition());
            for (int i=0;i<2;i++) {
                int yy = end-41+i*20, tint = i==0 ? BLUE : GOLD;
                label(g,i==0?"Normal":"Expert",l+9,yy,tint,wide-56,false);
                label(g,pct(view.progress(i)),l+wide-51,yy,TEXT,42,true);
                bar(g,l+9,yy+12,wide-18,3,view.progress(i),tint);
            }
        }
        boolean compact = table == x+10;
        if (view.phased()) {
            var phase=HubReactorPhase.ALL.get(displayedPhase());
            g.drawCenteredString(font,phase.tier,table+31,y+40,BLUE);
            if (visibleRows.size()<=5) label(g,"Материал",table+69,y+40,MUTED,rowWidth-2*col-72,false);
        } else if (visibleRows.size()<=5) label(g,compact ? "Собрано  " + pct(view.overall()) : "Материал",table+6,y+40,MUTED,rowWidth-2*col-12,false);
        for (int i=0;i<2;i++) label(g,(i==0?"Normal":"Expert") + (compact ? " "+pct(view.progress(i)) : ""),
                edge-(2-i)*col, y+40, i==0?BLUE:GOLD, col-7,true);
        label(g,feedback(),x+12,end+6,stale()?GOLD:ticks<until?GREEN:MUTED,w-24,false);
        var item=materials().get(selected);
        int len = (readOnly() || item.requiresZenith() ? give : minus).getX()-x-18;
        if (readOnly()) {
            if (watch == null)
                label(g,assembling() ? "Сбор завершён" : view.overall()==10000 ? "Проект завершён" :
                        item.minTier()>=0 ? zenith(item)+"  ·  "+name(item) : "Только просмотр",
                        x+12,y+h-26,assembling()?GOLD:GREEN,len,false);
        } else {
            int stock = view.rows().get(selected).stock();
            label(g,compact && !item.requiresZenith() ? "В наличии" : name(item),x+12,y+h-33,TEXT,len,false);
            label(g,item.resonance()?"Резонанс Умбры · Вклад общий":item.requiresZenith()?zenith(item)+"   ·   Вес "+num(item.weight())+(item.liquid()?" за ведро":" за шт."):
                    compact ? stock+" шт." : "В наличии  "+stock,x+12,y+h-20,BLUE,len,false);
            if (minus.visible) g.drawCenteredString(font, Integer.toString(amount),minus.getX()+39,y+h-26,TEXT);
        }
        super.render(g,mouseX,mouseY,delta);
    }

    private List<HubReactorMaterial> materials() { return view.rules().bill(view.project()); }
    private List<HubReactorMaterial> previewBill() {
        var rows=view.rules().bill(focus);
        if (!view.phased()) return rows;
        int phase=displayedPhase();
        return rows.stream().filter(m->m.phase().ordinal()==phase).toList();
    }
    private static String zenith(HubReactorMaterial row) {
        if (row.resonance()) return "Хаб";
        return row.minTier()<0?"Орбитальная поставка":"«Зенит» от "+HubReactorPhase.ALL.get(row.minTier()).tier;
    }
    private String scopedName(HubReactorMaterial row) {
        return (view.phased()?row.phase().tier+" · ":"")+name(row);
    }
    private ItemStack icon(HubReactorMaterial row) {
        return icons.computeIfAbsent(row.id(),ClientHubReactorCatalog::icon);
    }
    private String name(HubReactorMaterial row) {
        return ClientHubReactorCatalog.name(row,icon(row));
    }
    private String description(HubReactorMaterial row) {
        if (row.resonance()) return "Резонанс Умбры · Общая цель "+num(row.normal())
                +"\nРемонт врат у Игоря · /resonance repair"
                +"\nНа станции /resonance warp · ЛКМ в такт, 3 из 5."
                +"\nКузница Умбры · /resonance forge"
                +"\nНачисление автоматическое · /resonance top";
        return scopedName(row)+"\n"+HubReactorMaterial.registryId(row.id())+(row.tag().isEmpty()?"":"\n#"+row.tag())
                +"\nNormal  "+num(row.normal())+"    Expert  "+num(row.expert())
                +(row.minTier()>=0?"\nПоставка через МЭ  ·  "+zenith(row):"")
                +"\nВес для «Зенита»  "+num(row.weight())+(row.liquid()?" за 1 000 мБ":" за 1 шт.");
    }
    private int points(HubReactorMaterial mat, int side, int amount) {
        int weight=view.rules().points(view.project(),materials().indexOf(mat));
        return (int)((long)weight*amount/mat.goal(side));
    }

    private void select(int index) {
        selected=index;
        amount=view.limit(index);
        updateButtons();
    }
    private void pageButton(int left,int top,int start,int stride,int size,Runnable nextPage) {
        button(left,top,55,16,(start/stride+1)+" / "+((size+stride-1)/stride)+"  ›",nextPage,-1)
                .setTooltip(Tooltip.create(Component.literal("Следующая страница  ·  или прокрутите колёсиком")));
    }
    private static int shift(int first,int step,int size,int direction) {
        return Math.floorMod(first/step+direction,(size+step-1)/step)*step;
    }
    private boolean scrollMaterials(int direction) {
        if (expedition && loading() && mission.size()>3) {
            cargoFirst=shift(cargoFirst,3,mission.size(),direction);
            cargoIndex=cargoFirst;
        } else if (overview && bill && previewBill().size()>5)
            billFirst=shift(billFirst,5,previewBill().size(),direction);
        else if (!overview && !energy && !expedition && (query==null || query.tab()==Tab.MINE) && visibleRows.size()>5) {
            first=shift(first,5,visibleRows.size(),direction);
            selected=visibleRows.get(first);
            amount=view.limit(selected);
        } else return false;
        rebuildWidgets();
        return true;
    }

    private HubReactorRules powerRules() { return grid!=null && grid.rules()!=null ? grid.rules() : view.rules(); }
    private HubReactorRules routeRules() { return mission!=null && mission.rules()!=null ? mission.rules() : view.rules(); }

    private void quantity(GuiGraphics g,String value,int x,int y,int color,int width) {
        var label=Component.literal(value).withStyle(ClientHubTabFonts.body());
        int pixels=font.width(label);
        float scale=Math.min(1f,(float)width/Math.max(1,pixels));
        g.pose().pushPose();
        g.pose().translate(x+width-pixels*scale,y+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,label,0,0,color,false);
        g.pose().popPose();
    }

    private void heading(GuiGraphics g, int top) {
        boolean detail = !overview && directory != null;
        String node = view.side() < 0 ? "Хаб GTO" : view.side() == 0 ? "Normal" : "Expert";
        String server = (view.demo() ? "Демо   /   " : "") + node;
        boolean hasGrid = overview && HubReactorGridNetwork.supported(connection);
        boolean hasFlight = overview && expeditionsAvailable();
        boolean hasDispatch = overview && logisticsAvailable();
        if (overview && (w < 530 || hasFlight && hasDispatch)) server = "";
        int cell = font.width(Component.literal(server).withStyle(ClientHubTabFonts.body()));
        int left = x + (detail ? 40 : 13);
        int right = x+w-40-cell-(hasGrid ? gridWidth()+5 : 0)-(hasFlight ? flightWidth()+5 : 0)
                -(hasDispatch ? logisticsWidth()+5 : 0)-(overview ? guideWidth()+5 : 0);
        String header=detail?view.project().title:title.getString();
        if (!overview && view.phased() && (query==null || query.tab()==Tab.MINE))
            header=HubReactorPhase.ALL.get(displayedPhase()).label();
        var name = Component.literal(header).withStyle(ClientHubTabFonts.heading());
        float factor = Math.min(1.32f,(right-left-6f)/Math.max(1,font.width(name)));
        g.pose().pushPose();
        g.pose().translate(left,top+17-4*factor,0);
        g.pose().scale(factor,factor,1);
        g.drawString(font,name,0,0,TEXT,false);
        g.pose().popPose();
        label(g,server,right,top+13,view.side()==1?GOLD:BLUE,cell+1,true);
        if (overview && w>=450 && right-left>255) {
            int finished = view.project().ordinal() + (view.overall()==10000 && !pendingIgnition()?1:0);
            if (view.phased()) label(g,"Этапы  "+view.phase()+" / 9",left+148,top+13,MUTED,100,false);
            else if (!HubReactorChain.reactorOnly())
                label(g, "Завершено  "+finished+" / "+HubReactorChain.ALL.size(),left+148,top+13,MUTED,116,false);
        }
    }

    private boolean hasLaunch() {
        return focus == HubReactorChain.REACTOR && launch != null;
    }

    // At 100% a scheduled show (including a historical replay) arrives atomically in
    // a Broadcast. A plain directory still awaits the hub's installation decision.
    private boolean assembling() {
        return launch == null && directory != null && directory.started()
                && directory.current().project() == HubReactorChain.REACTOR && directory.current().overall() == 10000;
    }

    private boolean pendingIgnition() {
        return assembling() || launch != null && launch.live();
    }

    private float ignition() {
        if (assembling()) return 0;
        return launch != null && launch.live() ? Math.max(0,launch.position()) / 1000f : -1;
    }

    private void watch() {
        if (!hasLaunch()) return;
        overview = true;
        view = directory.current();
        launch.watch();
        rebuildWidgets();
    }

    private void toMap() {
        expedition = false;
        energy = false;
        chargeCamera.reset();
        if (launch != null) launch.leave();
        overview = true;
        bill = false;
        view = directory.current();
        query = null;
        stats = null;
        rebuildWidgets();
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && directory != null && (!overview || energy || expedition || bill || launch != null && launch.watching())) {
            toMap();
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }

    private void selectStage(HubReactorChain stage) {
        if (focus == stage && !bill && directory.detail(stage) != null) {
            openStage(null);
            return;
        }
        focus = stage;
        bill = false;
        rebuildWidgets();
    }

    private void openStage(Tab tab) {
        Frame selectedFrame = directory.detail(focus);
        if (selectedFrame == null) return;
        view = selectedFrame;
        selectStock();
        overview = false;
        if (tab == null) rebuildWidgets();
        else show(tab,HubReactorScores.BOTH,0);
    }

    private void openEnergy() {
        energy = true;
        bill = false;
        rebuildWidgets();
    }

    private int energyLeft() {
        return grid == null ? 0 : (int)Math.max(0,grid.remaining() - (Util.getMillis()-gridReceived));
    }

    private boolean voting() {
        return !stale() && grid != null && grid.phase() == Phase.VOTE && energyLeft() > 0;
    }

    private void updateEnergy() {
        for (var bonus : HubReactorGrid.OPTIONS)
            choices[bonus.ordinal()].active = voting() && ticks >= votingUntil && grid.mine() != bonus && powerRules().percent(bonus)>0;
    }

    private void cast(Bonus b) {
        if (!voting() || ticks < votingUntil || grid.mine() == b || powerRules().percent(b)==0) return;
        votingUntil = ticks+80;
        voteNoticeUntil = 0;
        HubReactorGridNetwork.vote(new HubReactorGridNetwork.Vote(directory.current().window(),grid.round(),b));
        updateEnergy();
    }

    private void initEnergy() {
        chargeCamera.release();
        w = Math.min(558,width-12);
        h = Math.min(306,height-10);
        x = (width-w)/2;
        y = (height-h)/2;
        rail = w * 35 / 100;
        button(x+10,y+8,22,20,"‹",this::toMap,-1);
        button(x+w-32,y+8,22,20,"×",this::onClose,-1);
        int left = x+rail+17;
        for (var bonus : HubReactorGrid.OPTIONS) {
            int i = bonus.ordinal();
            int top = y+74+(h-113)*i/3, end = y+74+(h-113)*(i+1)/3;
            choices[i] = button(left,top,w-rail-27,end-top-4,bonus.title,()->cast(bonus),i);
        }
        updateEnergy();
    }

    private void renderEnergy(GuiGraphics g, int mx, int my) {
        boolean small = w < 435;
        box(g,x,y,w,h,0xff304c6c);
        box(g,x+1,y+1,w-2,h-2,0xff081222);
        label(g,"Энергосистема",x+40,y+14,TEXT,w-174,false);
        label(g,(view.demo() ? "Демо  /  " : "")+"Normal + Expert",x+w-164,y+14,BLUE,122,true);
        int left=x+10, top=y+38, cols=x+rail+17, inner=w-rail-27, bottom=y+h-43;
        int leftMs=energyLeft();
        var reading=ClientReactorCharge.read(directory,stale(),pendingIgnition(),grid,powerRules().grid(),leftMs);
        boolean live = reading.live();
        var active = live && grid.phase()==Phase.ACTIVE ? grid.counts().winner(grid.round()) : null;
        int tint = active == null ? BLUE : active.tint;
        boolean built = reading.built();
        renderCharge(g,left,top,bottom,tint,reading);
        String title = stale() ? "Связь потеряна" : !built ? "Нужен реактор" : assembling() ? "Сборка в хабе" :
                pendingIgnition() ? "Запуск реактора" : !live ? "Синхронизация" : switch (grid.phase()) {
            case VOTE -> "Голосование";
            case ACTIVE -> "Бонус активен";
            case CHARGE -> "Зарядка";
            case SKIPPED -> "Нет голосов";
        };
        label(g,title,cols+3,top+3,tint,inner-72,false);
        label(g,live ? HubReactorGrid.timer(leftMs) : "—",cols+inner-71,top+3,TEXT,68,true);
        String note;
        if (stale()) note = "Показаны последние данные";
        else if (!built) note = "Завершите сбор на обоих серверах";
        else if (assembling()) note = view.paused() ? "Сборка реактора на паузе" : "Материалы собраны. Ждём завершения сборки";
        else if (launch != null && launch.live()) note = "Дождитесь запуска реактора";
        else if (!live) note = "Обновляем состояние реактора";
        else note = switch (grid.phase()) {
            case VOTE -> (small ? "Один бонус на " : "Выберите общий бонус для всех на ")
                    + HubReactorGrid.timer(powerRules().grid().boost());
            case ACTIVE -> active == null ? "" : active.title+"  "+powerRules().amount(active)+"  ·  для всех игроков";
            case CHARGE, SKIPPED -> "До нового голосования";
        };
        label(g,note,cols+3,top+19,MUTED,inner-6,false);
        String footer = stale() || built && !pendingIgnition() ? "Ждём данные энергосистемы"
                : "Голосование откроется после запуска реактора";
        if (live) {
            if (grid.phase() == Phase.VOTE) footer = ticks < votingUntil ? "Сохраняем голос…"
                    : ticks < voteNoticeUntil ? voteNotice : grid.mine() != null ? "Можно сменить выбор до конца голосования"
                    : small ? "Нажмите на бонус" : "Нажмите на бонус  ·  Победит вариант с наибольшим числом голосов";
            else if (grid.phase()==Phase.SKIPPED) footer = "Заряд сохранён до следующего цикла";
            else footer = grid.phase()==Phase.ACTIVE ? "Бонус действует на Normal и Expert" : "Бонус завершён. Реактор накапливает заряд.";
        }
        // The mouse starts over the middle choice. Keep its description below the cards.
        Bonus hint = active;
        if (voting()) {
            for (var b : HubReactorGrid.OPTIONS) {
                Control c = choices[b.ordinal()];
                if (mx>=c.getX() && mx<c.getX()+c.getWidth() && my>=c.getY() && my<c.getY()+c.getHeight()) {
                    hint = b;
                    break;
                }
                if (c.isFocused()) hint = b;
            }
        }
        int line = bottom + (hint==null ? 16 : 9);
        if (overCharge(mx,my)) footer=small?"ЛКМ вращать · ПКМ сброс":"ЛКМ вращать  ·  Колесо масштаб  ·  ПКМ сброс";
        label(g,footer,left+1,line,MUTED,w-103,false);
        if (grid!=null) label(g,"Голосов  "+num(grid.counts().total()),x+w-100,line,TEXT,89,true);
        if (hint!=null) {
            String description = switch (hint) {
                case SPEED -> small ? "Разгон для новых операций GT" : "Разгон ускоряет новые электрические операции GT. Время округляется вверх до тика.";
                case ECONOMY -> small ? "Экономия EU для новых операций GT" : "Экономия снижает расход EU у новых операций GT. Выработка генераторов сохраняется.";
                case MINING -> small ? "Количество добычи не меняется" : "Добыча ускоряет разрушение блоков. Количество предметов и права на добычу сохраняются.";
            };
            label(g,description,left+1,bottom+23,hint.tint,w-22,false);
        }
    }

    private void renderCharge(GuiGraphics g,int left,int top,int bottom,int tint,ClientReactorCharge.Reading reading) {
        boolean collecting=!reading.built();
        int value=collecting?(reading.normal()+reading.expert())/2:reading.charge();
        box(g,left,top,rail,bottom-top,0xff10213a);
        String header=collecting?"Поставки":rail<158?"Заряд":"Заряд реактора";
        label(g,header,left+8,top+9,TEXT,rail-50,false);
        label(g,collecting?pct(value):reading.live()?pct(value+50):"—",left+rail-45,top+9,tint,37,true);
        bar(g,left+8,top+24,rail-16,3,value,tint);
        long elapsed=Util.getMillis()-started;
        chargeCamera.orbit(elapsed);
        preview.draw(g,left+2,top+32,rail-4,bottom-top-58,HubReactorAurora.preview(),
                blueprintMask(reading.normal(),reading.expert()),NO_DRONES,chargeCamera.yaw(),chargeCamera.pitch(),
                chargeCamera.zoom(),elapsed,false,0,null,reading);
        boolean compact=rail<160;
        String normal=collecting?(compact?"N ":"Normal ")+pct(reading.normal()):"Normal";
        String expert=collecting?(compact?"E ":"Expert ")+pct(reading.expert()):"Expert";
        label(g,normal,left+7,bottom-16,BLUE,rail/2-8,false);
        label(g,expert,left+rail/2+1,bottom-16,GOLD,rail/2-8,true);
        if (!collecting && grid!=null) {
            String cycle="Цикл "+(grid.round()+1);
            int space=font.width(Component.literal(cycle).withStyle(ClientHubTabFonts.body()));
            if (space<=rail-86) label(g,cycle,left+(rail-space)/2,bottom-16,MUTED,space,false);
        }
    }

    private void energyChoice(GuiGraphics g, Bonus b, int left, int top, int wide, int high, boolean hover) {
        boolean mine = grid!=null && grid.mine()==b;
        boolean winner = grid!=null && grid.phase()==Phase.ACTIVE && energyLeft()>0 && !stale()
                && grid.counts().winner(grid.round())==b;
        int accent = b.tint;
        boolean highlight = winner || mine && voting();
        int bg = highlight ? 0xff163450 : hover ? 0xff19314e : 0xff10213a;
        box(g,left,top,wide,high,highlight ? accent : bg);
        if (highlight) box(g,left+1,top+1,wide-2,high-2,bg);
        int all = grid==null ? 0 : grid.counts().total();
        int n = grid==null ? 0 : grid.counts().forBonus(b);
        int ratio = all==0 ? 0 : (int)(10000L*n/all);
        boolean compact = wide<235 || high<46;
        int a = left+9, y0 = top+(high-(compact ? 30 : 36))/2;
        if (!compact) {
            g.renderItem(switch (b) {
                case SPEED -> Items.CLOCK.getDefaultInstance();
                case ECONOMY -> Items.REDSTONE.getDefaultInstance();
                case MINING -> Items.DIAMOND_PICKAXE.getDefaultInstance();
            },a+1,y0+4);
            a+=25;
        }
        int end = left+wide-9;
        label(g,b.title+"  "+powerRules().amount(b),a,y0,TEXT,end-a-62,false);
        label(g,winner ? "Активен" : mine ? "Мой голос" : pct(ratio+50),end-64,y0,accent,64,true);
        label(g,b.description,a,y0+(compact?11:14),MUTED,end-a-34,false);
        label(g,num(n),end-32,y0+(compact?11:14),TEXT,32,true);
        bar(g,a,y0+(compact?24:30),end-a,3,ratio,accent);
    }

    private boolean expeditionsAvailable() {
        return HubReactorExpedition.enabled() && HubReactorExpeditionNetwork.supported(connection);
    }

    private void openExpedition() {
        if (!expeditionsAvailable()) return;
        expedition=true;
        bill=energy=false;
        cargoIndex=flightWait=until=0;
        if (loading() && view.side()>=0)
            for (int i=0;i<mission.size();i++) if (mission.remaining(view.demo(),view.side(),i)>0) { cargoIndex=i; break; }
        cargoFirst=cargoIndex/3*3;
        rebuildWidgets();
    }

    private boolean loading() { return mission!=null && mission.phase()==HubReactorExpedition.Phase.LOAD; }
    private int flightLeft() {
        return mission==null ? 0 : (int)Math.max(0,mission.left()-(Util.getMillis()-missionReceived));
    }

    private void initFlight() {
        w=Math.min(570,width-12);
        h=Math.min(312,height-10);
        x=(width-w)/2;
        y=(height-h)/2;
        rail=w*38/100;
        button(x+10,y+8,22,20,"‹",this::toMap,-1);
        button(x+w-32,y+8,22,20,"×",this::onClose,-1);
        int left=x+rail+17;
        java.util.Arrays.fill(flightRows,null);
        if (loading() && mission.size()>3) pageButton(left,y+42,cargoFirst,3,mission.size(),()->scrollMaterials(1));
        for (int i=0;i<3;i++) {
            int k=loading()?cargoFirst+i:i, top=y+62+(h-107)*i/3, end=y+62+(h-107)*(i+1)/3;
            if (loading() && k>=mission.size()) break;
            var route=HubReactorExpedition.ROUTES.get(i);
            String name=loading()?name(routeRules().bill(mission.route()).get(k)):route.title;
            flightRows[i]=button(left,top,w-rail-27,end-top-4,name,()->chooseFlight(k),k);
            if (loading()) flightRows[i].setTooltip(Tooltip.create(Component.literal(description(routeRules().bill(mission.route()).get(k)))));
            else if (mission==null || mission.route()==null) {
                var supplies=routeRules().bill(route);
                flightRows[i].setTooltip(Tooltip.create(Component.literal(supplies.stream()
                        .map(m->name(m)+"  "+num(m.normal())+" / "+num(m.expert())).collect(java.util.stream.Collectors.joining("\n")))));
            }
        }
        updateFlight();
    }

    private void updateFlight() {
        boolean ready=mission!=null && !stale() && ticks>=flightWait;
        for (int i=0;i<3;i++) if (flightRows[i]!=null) flightRows[i].active=loading() || ready && mission.route()==null && flightLeft()>0
                && mission.mine()!=HubReactorExpedition.ROUTES.get(i) && routeRules().percent(HubReactorExpedition.ROUTES.get(i))>0;
    }

    private void chooseFlight(int i) {
        if (mission==null || !expeditionsAvailable()) return;
        if (loading() && i>=0) {
            cargoIndex=i;
            until=0;
        } else {
            if (i<0 || stale() || ticks<flightWait || !flightRows[i].active) return;
            flightWait=ticks+12;
            HubReactorExpeditionNetwork.request(new HubReactorExpeditionNetwork.Request(
                    view.window(),mission.mission(),view.sequence(),i,0));
        }
        updateFlight();
    }

    private String flightNote(Route route) {
        if (stale()) return "Нет свежих данных. Открой /project заново.";
        if (ticks<until) return notice;
        if (mission==null) return view.project().ordinal()<1 || view.project()==HubReactorChain.GATE && view.overall()<10000
                ? "Сначала постройте орбитальные врата" : "Синхронизация с хабом…";
        return switch(mission.phase()) {
            case VOTE -> mission.mine()==null ? "Нажми на маршрут, чтобы проголосовать"
                    : "Твой выбор · "+mission.mine().title+"   /   Голос можно изменить";
            case LOAD -> view.side()<0 ? "Сдача груза доступна на Normal и Expert" :
                    !view.blocked().isBlank() ? view.blocked() :
                    mission.remaining(view.demo(),view.side(),cargoIndex)==0 ? "Квота закрыта" :
                    "Груз экспедиции отправляется через «Зенит»";
            case OUTBOUND, RETURN -> "После возвращения   /   "+routeRules().effect(route);
            case REWARD -> "Normal + Expert   /   "+routeRules().effect(route);
        };
    }

    private void renderFlight(GuiGraphics g,int mx,int my) {
        boolean vote=mission==null || mission.route()==null;
        Route route=vote ? mission==null || mission.mine()==null ? Route.HELIOS : mission.mine() : mission.route();
        if (vote) for (int i=0;i<3;i++)
            if (flightRows[i].isMouseOver(mx,my)) route=HubReactorExpedition.ROUTES.get(i);
        int color=route.tint, left=x+rail+17, wide=w-rail-27, bottom=y+h-49;
        int remain=flightLeft();
        boolean shortView=w<400;
        box(g,x,y,w,h,0xff375274);
        box(g,x+1,y+1,w-2,h-2,0xff081223);
        label(g,"Экспедиции"+(mission==null?"":"   /   №"+(mission.round()+1)),x+40,y+14,TEXT,w-180,false);
        String node=view.side()<0?"Хаб":view.side()==0?"Normal":"Expert";
        label(g,(view.demo()?"Демо   /   ":"")+node,x+w-137,y+14,view.side()==1?GOLD:BLUE,98,true);
        g.fill(x+10,y+34,x+w-10,y+35,BORDER);
        box(g,x+10,y+43,rail,bottom-y-43,0xff11223b);
        label(g,route.title,x+18,y+52,color,rail-16,false);
        if (!shortView) label(g,loading()?routeRules().effect(route):route.destination,x+18,y+67,MUTED,rail-16,false);
        int top=y+(shortView?68:83);
        var timing=routeRules().flight();
        boolean inbound=mission!=null && mission.phase()==HubReactorExpedition.Phase.RETURN;
        boolean reward=mission!=null && mission.phase()==HubReactorExpedition.Phase.REWARD;
        float portion=vote || loading() || reward ? 0 : inbound ? remain/(float)timing.leg() : 1-remain/(float)timing.leg();
        ClientHubReactorAtlas.flight(g,route,x+11,top,rail-2,bottom-top-25,(Util.getMillis()-started)/1000f,portion,inbound);
        String duration=HubReactorGrid.timer(timing.reward());
        String foot=shortView ? loading() ? routeRules().effect(route) : "Бонус "+duration : "Действие бонуса   "+duration;
        label(g,foot,x+17,bottom-16,MUTED,rail-14,false);
        String heading=mission==null?"Маршруты":mission.phase().title;
        if (!loading() || mission.size()<=3) label(g,heading,left,y+47,stale()?MUTED:TEXT,wide-60,false);
        String stat=mission==null?"":loading()? "Ещё "+mission.missing(view.demo()) : HubReactorGrid.timer(remain);
        label(g,stat,left+wide-60,y+47,reward?GREEN:color,60,true);
        label(g,flightNote(route),x+12,y+h-27,ticks<until?GREEN:TEXT,w-24,false);
    }

    private void flightRow(GuiGraphics g,int i,int l,int top,int wide,int high,boolean over) {
        boolean vote=mission==null || mission.route()==null;
        var route=vote?HubReactorExpedition.ROUTES.get(i):mission.route();
        boolean chosen=vote ? mission!=null && mission.mine()==route : loading() && cargoIndex==i;
        int color=route.tint, middle=top+high/2;
        box(g,l,top,wide,high,chosen ? color : over ? 0xff5484ac : BORDER);
        box(g,l+1,top+1,wide-2,high-2,chosen ? 0xff193352 : over ? 0xff172d49 : 0xff101f36);
        if (vote) {
            int count=mission==null ? 0 : mission.votes().get(i);
            String n=mission==null?"":wide<210?count+" / "+mission.totalVotes():"Голосов  "+count;
            label(g,route.title+(chosen?"  •":""),l+8,middle-12,color,wide-79,false);
            label(g,n,l+wide-78,middle-12,chosen?TEXT:MUTED,70,true);
            boolean showCargo=wide>=288 && high>=52;
            label(g,routeRules().effect(route),l+8,middle+1,TEXT,wide-(showCargo?147:16),false);
            if (showCargo) {
                for (int k=0;k<Math.min(3,routeRules().bill(route).size());k++) {
                    var supply=routeRules().bill(route).get(k);
                    int at=l+wide-138+k*44;
                    ClientHubReactorCatalog.draw(g,supply.id(),icon(supply),at,middle-3);
                    int normal=routeRules().cargo(route,k,0), expert=routeRules().cargo(route,k,1);
                    int side=view.side()<0 ? 0 : view.side();
                    quantity(g,""+(side==0?normal:expert),at+17,middle+1,normal==expert?MUTED:side==0?BLUE:GOLD,25);
                }
            }
            bar(g,l+8,top+high-5,wide-16,2,mission==null || mission.totalVotes()==0?0:
                    (int)(10000L*count/mission.totalVotes()),color);
        } else if (loading()) {
            var mat=routeRules().bill(route).get(i);
            ClientHubReactorCatalog.draw(g,mat.id(),icon(mat),l+6,middle-8);
            label(g,name(mat),l+28,middle-13,TEXT,wide-32,false);
            for (int side=0;side<2;side++) {
                int goal=routeRules().cargo(route,i,side);
                int units=mission.amount(side,i), col=(wide-32)/2, at=l+28+side*col;
                String prefix=wide<245 ? (side==0?"N ":"E ") : (side==0?"Normal  ":"Expert  ");
                int tint=side==0?BLUE:GOLD;
                quantity(g,prefix+units+"/"+goal,at,middle,tint,col-4);
                bar(g,at,top+high-5,col-6,2,(int)(units*10000L/goal),tint);
            }
        } else {
            var timing=routeRules().flight();
            int step=mission.phase().ordinal()-HubReactorExpedition.Phase.OUTBOUND.ordinal();
            int length=i==2?timing.reward():timing.leg();
            int fraction=i<step?10000:i>step?0:(int)(10000L*(length-Math.min(length,flightLeft()))/length);
            if (i==2 && step==2) fraction=10000-fraction;
            String name=i==0?"Перелёт":i==1?"Возвращение":step==2?"Осталось":"Бонус";
            String desc=i==0?"Врата  →  "+route.title:i==1?route.title+"  →  Врата":routeRules().effect(route);
            label(g,name,l+8,middle-12,i==step?color:TEXT,wide-61,false);
            label(g,i<step?"Готово":i>step?HubReactorGrid.timer(length):pct(fraction),l+wide-60,middle-12,i<step?GREEN:MUTED,52,true);
            label(g,desc,l+8,middle+1,MUTED,wide-16,false);
            bar(g,l+8,top+high-5,wide-16,2,fraction,i<step?GREEN:color);
        }
    }

    private int gridWidth() { return w<450 ? 62 : 107; }
    private int flightWidth() { return w<450 ? 76 : 90; }
    private int logisticsWidth() { return w<450 ? 62 : 83; }
    private int guideWidth() { return w<450 ? 23 : 76; }
    private boolean logisticsAvailable() {
        return directory!=null && directory.started() && HubReactorDispatchNetwork.supported(connection);
    }

    // The map shows a design milestone. Only Logistics uses the hub's live mask and drone targets.
    private java.util.BitSet blueprintMask(int normal,int expert) {
        if (normal!=previewNormal || expert!=previewExpert) {
            var parts=HubReactorAurora.preview();
            previewNormal=normal;
            previewExpert=expert;
            previewBlocks.clear();
            for (int i=0;i<parts.size();i++) if (parts.get(i).earned(normal,expert)) previewBlocks.set(i);
        }
        return previewBlocks;
    }

    private void drawBlueprint(GuiGraphics g,int l,int top,int width,int height,int normal,int expert,boolean lit) {
        long elapsed=Util.getMillis()-started;
        float yaw=(float)(-26*Math.cos(elapsed*.00022));
        preview.draw(g,l,top,width,height,HubReactorAurora.preview(),blueprintMask(normal,expert),NO_DRONES,yaw,15,1.1f,elapsed,lit);
    }

    private int displayedPhase() {
        return previewPhase>=0 ? previewPhase : Math.min(view.phase(),HubReactorPhase.ALL.size()-1);
    }

    private String phaseStatus(int index) {
        if (stale()) return "Нет связи";
        if (!directory.started()) return "Ожидает запуска";
        if (index<view.phase()) return "Поставки завершены";
        if (index>view.phase()) return "После "+HubReactorPhase.ALL.get(index-1).tier;
        if (view.paused()) return "Пауза";
        if (view.phaseProgress(index,0)==10000) return "Ждём Expert";
        if (view.phaseProgress(index,1)==10000) return "Ждём Normal";
        return "Приём грузов";
    }

    private String phaseCargo(int index) {
        int rows=0,liquids=0,max=-1,min=HubReactorPhase.ALL.size();
        for (var m:materials()) if (m.phase().ordinal()==index) {
            rows++;
            if (m.resonance()) continue; // Shared hub objective, never a LuV shipment.
            if (m.liquid()) liquids++;
            if (m.minTier()>=0) min=Math.min(min,m.minTier());
            max=Math.max(max,m.minTier());
        }
        String scope="Позиций  "+rows+(liquids==0?"":"   ·   Жидкостей  "+liquids);
        if (max<0) return scope;
        return "«Зенит»  "+HubReactorPhase.ALL.get(min).tier+(max==min?"":" – "+HubReactorPhase.ALL.get(max).tier)+"   ·   "+scope;
    }

    private String phaseTip(HubReactorPhase phase) {
        var text=new StringBuilder(phase.label());
        for (var m:materials()) if (m.phase()==phase) {
            text.append("\n");
            if (m.resonance()) text.append("Хаб   ·   ");
            else if (m.minTier()>=0) text.append(HubReactorPhase.ALL.get(m.minTier()).tier).append("   ·   ");
            text.append(name(m));
        }
        return text.toString();
    }

    private void phaseButton(GuiGraphics g,int i,int l,int top,int wide,int high,boolean over) {
        var phase=HubReactorPhase.ALL.get(i);
        boolean chosen=i==displayedPhase();
        int color=i<view.phase()?GREEN:i==view.phase()?BLUE:MUTED;
        int mid=top+high/2, bx=l+6;
        if (i>0) g.fill(l+1,top-3,l+2,mid,i<=view.phase()?GREEN:BORDER);
        if (i+1<HubReactorPhase.ALL.size()) g.fill(l+1,mid,l+2,top+high,i<view.phase()?GREEN:BORDER);
        box(g,l-1,mid-2,5,5,color);
        box(g,bx,top,wide-6,high,chosen ? color : over ? 0xff2b5071 : 0xff10213a);
        if (chosen) box(g,bx+1,top+1,wide-8,high-2,0xff163557);
        label(g,phase.tier,bx+5,mid-4,color,27,false);
        if (wide<80) return;
        label(g,phase.title,bx+36,mid-4,i<=view.phase() || chosen ? TEXT : MUTED,wide-48,false);
        if (high>=19) for (int side=0;side<2;side++) {
            int half=(wide-48)/2;
            bar(g,bx+36+half*side,top+high-5,half-2,2,view.phaseProgress(i,side),side==0?BLUE:GOLD);
        }
    }

    private void initMap() {
        w = Math.min(570,width-12);
        h = Math.min(324,height-10);
        x = (width-w)/2;
        y = (height-h)/2;
        rail = w >= 450 ? Math.min(217,w*39/100) : 43;
        boolean single=HubReactorChain.reactorOnly() && view.project()==HubReactorChain.REACTOR;
        int n = view.phased()?HubReactorPhase.ALL.size():HubReactorChain.ALL.size();
        button(x+w-30,y+7,21,20,"×",this::onClose,-1);
        int end=x+w-36;
        button(end-guideWidth(),y+7,guideWidth(),20,w<450?"i":"Терминал",
                () -> Minecraft.getInstance().setScreen(new ClientHubGuide(this)), -1)
                .setTooltip(Tooltip.create(Component.literal("Бортовой терминал · Обучение")));
        end-=guideWidth()+5;
        if (HubReactorGridNetwork.supported(connection)) {
            button(end-gridWidth(),y+7,gridWidth(),20,w<450?"Энергия":"Энергосистема",this::openEnergy,-1);
            end-=gridWidth()+5;
        }
        if (logisticsAvailable()) {
            button(end-logisticsWidth(),y+7,logisticsWidth(),20,"Логистика",()->
                    Minecraft.getInstance().setScreen(new ClientHubLogistics(this,connection,directory.current().window())),-1);
            end-=logisticsWidth()+5;
        }
        if (expeditionsAvailable())
            button(end-flightWidth(),y+7,flightWidth(),20,"Экспедиции",this::openExpedition,-1);
        if (view.phased()) for (var phase:HubReactorPhase.ALL) {
            int i=phase.ordinal();
            int top=y+36+(h-42)*i/n, bottom=y+36+(h-42)*(i+1)/n-3;
            var cell=button(x+10,top,rail,bottom-top,phase.label(),()->{
                if (displayedPhase()==i) openStage(null);
                else {
                    previewPhase=i==view.phase()?-1:i;
                    if (bill) { billFirst=0; rebuildWidgets(); }
                }
            },-30-i);
            cell.setTooltip(Tooltip.create(Component.literal(phaseTip(phase))));
        } else for (HubReactorChain stage : HubReactorChain.ALL) {
            if (single && stage!=HubReactorChain.REACTOR) continue;
            int i = stage.ordinal();
            int top = y+36+(h-42)*i/n, bottom = y+36+(h-42)*(i+1)/n-4;
            var cell = button(x+10,top,rail,bottom-top,stage.title,()->selectStage(stage),-10-i);
            if (rail < 80 || font.width(Component.literal(stage.title).withStyle(ClientHubTabFonts.body()))>rail-53)
                cell.setTooltip(Tooltip.create(Component.literal(stage.title)));
        }
        int left = x+rail+18, area = w-rail-28, by = y+h-34;
        if (hasLaunch()) watch = button(left+area-119,y+46,112,23,launch.action(),this::watch,-2);
        if (directory.detail(focus) == null) {
            int count=previewBill().size();
            boolean more=bill && count>5;
            if (more) pageButton(left+area-55,by+4,billFirst,5,count,()->scrollMaterials(1));
            button(left,by,area-(more?60:0),24,bill ? "К модели" : "План поставок",()->{billFirst=0;bill = !bill; rebuildWidgets();},-1);
        } else {
            int step = (area+4)*29/100;
            button(left,by,step-4,24,"Мой вклад",()->openStage(Tab.MINE),-1);
            button(left+step,by,step-4,24,"Рейтинг",()->openStage(Tab.PLAYERS),-1);
            button(left+2*step,by,area-2*step,24,view.phased()?"Смета этапа":area<275 ? "Открыть" : "Открыть проект",()->openStage(null),-2);
        }
    }

    static String purpose(HubReactorChain stage) {
        return stage==HubReactorChain.SHIPYARD && !HubReactorExpedition.enabled()
                ? "Сборка грузового флота" : stage.purpose;
    }

    private String stateText(HubReactorChain stage) {
        if (stale()) return "Нет связи";
        if (assembling()) {
            if (stage == HubReactorChain.REACTOR) return view.paused() ? "Монтаж на паузе" : "Ждём сборку";
            if (stage == HubReactorChain.GATE) return "После запуска реактора";
        }
        if (launch != null && launch.live()) {
            if (stage == HubReactorChain.REACTOR) return launch.status();
            if (stage == HubReactorChain.GATE) return "После запуска реактора";
        }
        return switch (directory.state(stage)) {
            case COMPLETE -> "Завершён";
            case COLLECTING -> "Сбор  ·  "+pct(view.overall());
            case PAUSED -> "Пауза  ·  "+pct(view.overall());
            case READY -> "Ожидает запуска";
            case LOCKED -> "Закрыт";
        };
    }

    private int stateColor(HubReactorChain stage) {
        if (stale()) return GOLD;
        if (pendingIgnition() && stage == HubReactorChain.REACTOR) return GOLD;
        if (pendingIgnition() && stage == HubReactorChain.GATE) return MUTED;
        return switch (directory.state(stage)) {
            case COMPLETE -> GREEN;
            case COLLECTING -> BLUE;
            case READY, PAUSED -> GOLD;
            case LOCKED -> 0xff8497b2;
        };
    }

    private void stageButton(GuiGraphics g, HubReactorChain stage, int l, int top, int wide, int high, boolean over) {
        boolean chosen = focus == stage;
        boolean locked = directory.state(stage)==HubReactorChain.State.LOCKED;
        int tint = stateColor(stage), mid = top+high/2, bx = l+6;
        int bg = chosen ? 0xff163557 : over ? 0xff172c46 : locked ? 0xff0d192b : 0xff10213a;
        if (stage.previous()!=null) g.fill(l+1,top-5,l+2,mid,locked?BORDER:tint);
        if (stage.next()!=null && !HubReactorChain.reactorOnly()) g.fill(l+1,mid,l+2,top+high,
                directory.state(stage)==HubReactorChain.State.COMPLETE && !pendingIgnition() ? GREEN:BORDER);
        box(g,l-1,mid-3,5,6,tint);
        box(g,bx,top,wide-6,high,chosen ? stage.tint : bg);
        if (chosen) box(g,bx+1,top+1,wide-8,high-2,bg);
        int size = Math.min(31,high-6);
        ClientHubReactorAtlas.icon(g,stage,bx+18,mid,size,locked&&!chosen&&!over);
        if (wide < 80) return;
        label(g,stage.title,bx+37,mid-10,locked&&!chosen?MUTED:TEXT,wide-49,false);
        label(g,stateText(stage),bx+37,mid+2,tint,wide-49,false);
    }

    private void renderMap(GuiGraphics g) {
        box(g,x,y,w,h,0xff304c6c);
        box(g,x+1,y+1,w-2,h-2,0xff081222);
        heading(g,y);
        int l = x+rail+18, area = w-rail-28, top = y+36, base = y+h-40;
        int right = l+area;
        boolean small = h<273;
        int index=view.phased()?displayedPhase():-1;
        int n = index>=0?index+1:focus.ordinal()+1;
        var state = directory.state(focus);
        boolean funded = state == HubReactorChain.State.COMPLETE;
        boolean opened = directory.started() && focus.ordinal()<=view.project().ordinal();
        int a = funded?10000:opened?view.progress(0):0, b = funded?10000:opened?view.progress(1):0;
        int meter = base-(opened?36:31);
        box(g,l,top,area,base-top,0xff101f36);
        if (!hasLaunch()) label(g,index>=0?"АВРОРА  ·  "+n+"/9":HubReactorChain.reactorOnly()?"ПРОЕКТ":"ЭТАП  0"+n,l+10,top+9,focus.tint,Math.max(30,Math.min(96,area-160)),false);
        if (!hasLaunch())
            label(g,index>=0 && !assembling() ? phaseStatus(index) : stale() || !opened ? stateText(focus) : stateText(focus)+(funded?"  ·  100%":""),
                    right-152,top+9,stateColor(focus),142,true);
        else label(g,stateText(focus),l+10,top+9,stateColor(focus),area-133,false);
        var name = Component.literal(index>=0?HubReactorPhase.ALL.get(index).label():focus.title).withStyle(ClientHubTabFonts.heading());
        float scale = Math.min(small?1.18f:1.55f,(area-(hasLaunch()?134f:20f))/font.width(name));
        g.pose().pushPose();
        g.pose().translate(l+10,top+22,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,name,0,0,TEXT,false);
        g.pose().popPose();
        int upper = top+(small?37:42);
        if (bill) {
            var rows=previewBill();
            for (int i=0;i<5 && billFirst+i<rows.size();i++) {
                var mat=rows.get(billFirst+i);
                int row = upper+(meter-upper)*i/5, hh = (meter-upper)/5;
                box(g,l+7,row,area-14,hh-1,0xff0a172b);
                int col=Math.min(71,area/4);
                String prefix=mat.resonance() || mat.minTier()<0?"":HubReactorPhase.ALL.get(mat.minTier()).tier+" · ";
                label(g,prefix+name(mat),l+13,row+hh/2-4,TEXT,area-2*col-26,false);
                if (mat.resonance()) quantity(g,"Хаб   "+num(mat.normal()),right-12-2*col,row+hh/2-4,0xffe6b6ff,2*col-3);
                else for (int side=0;side<2;side++) quantity(g,num(mat.goal(side)),
                        right-12-(2-side)*col,row+hh/2-4,side==0?BLUE:GOLD,col-3);
            }
            label(g,"Normal  /  Expert",l+10,meter+8,MUTED,area-20,false);
            return;
        }
        int bottom = meter-(small ? 0 : h<310 ? 17 : 30);
        if (index>=0) {
            int goal=HubReactorPhase.boundary(n);
            drawBlueprint(g,l+1,upper,area-2,bottom-upper,goal,goal,goal==10000);
            label(g,"Чертёж  "+n+" / 9",l+9,upper+7,MUTED,76,false);
        } else ClientHubReactorAtlas.scene(g,focus,l+1,upper,area-2,bottom-upper,a,b,(Util.getMillis()-started)/1000f,ignition());
        if (!small) {
            if (h>=310 && area>=280) {
                String description = focus==HubReactorChain.REACTOR && assembling()
                        ? "Материалы собраны. Дроны завершат сборку в хабе, затем начнётся запуск и откроется голосование."
                        : index>=0 ? phaseCargo(index) : focus.description;
                var lines = font.split(Component.literal(description).withStyle(ClientHubTabFonts.body()),area-20);
                for (int i=0;i<Math.min(lines.size(),2);i++)
                    g.drawString(font,lines.get(i),l+10,bottom+4+11*i,MUTED,false);
            } else label(g,index>=0 ? phaseCargo(index) : purpose(focus),l+10,(bottom+meter)/2-4,MUTED,area-20,false);
        }
        if (opened) {
            for (int i=0;i<2;i++) {
                int wide=(area-34)/2, pos=l+10+(wide+14)*i;
                int value=index>=0 ? view.phaseProgress(index,i) : i==0?a:b, color=i==0?BLUE:GOLD;
                label(g,i==0?"Normal":"Expert",pos,meter+6,color,wide-37,false);
                label(g,pct(value),pos+wide-37,meter+6,TEXT,37,true);
                bar(g,pos,meter+20,wide,4,value,color);
            }
        } else {
            String hint = focus==HubReactorChain.GATE && assembling() ? "Ждём сборку реактора в хабе"
                    : focus==HubReactorChain.GATE && launch!=null && launch.live() ? "Сейчас · "+launch.status()
                    : state==HubReactorChain.State.READY ? "Сбор откроет администрация хаба"
                    : "Сначала · "+focus.previous().title;
            label(g,hint,l+10,meter+10,stale()?MUTED:stateColor(focus),area-20,false);
        }
    }

    private void show(Tab tab, int scope, int page) {
        Query target = tab == null ? null : new Query(view.window(), tab, scope, page);
        if (java.util.Objects.equals(target, query)) return;
        query = target;
        stats = null;
        statsReceived = ticks;
        rebuildWidgets();
        if (query != null) HubReactorNetwork.request(query);
    }

    private void navigation() {
        String[] labels = {view.project()==HubReactorChain.REACTOR?"Реактор":"Материалы", "Мой вклад", "Игроки", "Команды"};
        Tab[] tabs = {null, Tab.MINE, Tab.PLAYERS, Tab.TEAMS};
        Tab active = query == null ? null : query.tab() == Tab.HISTORY ? Tab.MINE : query.tab();
        for (int i = 0; i < tabs.length; i++) {
            Tab target = tabs[i];
            int left = x+10+(w-16)*i/4, right = x+10+(w-16)*(i+1)/4-4;
            int scope = query != null && (target == Tab.PLAYERS || target == Tab.TEAMS)
                    ? query.scope() : HubReactorScores.BOTH;
            button(left,y+8,right-left,22,labels[i],() -> show(target,scope,0),active == target ? -4 : -3);
        }
    }

    private void statsControls() {
        int edge = x+w-10, by = y+h-32;
        Tab tab = query.tab();
        if (tab == Tab.MINE) {
            if (view.phased()) {
                int left=edge-(visibleRows.size()>5?216:155);
                button(left,by+2,20,18,"‹",()->changePhase(-1),-1).active=displayedPhase()>0;
                button(left+23,by+2,20,18,"›",()->changePhase(1),-1).active=displayedPhase()+1<HubReactorPhase.ALL.size();
            }
            if (visibleRows.size()>5) pageButton(edge-167,by+3,first,5,visibleRows.size(),()->scrollMaterials(1));
            button(edge-105,by,105,22,"Мои поставки",() -> show(Tab.HISTORY,HubReactorScores.BOTH,0),-2);
            return;
        }
        if (tab == Tab.HISTORY) {
            button(x+10,by,99,22,"‹  Мой вклад",() -> show(Tab.MINE,HubReactorScores.BOTH,0),-1);
        } else {
            int bw = w < 388 ? 52 : 66;
            for (int i = 0; i < 3; i++) {
                int scope = (i+2)%3;
                button(edge-(3-i)*bw+2,y+39,bw-2,21,scope == 2 ? "Общий" : scope == 0 ? "Normal" : "Expert",
                        () -> show(tab,scope,0),query.scope() == scope ? -4 : -3);
            }
        }
        previous = button(edge-110,by,24,22,"‹",() -> flip(-1),-1);
        next = button(edge-24,by,24,22,"›",() -> flip(1),-1);
    }

    private void flip(int step) {
        if (query != null && previous != null && (step < 0 ? previous.active : next.active))
            show(query.tab(),query.scope(),query.page()+step);
    }

    private boolean overCharge(double mx,double my) {
        return energy && mx>=x+12 && mx<x+rail+8 && my>=y+70 && my<y+h-69;
    }

    @Override public boolean mouseClicked(double mx,double my,int key) {
        if (overCharge(mx,my) && (key==0 || key==1)) {
            if (key==0) chargeCamera.grab();
            else chargeCamera.reset();
            return true;
        }
        return super.mouseClicked(mx,my,key);
    }

    @Override public boolean mouseDragged(double mx,double my,int key,double dx,double dy) {
        if (energy && key==0 && chargeCamera.drag(dx,dy)) return true;
        return super.mouseDragged(mx,my,key,dx,dy);
    }

    @Override public boolean mouseReleased(double mx,double my,int key) {
        if (key==0) chargeCamera.release();
        return super.mouseReleased(mx,my,key);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dy) {
        if (dy!=0 && overCharge(mx,my)) {
            chargeCamera.scroll(dy);
            return true;
        }
        if (previous != null && dy != 0 && mx >= x && mx < x+w && my >= y && my < y+h) {
            flip(dy > 0 ? -1 : 1);
            return true;
        }
        if (dy!=0 && mx>=x && mx<x+w && my>=y && my<y+h && scrollMaterials(dy>0?-1:1)) return true;
        return super.mouseScrolled(mx,my,dy);
    }

    private static String num(int n) {
        return n < 1000 ? Integer.toString(n) : num(n/1000) + " " + Integer.toString(n%1000+1000).substring(1);
    }

    private static String share(int points) {
        return java.math.BigDecimal.valueOf(points,3).stripTrailingZeros().toPlainString().replace('.',',') + "%";
    }

    private void summary(GuiGraphics g, int index, String title, String value, int color) {
        int l = x+10+(w-16)*index/3, wide = (w-16)/3-4;
        box(g,l,y+39,wide,31,0xff122541);
        label(g,title,l+7,y+44,MUTED,wide-14,false);
        label(g,value,l+7,y+57,color,wide-14,false);
    }

    private void renderStats(GuiGraphics g, int mx, int my) {
        int left = x+10, edge = x+w-10, footer = y+h-25;
        boolean small = w < 388;
        Tab tab = query.tab();
        int scope = query.scope();
        String tooltip = "";
        if (stats == null) {
            label(g,stale() || ticks-statsReceived > 120 ? "Нет данных. Повторяем запрос…" : "Загрузка…",
                    left+6,y+h/2,MUTED,w-32,false);
            return;
        }
        int score = stats.scores().total(scope);
        String place = stats.place() > 0 ? "#" + stats.place() : "—";
        boolean mine = tab == Tab.MINE, history = tab == Tab.HISTORY, teams = tab == Tab.TEAMS;
        int header = y + (mine ? 76 : 66);
        int start = header+12;
        int stride = (y+h-37-start)/5;
        int col = small ? 49 : 68;
        int end = edge-8;
        if (mine) {
            summary(g,0,"Место",place,BLUE);
            summary(g,1,"Очки",num(score),GOLD);
            summary(g,2,small ? "Доля" : "Доля проекта",share(score),GREEN);
            int space=w-(view.phased() && visibleRows.size()>5 ? 243 : 192);
            label(g,(space<170 ? "Поставок  " : "Принято поставок  ")+num(stats.deliveries()),left+4,footer,TEXT,space,false);
        } else if (history) {
            label(g,"Мои поставки  ·  "+num(stats.count()),left+4,y+46,TEXT,w-28,false);
        } else {
            label(g,(teams ? "Команд  " : "Игроков  ")+num(stats.count()),left+4,y+46,TEXT,w-(small?185:230),false);
            String foot = teams ? (small ? "Подсветка · ваш вклад" : "Подсвечены команды, которым вы помогли")
                    : "Вы  "+place+"   ·   "+num(score)+" очк.";
            label(g,foot,left+4,footer,MUTED,w-138,false);
        }
        if (previous != null) {
            var page = Component.literal((query.page()+1)+" / "+stats.pages()).withStyle(ClientHubTabFonts.body());
            g.drawString(font,page,edge-55-font.width(page)/2,footer,TEXT,false);
        }
        if (history) {
            label(g,"Время МСК",left+7,header,MUTED,66,false);
            label(g,"Сервер",left+76,header,MUTED,44,false);
            label(g,"Материал",left+121,header,MUTED,w-185,false);
        } else {
            label(g,mine ? "Материал" : teams ? "Команда" : "Игрок",left+(mine?7:34),header,MUTED,w-3*col-64,false);
            if (teams || scope != HubReactorScores.BOTH) {
                if (teams) label(g,"Сервер",end-3*col,header,MUTED,col,true);
                label(g,small ? "Доля" : "Доля проекта",end-2*col,header,MUTED,col,true);
            } else {
                label(g,"Normal",end-3*col,header,BLUE,col,true);
                label(g,"Expert",end-2*col,header,GOLD,col,true);
            }
        }
        label(g,"Очки",end-col,header,MUTED,col,true);
        if (!mine && stats.count()==0) {
            String msg = history ? "У вас пока нет принятых поставок." : teams
                    ? "Пока нет поставок от команд FTB Teams." : "Пока нет принятых поставок.";
            label(g,msg,left+6,start+stride*2,MUTED,w-32,false);
            if (teams) label(g,small ? "Учитываются только новые сдачи в команде." :
                    "Здесь учитываются только новые поставки в составе команды.",left+6,start+stride*2+14,MUTED,w-32,false);
        }
        for (int i=0;i<5;i++) {
            int top = start+i*stride, mid = top+(stride-2)/2, baseline = mid-4;
            boolean over = mx>=left && mx<edge && my>=top && my<top+stride-2;
            if (mine) {
                if (first+i>=visibleRows.size()) break;
                int index=visibleRows.get(first+i);
                if (index>=stats.materials().size()) break;
                var mat=materials().get(index);
                Counts v=stats.materials().get(index);
                box(g,left,top,w-20,stride-2,over?0xff1a3353:0xff111f36);
                int pad = stride>=19 ? 27 : 6;
                if (pad>6 && !icon(mat).isEmpty()) ClientHubReactorCatalog.draw(g,mat.id(),icon(mat),left+6,mid-8);
                label(g,name(mat),left+pad,baseline,TEXT,w-32-3*col-pad,false);
                if (mat.resonance()) {
                    label(g,"Хаб  ·  "+num(v.normal()),end-3*col,baseline,0xffd0adff,3*col,true);
                    if (over) tooltip = "Личный вклад в этап · Рейтинг открытия в /resonance top";
                    continue;
                }
                label(g,num(v.normal()),end-3*col,baseline,BLUE,col,true);
                label(g,num(v.expert()),end-2*col,baseline,GOLD,col,true);
                label(g,num(points(mat,0,v.normal())+points(mat,1,v.expert())),end-col,baseline,GREEN,col,true);
                if (over) tooltip = scopedName(mat)+"  ·  "+num(view.rules().points(view.project(),index))+" очк. за полную квоту сервера";
            } else if (history && i < stats.history().size()) {
                var payment = stats.history().get(i);
                if (payment.material()>=materials().size()) continue;
                var mat=materials().get(payment.material());
                int points = points(mat,payment.side(),payment.amount());
                box(g,left,top,w-20,stride-2,over?0xff1a3353:0xff111f36);
                label(g,DATE.format(Instant.ofEpochMilli(payment.time())),left+7,baseline,MUTED,66,false);
                label(g,payment.side()==0?"Normal":"Expert",left+76,baseline,payment.side()==0?BLUE:GOLD,44,false);
                String goods = payment.amount()+" × "+scopedName(mat);
                label(g,goods,left+121,baseline,TEXT,w-153-col,false);
                label(g,"+"+num(points),end-col,baseline,GREEN,col,true);
                if (over) tooltip = goods + "  ·  " + (payment.team().isEmpty() ? "Личный зачёт" : payment.team());
            } else if (i < stats.ranks().size()) {
                Rank r = stats.ranks().get(i);
                int placeColor = switch (r.place()) { case 1 -> 0xffffce62; case 2 -> 0xffc7d9ed; case 3 -> 0xffeb9b64; default -> MUTED; };
                box(g,left,top,w-20,stride-2,r.mine()?0xff183c50:over?0xff1b304d:0xff111f36);
                if (r.mine()) g.fill(left,top+2,left+2,top+stride-4,GREEN);
                if (r.place()<=3) {
                    int medal = r.place()==1 ? 0xff493828 : r.place()==2 ? 0xff293951 : 0xff422f32;
                    box(g,left+5,mid-7,22,14,medal);
                    label(g,"#"+r.place(),left+10,baseline,placeColor,16,false);
                } else label(g,"#"+r.place(),left+5,baseline,placeColor,29,false);
                int ncols = teams || scope == HubReactorScores.BOTH ? 3 : 2;
                int width = end-left-38-ncols*col;
                label(g,r.name(),left+34,baseline,r.mine()?GREEN:TEXT,width,false);
                if (stride>=24) bar(g,left+34,mid+7,width,2,r.scores().total(scope)/10,r.mine()?GREEN:0xff548bdb);
                if (teams) {
                    boolean normal = r.scores().normal()>0;
                    box(g,end-2*col-43,mid-7,43,14,normal?0xff113c55:0xff46301e);
                    label(g,normal?"Normal":"Expert",end-2*col-42,baseline,normal?BLUE:GOLD,38,true);
                    label(g,share(r.scores().total(scope)),end-2*col,baseline,MUTED,col,true);
                } else if (scope==HubReactorScores.BOTH) {
                    label(g,num(r.scores().normal()),end-3*col,baseline,BLUE,col,true);
                    label(g,num(r.scores().expert()),end-2*col,baseline,GOLD,col,true);
                } else {
                    label(g,share(r.scores().total(scope)),end-2*col,baseline,scope==0?BLUE:GOLD,col,true);
                }
                label(g,num(r.scores().total(scope)),end-col,baseline,TEXT,col,true);
                if (over && mx < left+34+font.width(Component.literal(r.name()).withStyle(ClientHubTabFonts.body())))
                    tooltip = r.name()+"  ·  "+share(r.scores().total(scope))+" проекта"
                        +(r.mine() ? teams ? "  ·  Ваш вклад" : "  ·  Вы" : "");
            }
        }
        if (stale() || ticks-statsReceived>120) {
            box(g,left,y+h-36,w-140,29,0xff091224);
            label(g,"Данные устарели",left+3,footer,GOLD,w-150,false);
        }
        if (!tooltip.isEmpty()) g.renderComponentTooltip(font,List.of(Component.literal(tooltip)),mx,my);
    }

    private final class Control extends AbstractButton {
        private final Runnable click;
        private final int row;
        private Crazer.cubeofinterest.cointcoregto.HubReactorQuota.View shownQuota;

        private void refreshQuota() {
            shownQuota=view.rows().get(row).quota();
            String extra=shownQuota==null?"":"\n"+shownQuota.hint();
            var material=materials().get(row);
            setTooltip(Tooltip.create(Component.literal(description(material)+extra
                    +ClientHubReactorCatalog.ingredients(material.id())
                    +(canShowRecipe(material)?"\n§bПКМ · Открыть рецепт в EMI":""))));
        }
        private boolean canShowRecipe(HubReactorMaterial mat) {
            return !mat.resonance() && !icon(mat).isEmpty() && net.minecraftforge.fml.ModList.get().isLoaded("emi");
        }
        @Override public boolean mouseClicked(double mx,double my,int key) {
            if(key==1 && row>=0 && !expedition && !energy && visible && isMouseOver(mx,my)) {
                var mat=materials().get(row);
                if(canShowRecipe(mat))return ClientHubReactorCatalog.openRecipe(mat.id(),icon(mat));
            }
            return super.mouseClicked(mx,my,key);
        }
        Control(int x,int y,int width,int height,String label,Runnable click,int row) {
            super(x,y,width,height,Component.literal(label));
            this.click = click;
            this.row = row;
        }

        @Override public void onPress() { if (active) click.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }

        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta) {
            if (row>=0 && !expedition && !energy && !java.util.Objects.equals(shownQuota,view.rows().get(row).quota()))
                refreshQuota();
            int left = getX(), top = getY(), middle = top+height/2;
            boolean over = active && isHoveredOrFocused();
            if (expedition && row >= 0) {
                flightRow(g,row,left,top,width,height,over);
                return;
            }
            if (energy && row >= 0) {
                energyChoice(g,HubReactorGrid.OPTIONS.get(row),left,top,width,height,over);
                return;
            }
            if (row <= -30) {
                phaseButton(g,-30-row,left,top,width,height,over);
                return;
            }
            if (row <= -10) {
                stageButton(g,HubReactorChain.ALL.get(-10-row),left,top,width,height,over);
                return;
            }
            if (row <= -3) {
                boolean current = row == -4;
                int tint = current ? BLUE : over ? TEXT : MUTED;
                box(g,left,top,width,height,current ? 0xff193766 : over ? 0xff192e4c : 0xff101f36);
                if (current) g.fill(left+3,top+height-2,left+width-3,top+height,tint);
                var name = getMessage().copy().withStyle(ClientHubTabFonts.body());
                g.drawString(font,name,left+(width-font.width(name))/2,middle-4,tint,false);
                return;
            }
            if (row < 0) {
                box(g,left,top,width,height,!active ? 0xff142239 : row==-2 ? (over?0xff4688ff:0xff2664e1)
                        : over ? 0xff2b4972 : 0xff1a3050);
                g.drawCenteredString(font,getMessage(),left+width/2,middle-4,active ? TEXT : MUTED);
                return;
            }
            boolean chosen = row == selected;
            box(g,left,top,width,height,chosen ? 0xff568fff : over ? 0xff486891 : BORDER);
            box(g,left+1,top+1,width-2,height-2,chosen ? 0xff193766 : over ? 0xff1b304d : 0xff111f36);
            ClientHubReactorCatalog.draw(g,materials().get(row).id(),icon(materials().get(row)),left+6,middle-8);
            int col = numberWidth();
            var material=materials().get(row);
            if (material.resonance()) {
                int amount=view.rows().get(row).normal(), need=material.normal();
                label(g,name(material),left+27,middle-4,0xffe6b6ff,width-2*col-31,false);
                quantity(g,"Хаб   "+num(amount)+" / "+num(need),left+width-2*col,middle-6,amount==need?GREEN:0xffe6b6ff,2*col-7);
                bar(g,left+width-2*col+4,middle+5,2*col-11,2,(int)(amount*10000L/need),0xffcf90ff);
                return;
            }
            String prefix=material.minTier()<0?"":HubReactorPhase.ALL.get(material.minTier()).tier+" · ";
            label(g,prefix+name(material),left+27,middle-4,chosen?TEXT:view.accepting(row)?0xffd0ddee:MUTED,width-2*col-31,false);
            for(int i=0;i<2;i++) {
                int need=materials().get(row).goal(i);
                int v = view.rows().get(row).amount(i), at = left+width-(2-i)*col;
                quantity(g,v+" / "+need,at,middle-6,v==need?GREEN:i==0?BLUE:GOLD,col-7);
                bar(g,at+4,middle+5,col-11,2,(int)(v*10000L/need),i==0?BLUE:GOLD);
            }
        }
    }
}
