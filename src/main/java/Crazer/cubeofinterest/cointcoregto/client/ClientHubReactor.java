package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Query;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Report;
import Crazer.cubeofinterest.cointcoregto.HubReactorScores;
import Crazer.cubeofinterest.cointcoregto.HubReactorScores.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class ClientHubReactor extends Screen {
    private static final int TEXT = 0xfff0f6ff, MUTED = 0xffa3b8d5, BLUE = 0xff55def8, GOLD = 0xffffbc60;
    private static final int GREEN = 0xff61edc6, BORDER = 0xff29405c;
    private static final Material[] MATERIALS = Material.values();
    private final Connection connection;
    private final List<ItemStack> icons = new ArrayList<>();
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

    private ClientHubReactor(Connection connection, Frame frame) {
        super(Component.literal("Мировые проекты"));
        this.connection = connection;
        statsEnabled = HubReactorNetwork.supportsScores(connection);
        this.view = frame;
        for (Material m : MATERIALS) {
            ItemStack icon = ItemStack.EMPTY;
            for (String id : m.ids) {
                var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(id));
                if (item != null && !item.getDefaultInstance().isEmpty()) {
                    icon = new ItemStack(item);
                    break;
                }
            }
            icons.add(icon);
        }
        for (int i = 0; i < MATERIALS.length; i++) {
            if (frame.limit(i) > 0) { selected = i; break; }
        }
        amount = frame.limit(selected);
    }

    public static void receive(Connection connection, Frame frame) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || connection != ClientHub.connection() || !connection.isConnected()) return;
        if (frame.open()) {
            client.setScreen(new ClientHubReactor(connection, frame));
        } else if (client.screen instanceof ClientHubReactor screen && screen.connection == connection
                && screen.view.window().equals(frame.window()) && frame.sequence() >= screen.view.sequence()) {
            if (frame.sequence() > screen.view.sequence()) screen.waiting = false;
            screen.view = frame;
            screen.received = screen.ticks;
            if (!frame.notice().isBlank()) {
                screen.notice = frame.notice();
                screen.until = screen.ticks + 50;
            }
            screen.updateButtons();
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

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (connection != ClientHub.connection() || !connection.isConnected()) { onClose(); return; }
        ticks++;
        if (ticks % 40 == 0) HubReactorNetwork.request(view, -1, 0);
        if (query != null && ticks % (stats == null ? 8 : 40) == 0) HubReactorNetwork.request(query);
        if (ticks - received == 120) updateButtons();
    }

    @Override protected void init() {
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
        give = previous = next = null;
        if (statsEnabled) navigation();
        if (query != null) {
            statsControls();
            updateButtons();
            return;
        }
        for (int i = 0; i < MATERIALS.length; i++) {
            int index = i;
            Control row = button(table, y+53+i*rowH, rowWidth, rowH-2, MATERIALS[i].label, () -> {
                selected = index;
                amount = view.limit(index);
                updateButtons();
            }, i);
            row.setTooltip(Tooltip.create(Component.literal(String.join("\n", MATERIALS[i].ids))));
        }
        int by = y+h-34, bx = x+w-10;
        int cta = w < 388 ? 82 : 112;
        give = button(bx-cta, by, cta, 24, "Сдать", this::submit, -2);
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
        boolean available = !waiting && !stale() && view.blocked().isEmpty() && limit > 0;
        minus.visible = plus.visible = max.visible = !readOnly();
        give.active = readOnly() || available;
        minus.active = available && amount > 1;
        plus.active = max.active = available && amount < limit;
        give.setMessage(Component.literal(readOnly() ? "Закрыть" : waiting ? "Ожидание"
                : view.paused() ? "Пауза" : "Сдать" + (amount > 0 ? " × " + amount : "")));
    }

    private void submit() {
        if (readOnly()) { onClose(); return; }
        if (!give.active || waiting || stale() || amount < 1 || amount > view.limit(selected)) return;
        waiting = true;
        updateButtons();
        HubReactorNetwork.request(view, selected, amount);
    }

    private static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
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
    private int numberWidth() { return rowWidth < 295 ? 61 : 69; }

    private String feedback() {
        if (stale()) return "Нет свежих данных. Открой /project заново.";
        if (ticks < until) return notice;
        if (view.overall() == 10000) return "Реактор запущен. Спасибо участникам обеих команд!";
        if (view.paused()) return "Сбор приостановлен.";
        if (view.side() == -1) return "Для сдачи материалов перейди на Normal или Expert.";
        if (!view.blocked().isEmpty()) return view.blocked();
        if (view.progress(view.side()) == 10000) return "Все цели твоего сервера выполнены.";
        if (view.rows().get(selected).amount(view.side()) == MATERIALS[selected].goal(view.demo()))
            return "Для твоего сервера этот материал уже собран.";
        if (amount == 0) return "В инвентаре нет подходящих предметов.";
        return "Выбранные предметы будут списаны из инвентаря.";
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fillGradient(0,0,width,height,0x99010713,0xc7020918);
        int topY = y - (statsEnabled ? 26 : 0);
        box(g,x,topY,w,h+y-topY,0xff375274);
        box(g,x+1,topY+1,w-2,h+y-topY-2,0xff091224);
        int edge = x+w-10;
        var heading = title.copy().withStyle(ClientHubTabFonts.heading());
        g.pose().pushPose();
        g.pose().translate(x+13,topY+12,0);
        g.pose().scale(1.25f,1.25f,1);
        g.drawString(font, heading, 0,0,TEXT,false);
        g.pose().popPose();
        String node = view.side() < 0 ? "Хаб GTO" : view.side() == 0 ? "GTO Normal" : "GTO Expert";
        label(g, (view.demo() ? "Демо   /   " : "") + node, edge-159, topY+13,
                view.side() == 1 ? GOLD : BLUE, 130, true);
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
            label(g, "Реактор", l+9,y+49,TEXT,wide-55,false);
            label(g, pct(view.overall()),l+wide-51,y+49,GREEN,42,true);
            bar(g,l+9,y+62,wide-18,3,view.overall(),GREEN);
            int top = y+68, bottom = end-45;
            int mid = l+wide/2;
            for (int i = 0; i < 50; i++) {
                int px = l + 5 + (i*71)%(wide-10), py = top+((i*37)%(bottom-top));
                g.fill(px,py,px+1,py+1,0xff284463);
            }
            ClientHubReactorModel.draw(g,mid,(top+bottom)/2,Math.min(wide, bottom-top+4),
                    view.progress(0),view.progress(1),(Util.getMillis()-started)/1000f);
            for (int i=0;i<2;i++) {
                int yy = end-41+i*20, tint = i==0 ? BLUE : GOLD;
                label(g,i==0?"Normal":"Expert",l+9,yy,tint,wide-56,false);
                label(g,pct(view.progress(i)),l+wide-51,yy,TEXT,42,true);
                bar(g,l+9,yy+12,wide-18,3,view.progress(i),tint);
            }
        }
        boolean compact = table == x+10;
        label(g,compact ? "Реактор  " + pct(view.overall()) : "Материал",table+6,y+40,MUTED,rowWidth-2*col-12,false);
        for (int i=0;i<2;i++) label(g,(i==0?"Normal":"Expert") + (compact ? " "+pct(view.progress(i)) : ""),
                edge-(2-i)*col, y+40, i==0?BLUE:GOLD, col-7,true);
        label(g,feedback(),x+12,end+6,stale()?GOLD:ticks<until?GREEN:MUTED,w-24,false);
        int len = (readOnly() ? give : minus).getX()-x-18;
        if (readOnly()) {
            label(g,view.overall()==10000 ? "Проект завершён" : "Только просмотр",x+12,y+h-26,GREEN,len,false);
        } else {
            int stock = view.rows().get(selected).stock();
            label(g,compact ? "В наличии" : MATERIALS[selected].label,x+12,y+h-33,TEXT,len,false);
            label(g,compact ? stock+" шт." : "В наличии  "+stock,x+12,y+h-20,BLUE,len,false);
            g.drawCenteredString(font, Integer.toString(amount),minus.getX()+39,y+h-26,TEXT);
        }
        super.render(g,mouseX,mouseY,delta);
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
        String[] labels = {"Реактор", "Мой вклад", "Игроки", "Команды"};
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

    @Override public boolean mouseScrolled(double mx, double my, double dy) {
        if (previous != null && dy != 0 && mx >= x && mx < x+w && my >= y && my < y+h) {
            flip(dy > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx,my,dy);
    }

    private static String num(int n) {
        return n < 1000 ? Integer.toString(n) : n/1000 + " " + Integer.toString(n%1000+1000).substring(1);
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
            label(g,(small ? "Поставок  " : "Принято поставок  ")+num(stats.deliveries()),left+4,footer,TEXT,w-137,false);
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
                var mat = MATERIALS[i];
                Counts v = stats.materials().get(i);
                box(g,left,top,w-20,stride-2,over?0xff1a3353:0xff111f36);
                int pad = stride>=19 ? 27 : 6;
                if (pad>6 && !icons.get(i).isEmpty()) g.renderItem(icons.get(i),left+6,mid-8);
                label(g,mat.label,left+pad,baseline,TEXT,w-32-3*col-pad,false);
                label(g,num(v.normal()),end-3*col,baseline,BLUE,col,true);
                label(g,num(v.expert()),end-2*col,baseline,GOLD,col,true);
                label(g,num(mat.points(view.demo(),v.total(2))),end-col,baseline,GREEN,col,true);
                if (over) tooltip = mat.label + "  ·  " + num(mat.points(view.demo(),1)) + " очк. за 1 шт.";
            } else if (history && i < stats.history().size()) {
                var payment = stats.history().get(i);
                Material mat = MATERIALS[payment.material()];
                int points = mat.points(view.demo(),payment.amount());
                box(g,left,top,w-20,stride-2,over?0xff1a3353:0xff111f36);
                label(g,DATE.format(Instant.ofEpochMilli(payment.time())),left+7,baseline,MUTED,66,false);
                label(g,payment.side()==0?"Normal":"Expert",left+76,baseline,payment.side()==0?BLUE:GOLD,44,false);
                String goods = payment.amount()+" × "+mat.label;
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
        Control(int x,int y,int width,int height,String label,Runnable click,int row) {
            super(x,y,width,height,Component.literal(label));
            this.click = click;
            this.row = row;
        }

        @Override public void onPress() { if (active) click.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }

        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta) {
            int left = getX(), top = getY(), middle = top+height/2;
            boolean over = active && isHoveredOrFocused();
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
            if (!icons.get(row).isEmpty()) g.renderItem(icons.get(row),left+6,middle-8);
            int col = numberWidth(), need = MATERIALS[row].goal(view.demo());
            label(g,MATERIALS[row].label,left+27,middle-4,chosen?TEXT:0xffd0ddee,width-2*col-31,false);
            for(int i=0;i<2;i++) {
                int v = view.rows().get(row).amount(i), at = left+width-(2-i)*col;
                label(g,v+" / "+need,at,middle-6,v==need?GREEN:i==0?BLUE:GOLD,col-7,true);
                bar(g,at+4,middle+5,col-11,2,v*10000/need,i==0?BLUE:GOLD);
            }
        }
    }
}
