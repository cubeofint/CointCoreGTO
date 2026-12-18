package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.industry.PaletteView.Machine;
import Crazer.cubeofinterest.cointcoregto.industry.PaletteView.Row;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

/** Editor drafts never touch the world. Only the comparison screen submits a single machine to the server. */
public final class PaletteEditorScreen extends Screen {
    private static final int CYAN = 0xff5fe2ff, RULE = 0xff233e60, TILE = 0xff10233b, HOT = 0xff21436b;
    private static final int CELL = 21;
    private enum Page { EDIT, MACHINES, PRESETS, REVIEW, DISCARD, SAVING }

    private final PaletteView view;
    private final Map<Character, String> draft = new LinkedHashMap<>();
    private Machine machine, switchingTo;
    private Row selected;
    private Page page = Page.EDIT;
    private String notice;
    private long deadline;

    private record Entry(String id, String label, ItemStack icon, String words) {}
    private final Map<String, Entry> entries = new HashMap<>();
    private final Iterator<Block> registry = ForgeRegistries.BLOCKS.iterator();
    private final List<Entry> catalog = new ArrayList<>();
    private final Map<String, Entry> pinned = new LinkedHashMap<>();
    private final List<Entry> results = new ArrayList<>();
    private String search = "", query = "";
    private boolean inventory;
    private EditBox input;
    private Control review, prev, next;

    private int x, y, w, h, left, right, top, bottom, footer, split;
    private int listY, pitch, visible, first, catalogPage, machinePage, capacity, columns, gridX, gridY;
    private List<Row> changes = List.of();
    private List<Component> hover;

    public PaletteEditorScreen(PaletteView view) {
        super(Component.literal("Материалы мультиблоков"));
        this.view = view;
        notice = view.message() == null ? "" : view.message();
        load(view.machines().stream().filter(m -> m.id().equals(view.machine()))
                .findFirst().orElse(view.machines().get(0)));
    }

    private void load(Machine m) {
        machine = m;
        selected = m.rows().get(0);
        draft.clear();
        for (Row row : m.rows()) draft.put(row.code(), row.active());
        changes = List.of();
        search = query = "";
        inventory = false;
        catalogPage = first = 0;
    }

    private void edit(Row row, String id) {
        draft.put(row.code(), id);
        changed();
    }

    private void changed() {
        changes = machine.rows().stream().filter(r -> !r.active().equals(draft.get(r.code()))).toList();
        notice = "";
    }

    private boolean hasOdyssey() {
        return machine.rows().stream().anyMatch(row -> !row.odyssey().equals(row.original()));
    }

    private void preset(Function<Row, String> choose) {
        for (Row row : machine.rows()) draft.put(row.code(), choose.apply(row));
        changed();
        show(Page.EDIT);
    }

    private void selectRow(Character code) {
        for (Row row : machine.rows()) {
            if (row.code() != code) continue;
            selected = row;
            revealSelected();
            catalogPage = 0;
            filter();
            break;
        }
    }

    private void revealSelected() {
        int index = machine.rows().indexOf(selected);
        first = Math.max(index - visible + 1, Math.min(first, index));
    }

    private void show(Page target) {
        page = target;
        rebuildWidgets();
    }

    private void leave(Machine target) {
        switchingTo = target;
        if (changes.isEmpty()) discard();
        else show(Page.DISCARD);
    }

    private void discard() {
        if (switchingTo == null) super.onClose();
        else {
            load(switchingTo);
            notice = "";
            show(Page.EDIT);
        }
    }

    private void save() {
        if (page != Page.REVIEW || changes.isEmpty()) return;
        deadline = Util.getMillis() + 12000;
        show(Page.SAVING);
        PaletteNetwork.save(view.revision(), machine.id(), Map.copyOf(draft));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        if (page == Page.EDIT) leave(null);
        else if (page != Page.SAVING) show(Page.EDIT);
    }

    private static Entry describe(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        ItemStack stack = block == null ? ItemStack.EMPTY : new ItemStack(block);
        String label = id;
        if (!stack.isEmpty()) {
            try { label = stack.getHoverName().getString(); }
            catch (RuntimeException | LinkageError ignored) { /* Optional display name. */ }
        }
        return new Entry(id, label, stack, (label + " " + id).toLowerCase(Locale.ROOT));
    }

    private Entry entry(String id) { return entries.computeIfAbsent(id, PaletteEditorScreen::describe); }

