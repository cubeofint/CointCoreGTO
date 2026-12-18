package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;
import static Crazer.cubeofinterest.cointcoregto.industry.ZenithProjectionPlan.State;

/** Client-only floor plan, viewed along the controller's horizontal facing. */
final class ZenithProjectionScreen extends Screen {
    private static final int CYAN = 0xff52e6ff;
    private final ZenithProjection view;
    private final BlockPos origin;
    private final Direction front;
    private final ZenithProjectionPlan plan;
    private final ItemStack[] icons;
    private final List<Character> materials = new ArrayList<>();
    private int x, y, w, h, table, scale, rows, scroll, pinned;
    private int hoveredCell;
    private int errorIndex = -1;
    private Control prev, next, auto, apply, error;

    ZenithProjectionScreen(ZenithProjection view, BlockPos origin, Direction front,
                           ZenithProjectionPlan plan, ItemStack[] icons) {
        super(Component.literal("Зенит  /  База LuV"));
        this.view = view;
        this.origin = origin;
        this.front = front;
        this.plan = plan;
        this.icons = icons;
        pinned = plan.pinned();
        for (char code = 0; code < icons.length; code++)
            if (icons[code] != null && !icons[code].isEmpty()) materials.add(code);
        materials.sort((a, b) -> Integer.compare(plan.needed(b), plan.needed(a)));
    }

