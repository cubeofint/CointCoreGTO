package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Frame;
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

    private ClientHubReactor(Connection connection, Frame frame) {
        super(Component.literal("Мировые проекты"));
        this.connection = connection;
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

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (connection != ClientHub.connection() || !connection.isConnected()) { onClose(); return; }
        ticks++;
        if (ticks % 40 == 0) HubReactorNetwork.request(view, -1, 0);
        if (ticks - received == 120) updateButtons();
    }

    @Override protected void init() {
        w = Math.min(544, width - 12);
        rowH = Math.min(34, (height - 121) / 5);
        rowH = Math.max(21, rowH);
        h = 109 + 5 * rowH;
        x = (width - w) / 2;
        y = (height - h) / 2;
        int left = w < 388 ? 0 : (int)(w * .34f);
        table = x + 10 + left;
        rowWidth = x + w - 10 - table;
        button(x+w-30, y+7, 21, 20, "×", this::onClose, -1);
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
        box(g,x,y,w,h,0xff375274);
        box(g,x+1,y+1,w-2,h-2,0xff091224);
        int edge = x+w-10;
        var heading = title.copy().withStyle(ClientHubTabFonts.heading());
        g.pose().pushPose();
        g.pose().translate(x+13,y+12,0);
        g.pose().scale(1.25f,1.25f,1);
        g.drawString(font, heading, 0,0,TEXT,false);
        g.pose().popPose();
        String node = view.side() < 0 ? "Хаб GTO" : view.side() == 0 ? "GTO Normal" : "GTO Expert";
        label(g, (view.demo() ? "Демо   /   " : "") + node, edge-159, y+13,
                view.side() == 1 ? GOLD : BLUE, 130, true);
        g.fill(x+10,y+33,edge,y+34,BORDER);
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