    private Entry fromStack(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return null;
        var key = ForgeRegistries.BLOCKS.getKey(item.getBlock());
        if (key == null) return null;
        var id = key.toString();
        return id.equals(selected.odyssey()) || id.equals(selected.original()) || PaletteCatalog.allowed(item.getBlock())
                ? entry(id) : null;
    }

    private void pin(Entry e) {
        if (e != null && e.words().contains(query)) pinned.putIfAbsent(e.id(), e);
    }

    private void match(Entry e) {
        if (pinned.containsKey(e.id()) || !e.words().contains(query)) return;
        if (e.id().equals(query) || e.label().equalsIgnoreCase(query)) results.add(0, e);
        else results.add(e);
    }

    private void filter() {
        query = search.strip().toLowerCase(Locale.ROOT);
        results.clear();
        pinned.clear();
        var player = minecraft.player;
        if (player != null) {
            pin(fromStack(player.getMainHandItem()));
            pin(fromStack(player.getOffhandItem()));
            if (inventory) for (var stack : player.getInventory().items) pin(fromStack(stack));
        }
        if (!inventory) {
            pin(entry(selected.active()));
            pin(entry(selected.odyssey()));
            pin(entry(selected.original()));
        }
        results.addAll(pinned.values());
        if (!inventory) catalog.forEach(this::match);
    }

    @Override public void tick() {
        if (page == Page.SAVING && Util.getMillis() > deadline) {
            notice = "Нет ответа сервера. Откройте редактор заново для сверки.";
            show(Page.EDIT);
        }
        if (page != Page.EDIT) return;
        input.tick();
        if (inventory) return;
        // Don't resolve every translated name in the GTO pack on the first frame.
        long until = System.nanoTime() + 2_000_000L;
        while (registry.hasNext() && System.nanoTime() < until) {
            Block block = registry.next();
            if (!PaletteCatalog.allowed(block)) continue;
            var key = ForgeRegistries.BLOCKS.getKey(block);
            if (key == null) continue;
            var e = entry(key.toString());
            catalog.add(e);
            match(e);
        }
    }

    private Control button(String title, int l, int t, int width, boolean accent, Runnable action) {
        return addRenderableWidget(new Control(Component.literal(title), l, t, width, accent, action));
    }

    private int lastPage() {
        int n = page == Page.MACHINES ? view.machines().size() : results.size();
        return Math.max(0, n - 1) / capacity;
    }

    private void turn(int by) {
        if (page == Page.MACHINES) machinePage = Math.max(0, Math.min(lastPage(), machinePage + by));
        else catalogPage = Math.max(0, Math.min(lastPage(), catalogPage + by));
    }

    private void pager(int t) {
        prev = button("<", right-84, t, 19, false, () -> turn(-1));
        next = button(">", right-19, t, 19, false, () -> turn(1));
    }

    @Override protected void init() {
        w = Math.min(592, width-10);
        h = Math.min(346, height-10);
        x = (width-w)/2;
        y = (height-h)/2;
        left = x+11;
        right = x+w-11;
        top = y+39;
        bottom = y+h-37;
        footer = y+h-28;
        split = left+(right-left)*46/100+7;

        if (page == Page.SAVING) return;
        button("×", right-21, y+7, 21, false, this::onClose);
        switch (page) {
            case EDIT -> initEdit();
            case MACHINES -> {
                pitch = Math.max(21, Math.min(29, (bottom-top)/((view.machines().size()+1)/2)));
                capacity = 2 * Math.max(1, (bottom-top)/pitch);
                if (machinePage < 0) machinePage = view.machines().indexOf(machine)/capacity;
                turn(0);
                button("Назад", left, footer, 72, false, this::onClose);
                button("Формы", right-95, y+7, 68, true, () ->
                        StructureNetwork.action("library","","",0)).active=changes.isEmpty();
                pager(footer);
            }
            case PRESETS -> {
                int space = (bottom-top-20)/3;
                button("По умолчанию", left, top+20, 98, false, () -> preset(Row::odyssey));
                button("Классика", left, top+20+space, 98, false, () -> preset(Row::original))
                        .active = hasOdyssey();
                button("Как на сервере", left, top+20+space*2, 98, false, () -> preset(Row::active));
                button("Отмена", left, footer, 72, false, this::onClose);
            }
            case REVIEW -> {
                listY = top+47;
                pitch = 22;
                visible = Math.max(1, (bottom-listY)/pitch);
                first = Math.max(0, Math.min(first, changes.size()-visible));
                button("Применить", left, footer, 95, true, this::save);
                button("Назад", right-72, footer, 72, false, this::onClose);
            }
            case DISCARD -> {
                button(switchingTo == null ? "Сбросить и выйти" : "Сбросить и перейти", left, footer, 119, false, this::discard);
                button("К черновику", right-96, footer, 96, true, this::onClose);
            }
        }
    }