    private int layer() { return pinned == 0 ? plan.automaticLayer() : pinned; }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (!view.previewTick(minecraft)) onClose();
    }

    private Control control(String label, int left, int top, int width, boolean accent, Runnable click) {
        return addRenderableWidget(new Control(Component.literal(label), left, top, width, accent, click));
    }

    @Override protected void init() {
        w = Math.min(558, width - 10);
        h = Math.min(362, height - 10);
        x = (width - w) / 2;
        y = (height - h) / 2;
        scale = Math.max(1, Math.min(12, Math.min((h - 132) / plan.depth, (w - 208) / plan.width)));
        table = x + Math.max(scale * plan.width + 28, Math.min(230, w * 2 / 5));
        rows = Math.min(materials.size(), (h - 104) / 18);
        scroll = Math.max(0, Math.min(scroll, materials.size() - rows));
        control("×", x+w-32, y+9, 21, false, this::onClose);
        int errorWidth = w < 410 ? 74 : 105;
        error = control("", x+w-38-errorWidth, y+9, errorWidth, false, () -> {
            errorIndex = plan.nextError(errorIndex);
            if (errorIndex >= 0) pin(plan.cells.get(errorIndex).layer());
        });
        int nav = y+h-67;
        prev = control("<", x+12, nav, 23, false, () -> pin(layer()-1));
        next = control(">", table-33, nav, 23, false, () -> pin(layer()+1));
        auto = control("Авто", x+39, nav, table-x-76, false, () -> pinned = 0);
        int right = x+w-12;
        int buttonWidth = w < 420 ? 89 : 121;
        apply = control(view.current() ? "Применить" : "Проекция LuV",
                right-buttonWidth, y+h-31, buttonWidth, true, () -> {
                    view.start(pinned);
                    onClose();
                });
        if (view.current()) control("Скрыть", right-buttonWidth-64, y+h-31, 58, false, () -> {
            view.stop();
            onClose();
        });
    }

    private void pin(int n) { pinned = Math.max(1, Math.min(plan.height(), n)); }

    @Override public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= table && mx < x+w && my >= y+40 && my < y+h-40) {
            scroll = Math.max(0, Math.min(materials.size()-rows, scroll-(int)Math.signum(delta)));
        } else if (mx >= x && mx < table && my >= y+40 && my < y+h-40) {
            pin(layer()+(int)Math.signum(delta));
        } else return super.mouseScrolled(mx, my, delta);
        return true;
    }

    private void label(GuiGraphics g, String text, int left, int top, int limit, int color) {
        shortened(g, font, Component.literal(text), left, top, limit, color);
    }

    private void number(GuiGraphics g, int n, int right, int top, int color) {
        var text = Integer.toString(n);
        g.drawString(font, text, right - font.width(text), top, n == 0 ? 0xff607893 : color, false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        panel(g, x, y, w, h);
        int layer = layer(), end = x+w-12;
        prev.active = layer > 1;
        next.active = layer < plan.height();
        auto.setMessage(Component.literal(pinned == 0 ? "§bАвто" : "Авто"));
        apply.active = !plan.complete();
        error.visible = plan.wrong > 0;
        if (error.visible) error.setMessage(Component.literal("§cК ошибке (" + plan.wrong + ")"));
        label(g, getTitle().getString(), x+13, y+15, 120, TEXT);
        int left = x + (w < 410 ? 125 : 155);
        String count = (plan.correct+1)+" / "+(plan.materials+1);
        label(g, (w < 410 ? "" : "Собрано  ") + count, left, y+15, error.getX()-left-4, CYAN);
        int bar = w - 24;
        g.fill(x+12, y+36, end, y+38, 0xff233957);
        g.fill(x+12, y+36, x+12+bar*(plan.correct+1)/(plan.materials+1), y+38, CYAN);
        label(g, "Слой "+layer+" / "+plan.height()+"   ·   Y "+(origin.getY()-plan.anchor.getY()+layer-1),
                x+13, y+45, table-x-20, CYAN);
        int col = w < 410 ? 34 : 50;
        label(g, "Материал", table+3, y+45, end-table-2*col-3, MUTED);
        label(g, "Слой", end-2*col, y+45, col, CYAN);
        label(g, "Всего", end-col, y+45, col, GOLD);

        char hovered = 0;
        for (int row = 0; row < rows; row++) {
            char code = materials.get(row + scroll);
            var icon = icons[code];
            int top = y+58+row*18;
            int local = plan.needed(layer, code);
            boolean hot = mx >= table && mx < end && my >= top && my < top+18;
            if (hot) hovered = code;
            g.fill(table, top, end, top+17, hot ? 0xff214070 : local > 0 ? 0xff102944 : 0xff0c192c);
            g.renderItem(icon, table+3, top+1);
            shortened(g, font, ZenithProjection.materialName(icon), table+23, top+5, end-table-2*col-25, local > 0 ? TEXT : MUTED);
            number(g, local, end-col-7, top+5, CYAN);
            number(g, plan.needed(code), end-7, top+5, GOLD);
        }
        if (rows < materials.size()) {
            int path = 18 * rows;
            int n = materials.size();
            g.fill(end+3, y+58, end+5, y+58+path, 0xff233957);
            g.fill(end+3, y+58+path*scroll/n, end+5, y+58+path*(scroll+rows)/n, BLUE);
        }

        int mapW = scale*plan.width, mapH = scale*plan.depth;
        int mapX = x+(table-x-mapW)/2, mapY = y+58+(h-128-mapH)/2;
        g.fill(mapX-2, mapY-2, mapX+mapW+2, mapY+mapH+2, 0xff203956);
        g.fill(mapX, mapY, mapX+mapW, mapY+mapH, 0xff06101e);
        char highlight = plan.needed(layer, hovered) > 0 ? hovered : 0;
        hoveredCell = -1;
        g.drawManaged(() -> drawLayer(g, mapX, mapY, layer, highlight, mx, my));
        g.fill(x+12, y+h-40, end, y+h-39, 0xff233957);
        String message = pinned == 0 ? "Автопереход по слоям" : "Слой закреплён";
        int tint = MUTED;
        if (errorIndex >= 0 && plan.state(errorIndex) == State.WRONG && plan.cells.get(errorIndex).layer() == layer) {
            var cell = plan.cells.get(errorIndex);
            message = cell.pos().toShortString() + "  ·  " + (cell.clearance() ? "Убери блок" :
                    "Замени на " + ZenithProjection.materialName(icons[cell.code()]).getString());
            tint = RED;
        }
        if (plan.unknown > 0) { message = "Вне чанков " + plan.unknown + " · итог неполный"; tint = GOLD; }
        if (plan.complete()) message = "Ожидание проверки GT";
        label(g, message, x+12, y+h-25, apply.getX()-x-(view.current()?82:18), tint);
        super.render(g,mx,my,delta);
        if (hovered != 0) g.renderTooltip(font, icons[hovered], mx, my);
        if (hoveredCell >= 0) {
            var cell = plan.cells.get(hoveredCell);
            String material = cell.clearance() ? "Нужен воздух" : ZenithProjection.materialName(icons[cell.code()]).getString();
            String state = switch (plan.state(hoveredCell)) {
                case WRONG -> cell.clearance() ? "§cУбери блок" : "§cЗамени блок";
                case UNKNOWN -> "§7Чанк не загружен";
                case MISSING -> "§bПоставь блок";
                case CORRECT -> "§aУстановлен";
            };
            g.renderComponentTooltip(font, List.of(Component.literal(material),
                    Component.literal(state+"  §7·  "+cell.pos().toShortString())), mx, my);
        }
    }

    private void drawLayer(GuiGraphics g, int left, int top, int layer, char highlight, int mx, int my) {
        var right = front.getCounterClockWise();
        for (int px = left; px < left+plan.width*scale; px += 4*scale)
            g.fill(px, top, px+1, top+plan.depth*scale, 0xff11243a);
        for (int py = top; py < top+plan.depth*scale; py += 4*scale)
            g.fill(left, py, left+plan.width*scale, py+1, 0xff11243a);
        for (int i = plan.start(layer); i < plan.start(layer+1); i++) {
            var cell = plan.cells.get(i);
            var state = plan.state(i);
            if (state == State.CORRECT && cell.clearance()) continue;
            int dx = cell.pos().getX() - origin.getX(), dz = cell.pos().getZ() - origin.getZ();
            int px = left+(plan.anchor.getX() + right.getStepX()*dx + right.getStepZ()*dz)*scale;
            int py = top+(plan.anchor.getZ() + front.getStepX()*dx + front.getStepZ()*dz)*scale;
            int color = switch (state) {
                case UNKNOWN -> 0xff4c5870;
                case WRONG -> 0xffff5467;
                case CORRECT -> 0xff357d70;
                case MISSING -> cell.code() == 'R' ? GOLD : CYAN;
            };
            if (highlight != 0 && state != State.WRONG && state != State.UNKNOWN)
                color = cell.code() == highlight ? 0xffffffff : 0xff223e59;
            if (mx >= px && mx < px+scale && my >= py && my < py+scale) {
                hoveredCell = i;
                color = 0xffffffff;
            }
            int span = scale > 2 ? scale-1 : scale;
            if (i == errorIndex && state == State.WRONG)
                g.fill(px-2, py-2, px+span+2, py+span+2, 0xffffe7b5);
            g.fill(px, py, px+span, py+span, color);
        }
        if (layer == 1 + plan.anchor.getY()) {
            int px = left+plan.anchor.getX()*scale, py = top+plan.anchor.getZ()*scale;
            g.fill(px, py, px+scale, py+scale, GREEN);
        }
    }
}