    private void initEdit() {
        button("Машины", right-150, y+7, 57, false, () -> {
            machinePage = -1;
            show(Page.MACHINES);
        });
        button("Схема", right-88, y+7, 62, false, () -> minecraft.setScreen(
                new PalettePreviewScreen(this, machine.id(), draft, selected.code(), this::selectRow)));
        listY = top+20;
        pitch = Math.max(20, Math.min(26, (bottom-listY)/machine.rows().size()));
        visible = Math.max(1, (bottom-listY)/pitch);
        first = Math.max(0, Math.min(first, machine.rows().size()-visible));
        revealSelected();
        int size = w >= 390 ? 70 : 53;
        input = addRenderableWidget(new EditBox(font, split, top+1, right-split-size-5, 18, Component.literal("Поиск блока")));
        input.setMaxLength(180);
        input.setHint(Component.literal(w >= 390 ? "Название или ID" : "Поиск"));
        input.setValue(search);
        input.setResponder(s -> { search = s; catalogPage = 0; filter(); });
        setInitialFocus(input);
        button(inventory ? "Сборка" : w >= 390 ? "Инвентарь" : "Сумка", right-size, top, size, inventory, () -> {
            inventory = !inventory;
            catalogPage = 0;
            rebuildWidgets();
        }).setTooltip(Tooltip.create(Component.literal(inventory ? "Показать все доступные блоки" : "Только блоки в инвентаре")));
        columns = Math.max(1, (right-split)/CELL);
        int lines = Math.max(1, (bottom-top-49)/CELL);
        capacity = columns * lines;
        gridX = split + (right-split-columns*CELL)/2;
        gridY = top+24+(bottom-top-49-lines*CELL)/2;
        filter();
        turn(0);
        button("Из руки", split, bottom-21, Math.min(87, right-split-88), false, () -> {
            if (minecraft.player == null) return;
            var held = fromStack(minecraft.player.getMainHandItem());
            if (held == null) notice = "В основной руке нет подходящего блока.";
            else edit(selected, held.id());
        }).setTooltip(Tooltip.create(Component.literal("Взять образец из основной руки. Предмет останется у вас.")));
        pager(bottom-21);
        button("Наборы", right-154, footer, 62, false, () -> show(Page.PRESETS))
                .setTooltip(Tooltip.create(Component.literal("Вернуть материалы всей схемы в черновике")));
        review = button("Проверить", right-87, footer, 87, true, () -> {
            if (!changes.isEmpty()) {
                first = 0;
                show(Page.REVIEW);
            }
        });
    }

    private static boolean inside(double mx, double my, int l, int t, int width, int height) {
        return mx >= l && my >= t && mx < l+width && my < t+height;
    }

    private int hit(double mx, double my, int l, int t, int across, int cellW, int cellH, int count) {
        if (!inside(mx, my, l, t, cellW*across, cellH*((count+across-1)/across))) return -1;
        int cell = ((int)my-t)/cellH*across + ((int)mx-l)/cellW;
        return cell < count ? cell : -1;
    }

    @Override public boolean mouseClicked(double mx, double my, int key) {
        if (page == Page.EDIT) {
            int row = hit(mx, my, left, listY, 1, split-left-12, pitch, visible);
            if (row >= 0 && first+row < machine.rows().size() && (key == 0 || key == 1)) {
                var clicked = machine.rows().get(first+row);
                selectRow(clicked.code());
                if (key == 1) edit(clicked, clicked.active());
                return true;
            }
            int slot = hit(mx, my, gridX, gridY, columns, CELL, CELL, capacity);
            int i = catalogPage*capacity+slot;
            if (slot >= 0 && i < results.size() && key == 0) {
                edit(selected, results.get(i).id());
                return true;
            }
            if (key == 1 && input.isMouseOver(mx, my)) {
                input.setValue("");
                return true;
            }
        } else if (page == Page.MACHINES && key == 0) {
            int cell = hit(mx, my, left, top, 2, (right-left)/2, pitch, capacity);
            int i = machinePage*capacity+cell;
            if (cell >= 0 && i < view.machines().size()) {
                var target = view.machines().get(i);
                if (target == machine) show(Page.EDIT);
                else leave(target);
                return true;
            }
        }
        return super.mouseClicked(mx, my, key);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dy) {
        int step = -(int)Math.signum(dy);
        if (page == Page.MACHINES || page == Page.EDIT && mx >= split) turn(step);
        else if (page == Page.EDIT || page == Page.REVIEW) {
            int size = page == Page.EDIT ? machine.rows().size() : changes.size();
            first = Math.max(0, Math.min(first+step, size-visible));
        } else return super.mouseScrolled(mx, my, dy);
        return true;
    }

    private void label(GuiGraphics g, String title, int l, int t, int width, int tint) {
        shortened(g, font, Component.literal(title), l, t, width, tint);
    }

    private void tip(String... lines) {
        hover = new ArrayList<>();
        for (String line : lines) hover.add(Component.literal(line));
    }

    private String dimensions(Machine m) { return m.width()+" × "+m.height()+" × "+m.depth(); }

    private void drawPager(GuiGraphics g) {
        int current = page == Page.MACHINES ? machinePage : catalogPage;
        prev.active = current > 0;
        next.active = current < lastPage();
        g.drawCenteredString(font, (current+1)+"/"+(lastPage()+1), right-42, prev.getY()+6, MUTED);
    }

    private void drawMachines(GuiGraphics g, int mx, int my) {
        int column = (right-left)/2;
        for (int i = 0; i < capacity && machinePage*capacity+i < view.machines().size(); i++) {
            var m = view.machines().get(machinePage*capacity+i);
            int l = left+i%2*column, t = top+i/2*pitch;
            boolean hot = inside(mx, my, l, t, column, pitch);
            g.fill(l, t, l+column-3, t+pitch-2, m == machine || hot ? HOT : TILE);
            if (m == machine) g.fill(l, t, l+2, t+pitch-2, CYAN);
            label(g, m.tier(), l+6, t+pitch/2-5, 28, CYAN);
            label(g, m.title(), l+38, t+pitch/2-5, column-47, TEXT);
            if (hot) tip(m.tier()+"  /  "+m.title(), "§7"+dimensions(m));
        }
        drawPager(g);
    }

    private void drawList(GuiGraphics g, int mx, int my, boolean comparing) {
        var rows = comparing ? changes : machine.rows();
        int end = comparing ? right-4 : split-12, mid = (left+end)/2;
        if (comparing) {
            label(g, "Было", left+20, listY-14, 75, MUTED);
            label(g, "Станет", mid, listY-14, 75, CYAN);
        } else label(g, "Позиция  ·  "+selected.code(), left, listY-14, end-left-29, CYAN);
        label(g, "Шт.", end-24, listY-14, 24, MUTED);
        for (int i = 0; i < visible && i+first < rows.size(); i++) {
            Row row = rows.get(i+first);
            Entry before = entry(row.active()), after = entry(draft.get(row.code()));
            boolean changed = !before.id().equals(after.id());
            int t = listY+pitch*i, cy = t+pitch/2-1;
            boolean hot = inside(mx, my, left, t, end-left, pitch);
            boolean current = !comparing && selected == row;
            g.fill(left,t,end,t+pitch-1,hot ? HOT : current ? 0xff193960 : TILE);
            if (current) g.fill(left, t, left+2, t+pitch-1, CYAN);
            label(g, String.valueOf(row.code()), left+6, cy-4, 12, changed ? GOLD : CYAN);
            if (comparing) {
                g.renderItem(before.icon(), left+18, cy-8);
                label(g, before.label(), left+37, cy-4, mid-left-42, MUTED);
            }
            int item = comparing ? mid : left+18;
            g.renderItem(after.icon(), item, cy-8);
            String n = Integer.toString(row.count());
            int countX = end-5-font.width(n);
            label(g, after.label(), item+19, cy-4, countX-item-22, changed ? GOLD : TEXT);
            g.drawString(font, n, countX, cy-4, current ? CYAN : MUTED, false);
            if (hot) {
                tip(after.label()+" × "+n, "§7"+after.id());
                if (changed) {
                    hover.add(Component.literal("§6Было · "+before.label()));
                    hover.add(Component.literal("§7"+before.id()));
                    if (!comparing) hover.add(Component.literal("§bПКМ · вернуть эту позицию"));
                }
            }
        }
        if (visible < rows.size()) {
            int path = pitch*visible;
            g.fill(end+2,listY,end+4,listY+path,RULE);
            g.fill(end+2,listY+path*first/rows.size(),end+4,listY+path*(first+visible)/rows.size(),BLUE);
        }
    }

    private void drawEdit(GuiGraphics g, int mx, int my) {
        drawList(g, mx, my, false);
        g.fill(split-6, top, split-5, bottom, RULE);
        int under = hit(mx,my,gridX,gridY,columns,CELL,CELL,capacity);
        for (int i = 0; i < capacity && i+catalogPage*capacity < results.size(); i++) {
            var e = results.get(i+catalogPage*capacity);
            int l = gridX+i%columns*CELL, t = gridY+i/columns*CELL;
            boolean chosen = draft.get(selected.code()).equals(e.id());
            g.fill(l, t, l+20, t+20, chosen ? CYAN : under == i ? BLUE : TILE);
            if (chosen || under == i) g.fill(l+1, t+1, l+19, t+19, HOT);
            g.renderItem(e.icon(), l+2, t+2);
            if (under == i) {
                tip(e.label(), "§7"+e.id());
                if (selected.active().equals(e.id())) hover.add(Component.literal("§bНа сервере"));
                if (selected.odyssey().equals(e.id())) hover.add(Component.literal("§7По умолчанию"));
                else if (selected.original().equals(e.id())) hover.add(Component.literal("§7Классика"));
            }
        }
        boolean scanning = !inventory && registry.hasNext();
        if (results.isEmpty()) label(g, scanning ? "Идёт поиск…" : "Нет подходящих блоков",
                split, gridY+9, right-split, MUTED);
        drawPager(g);
        boolean captured=StructureForms.active(machine.id())!=null;
        review.active = !captured && !changes.isEmpty();
        String status = notice;
        if (captured) status="Своя форма · меняйте выделением /projectshape";
        if (status.isEmpty()) status = changes.isEmpty() ? "Выберите позицию и блок"
                : "Черновик  ·  замен "+changes.size();
        label(g, status, left, footer+6, right-left-159, changes.isEmpty() ? MUTED : GOLD);
        if (inside(mx, my, left, footer, right-left-159, 20)) tip(status);
        if (scanning) g.fill(split,top+19,split+input.getWidth(),top+20,CYAN);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        panel(g, x,y,w,h);
        hover = null;
        String name = machine.tier()+"  /  "+machine.title();
        String title = switch (page) {
            case EDIT -> name;
            case MACHINES -> "Выбор мультиблока";
            case PRESETS -> "Материалы всей схемы";
            case REVIEW -> "Сверка  /  "+name;
            case DISCARD -> "Сбросить черновик?";
            case SAVING -> "Сохранение";
        };
        int tw = right-left-(page == Page.EDIT ? 156 : page == Page.MACHINES ? 99 : 30);
        label(g, title, left, y+13, tw, TEXT);
        if (inside(mx, my, left, y+7, tw, 20)) tip(name,"§7"+dimensions(machine));
        g.fill(left, y+32, right, y+33, RULE);
        g.fill(left, bottom+2, right, bottom+3, RULE);
        int span = right-left;
        switch (page) {
            case EDIT -> drawEdit(g,mx,my);
            case MACHINES -> drawMachines(g,mx,my);
            case PRESETS -> {
                int space = (bottom-top-20)/3;
                label(g, "Загрузить в черновик  /  "+name, left, top+2, span, CYAN);
                label(g, hasOdyssey() ? "Белая обшивка «Одиссеи»" : "Исходные материалы машины",
                        left+105, top+26, span-105, TEXT);
                label(g, hasOdyssey() ? "Прежние материалы корпуса" : "Нет второго набора для этой схемы",
                        left+105, top+26+space, span-105, hasOdyssey() ? TEXT : MUTED);
                label(g, "Отменить все замены", left+105, top+26+space*2, span-105, TEXT);
            }
            case REVIEW -> {
                label(g, "Только этот сервер. Блоки в мире не изменятся.", left, top, span, MUTED);
                label(g, "Прежние блоки подходят на тех же местах.", left, top+12, span, MUTED);
                drawList(g,mx,my,true);
            }
            case DISCARD -> {
                label(g, name, left, top+12, span, CYAN);
                label(g, "Несохранённых замен  ·  "+changes.size(), left, top+35, span, GOLD);
                label(g, switchingTo == null ? "Выйти из редактора без сохранения?" : "Открыть другую схему без сохранения?",
                        left, top+60, span, TEXT);
            }
            case SAVING -> label(g, "Ждём ответ сервера…", left, top+20, span, CYAN);
        }
        super.render(g,mx,my,delta);
        if (hover != null) g.renderComponentTooltip(font, hover, mx, my);
    }
}
