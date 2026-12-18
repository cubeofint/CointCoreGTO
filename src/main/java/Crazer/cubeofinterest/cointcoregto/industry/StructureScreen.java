package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

/** The server owns the wand selection. Import and version review live in StructureArchiveScreen. */
public final class StructureScreen extends Screen {
    private static final int CYAN = 0xff63e6ff, TILE = 0xff10233b, HOT = 0xff21436b;
    private static final String ZENITH = "project_zenith";
    private enum Section {
        WORKS("Машины"), LIFT("Зенит"), CUSTOM("Свои");
        final String label;
        Section(String label) { this.label = label; }

        static Section of(String id) {
            if (id.startsWith("project_custom_")) return CUSTOM;
            return id.startsWith(ZENITH) ? LIFT : WORKS;
        }
    }

    private record Entry(String id, String label, ItemStack icon, StructureForm active) {
        boolean module() { return id.startsWith(ZENITH + "_"); }
        boolean custom() { return Section.of(id) == Section.CUSTOM; }
    }

    private record Part(char code, String label, String id, ItemStack icon, int count) {}

    private final StructureForm draft;
    private final long revision;
    private final String token;
    private final List<Part> parts = new ArrayList<>();
    private final List<Entry> all = new ArrayList<>();
    private final List<Entry> machines = new ArrayList<>();
    private Section section = Section.WORKS;
    private Entry selected;
    private boolean confirming;
    private String name;
    private int total;
    private int x, y, w, h, left, right, footer, rowsY, pitch, capacity, page;
    private EditBox nameField;
    private Control prev, next, apply;
    private String exportMessage;
    private List<Component> tooltip;

    public StructureScreen(StructureForm draft, long revision, String token) {
        super(Component.literal(draft == null ? "Библиотека мультиблоков" : "Проверка новой формы"));
        this.draft = draft;
        this.revision = revision;
        this.token = token;
        if (draft == null) {
            for (String id : StructureForms.ids()) all.add(entry(id));
            selectSection(Section.WORKS);
        } else {
            selected = entry(draft.id());
            name = selected.active() == null ? "" : selected.active().name();
            describeParts();
        }
    }

    private static ItemStack icon(String id) {
        var block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        return block == null ? ItemStack.EMPTY : new ItemStack(block);
    }

    private static Entry entry(String id) {
        var active = StructureForms.active(id);
        var display = id.startsWith(ZENITH + "_") ? icon("cointcoregto:" + id) : StructureForms.definition(id).asStack();
        String label = active != null && Section.of(id) == Section.CUSTOM ? active.name() : StructureForms.title(id);
        return new Entry(id, label, display, active);
    }

    private void describeParts() {
        var counts = new HashMap<Character, Integer>();
        for (var aisle : draft.aisles()) for (String row : aisle) for (int i = 0; i < row.length(); i++) {
            char code = row.charAt(i);
            if (code == ' ' || code == '#') continue;
            total++;
            counts.merge(code, 1, Integer::sum);
        }
        counts.forEach((code, count) -> {
            boolean controller = code == 'X';
            String id = controller ? "cointcoregto:" + (selected.module() ? ZENITH : draft.id()) : draft.blocks().get(code);
            var stack = controller ? StructureForms.definition(draft.id()).asStack() : icon(id);
            String label = stack.isEmpty() ? id : ZenithProjection.materialName(stack).getString();
            parts.add(new Part(code, label, id, stack, count));
        });
        // Keep the anchor first, then the most-used materials.
        parts.sort(Comparator.comparing((Part p) -> p.code() != 'X')
                .thenComparing(Comparator.comparingInt(Part::count).reversed()).thenComparingInt(Part::code));
    }

    private void selectSection(Section next) {
        section = next;
        machines.clear();
        for (var entry : all) if (Section.of(entry.id()) == next) machines.add(entry);
        selected = machines.get(0);
        page = 0;
    }

    private Control button(String label, int l, int t, int width, boolean accent, Runnable action) {
        return addRenderableWidget(new Control(Component.literal(label), l, t, width, accent, action));
    }

    private void send(String operation, String argument, String value) {
        StructureNetwork.action(operation, argument, value, revision);
        super.onClose();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (nameField != null) nameField.tick(); }

    @Override public void onClose() {
        if (confirming) {
            confirming = false;
            rebuildWidgets();
        } else super.onClose();
    }

    @Override protected void init() {
        w = Math.min(592, width-10);
        h = Math.min(confirming ? 245 : 368, height-10);
        x = (width-w)/2;
        y = (height-h)/2;
        left = x+11;
        right = x+w-11;
        footer = y+h-29;
        button("×", right-21, y+7, 21, false, this::onClose);
        if (confirming) {
            button("Отмена", left, footer, 72, false, this::onClose);
            button(selected.custom() ? "Отключить" : "Восстановить", right-102, footer, 102, true,
                    () -> send("reset", selected.id(), ""));
            return;
        }
        if (draft == null) initLibrary();
        else initDraft();
        int room = footer-35-rowsY;
        pitch = Math.max(20, Math.min(27, room / Math.max(1, count())));
        capacity = Math.max(1, room / pitch);
        page = Math.min(lastPage(), draft == null ? machines.indexOf(selected) / capacity : page);
        prev = button("<", right-81, footer-28, 19, false, () -> turn(-1));
        next = button(">", right-19, footer-28, 19, false, () -> turn(1));
    }

    private void initLibrary() {
        if ("archive-v1".equals(token)) {
            button("JSON и история",right-210,y+7,101,true,
                    ()->minecraft.setScreen(new StructureArchiveScreen(this,selected.id(),revision)))
                    .setTooltip(Tooltip.create(Component.literal("Экспорт, импорт и откат выбранной машины")));
        }
        int tab = (right-left-8)/3;
        for (var s : Section.values()) button(s.label, left + s.ordinal()*(tab+4), y+35, tab, section == s, () -> {
            selectSection(s);
            rebuildWidgets();
        });
        button("Инструмент", right-104, y+7, 78, false, () -> send("wand", "", ""))
                .setTooltip(Tooltip.create(Component.literal("Получить инструмент выделения · /projectshape")));
        rowsY = y+62;
        int giveWidth = Math.min(138, (right-left)-170);
        button(selected.module() ? "Выдать ядро" : "Выдать контроллер", left, footer, giveWidth, true,
                () -> send("give", selected.id(), ""))
                .setTooltip(Tooltip.create(Component.literal(selected.label())));
        var view = button("3D-схема", left+giveWidth+5, footer, 73, false, () -> {
            if (selected.active() != null) preview(selected.active(), (char)0);
        });
        view.active = selected.active() != null;
        if (!view.active) view.setTooltip(Tooltip.create(Component.literal(
                selected.custom() ? "Сначала выделите и сохраните постройку." : "Заводская форма доступна в EMI.")));
        button(selected.custom() ? "Отключить" : "Заводская", right-82, footer, 82, false, () -> {
            confirming = true;
            rebuildWidgets();
        }).active = selected.active() != null;
    }

    private void initDraft() {
        rowsY = y+99;
        button("Экспорт JSON",right-121,y+7,95,false,()->{
            if (selected.custom() && name.isBlank()) {
                exportMessage="Сначала укажи название.";
                return;
            }
            try {
                var form=selected.custom() ? draft.named(name) : draft;
                var saved=StructureFiles.export(minecraft.gameDirectory.toPath(),StructureBlueprint.of(form.id(),form));
                exportMessage="Сохранено в cointcoregto/multiblocks";
                minecraft.player.sendSystemMessage(Component.literal("Схема · "+saved.getFileName()));
            } catch (java.io.IOException | RuntimeException e) {
                exportMessage="Не удалось сохранить JSON.";
            }
        }).setTooltip(Tooltip.create(Component.literal("Сохранить на компьютере без применения на сервере")));
        if (selected.custom()) {
            int start = left + (w < 430 ? 29 : (right-left)/2);
            nameField = addRenderableWidget(new EditBox(font, start, y+40, right-start-6, 18,
                    Component.literal("Название машины")));
            nameField.setMaxLength(40);
            nameField.setHint(Component.literal("Название машины"));
            nameField.setFilter(s -> s.codePoints().noneMatch(c -> c == 167 || Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT));
            nameField.setValue(name);
            nameField.setHighlightPos(0);
            nameField.setResponder(s -> {
                name = s;
                apply.active = !name.isBlank();
            });
            setInitialFocus(nameField);
        }
        button("Отмена", left, footer, 72, false, this::onClose);
        button("3D-схема", left+77, footer, 81, false, () -> preview(draft, (char)0));
        apply = button("Применить", right-94, footer, 94, true,
                () -> send("apply", token, selected.custom() ? name.strip() : ""));
        apply.active = !selected.custom() || !name.isBlank();
    }

    private void preview(StructureForm form, char highlight) {
        if (form == draft && selected.custom() && !name.isBlank()) form = draft.named(name);
        minecraft.setScreen(new PalettePreviewScreen(this, form, highlight));
    }

    private int count() { return draft == null ? machines.size() : parts.size(); }
    private int lastPage() { return Math.max(0, count()-1)/capacity; }

    private void turn(int by) {
        int target = Math.max(0, Math.min(lastPage(), page+by));
        if (target == page) return;
        page = target;
        if (draft == null) {
            selected = machines.get(page*capacity);
            rebuildWidgets();
        }
    }

    private int row(double mx, double my) {
        if (confirming || mx < left || mx >= right || my < rowsY || my >= rowsY+capacity*pitch) return -1;
        int index = page*capacity + (int)(my-rowsY)/pitch;
        return index < count() ? index : -1;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dy) {
        if (confirming) return super.mouseScrolled(mx, my, dy);
        turn(-(int)Math.signum(dy));
        return true;
    }

    @Override public boolean mouseClicked(double mx, double my, int key) {
        int index = row(mx,my);
        if (key == 0 && index >= 0) {
            if (draft == null) {
                selected = machines.get(index);
                rebuildWidgets();
            } else preview(draft, parts.get(index).code());
            return true;
        }
        return super.mouseClicked(mx,my,key);
    }

    private void label(GuiGraphics g, String text, int l, int t, int width, int color) {
        shortened(g, font, Component.literal(text), l, t, width, color);
    }

    private static String size(StructureForm shape) {
        return shape.width()+" × "+shape.height()+" × "+shape.depth();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        panel(g,x,y,w,h);
        tooltip = null;
        int titleWidth = right-left-(confirming ? 28 : draft!=null ? 127 : "archive-v1".equals(token) ? 216 : 110);
        label(g,confirming ? (selected.custom() ? "Отключить схему" : "Заводская форма") : getTitle().getString(),
                left,y+13,titleWidth,TEXT);
        g.fill(left,y+30,right,y+31,0xff284463);
        if (confirming) drawConfirmation(g);
        else {
            if (draft == null) drawLibrary(g, row(mx,my));
            else drawDraft(g, row(mx,my));
            prev.active = page > 0;
            next.active = page < lastPage();
            g.drawCenteredString(font, (page+1)+"/"+(lastPage()+1), right-40, footer-22,MUTED);
        }
        super.render(g,mx,my,delta);
        if (tooltip != null) g.renderComponentTooltip(font,tooltip,mx,my);
    }

    private void drawLibrary(GuiGraphics g, int hover) {
        boolean wide = w >= 455;
        for (int n = 0; n < capacity; n++) {
            int index = page*capacity+n;
            if (index >= count()) break;
            var e = machines.get(index);
            var form = e.active();
            int t = rowsY+pitch*n, cy = t+pitch/2-1;
            boolean custom = e.custom();
            g.fill(left,t,right,t+pitch-1,e == selected || index == hover ? HOT : TILE);
            if (e == selected) g.fill(left,t,left+2,t+pitch-1,CYAN);
            g.renderItem(e.icon(),left+6,cy-8);
            int statusX = right-(wide ? 182 : 71);
            String label = custom && form != null ? e.id().substring(e.id().length()-2)+"  ·  "+e.label() : e.label();
            label(g,label,left+28,cy-4,statusX-left-34,e == selected ? CYAN : TEXT);
            label(g,form != null ? "На сервере" : custom ? "Свободно" : "Заводская",
                    statusX,cy-4,69,form != null ? GREEN : MUTED);
            if (wide && form != null) label(g,size(form),statusX+82,cy-4,94,CYAN);
            if (index == hover) tooltip = List.of(Component.literal(e.label()),
                    Component.literal("§7cointcoregto:"+e.id()),
                    Component.literal(form == null ? "§bЛКМ · выбрать" : "§b"+size(form)+" · ЛКМ для выбора"));
        }
        String first = switch (section) {
            case WORKS -> wide ? "ЛКМ и ПКМ · углы постройки с контроллером и хэтчами." : "Углы постройки · ЛКМ и ПКМ";
            case LIFT -> wide ? "Без ядра · основание. Старшее ядро определяет модуль." : "Без ядра · база. С ядром · модуль.";
            case CUSTOM -> wide ? "ПКМ по контроллеру редактором рецептов." : "ПКМ редактором по контроллеру.";
        };
        String second = switch (section) {
            case WORKS -> wide ? "Shift + ЛКМ · очистить. Shift + ПКМ · библиотека." : "Shift + ПКМ · библиотека";
            case LIFT -> wide ? "После замены основания регистрируйте модули по порядку." : "Добавляйте модули по порядку.";
            case CUSTOM -> "/give @s cointcoregto:recipe_editor";
        };
        label(g,first,left,footer-29,right-left-88,TEXT);
        label(g,second,left,footer-15,right-left-88,section == Section.CUSTOM ? CYAN : MUTED);
    }

    private void drawDraft(GuiGraphics g, int hover) {
        boolean wide = w >= 430;
        card(g,left,y+36,right-left,43,true,false);
        g.renderItem(selected.icon(),left+6,y+41);
        if (wide || !selected.custom()) label(g,selected.label(),left+29,y+45,
                (selected.custom() ? (right-left)/2 : right-left)-34,CYAN);
        label(g,size(draft)+"    ·    Блоков "+total+"    ·    Групп "+parts.size(),left+7,y+64,right-left-14,TEXT);
        label(g,"Код",left+3,y+85,23,MUTED);
        label(g,"Блок",left+44,y+85,70,MUTED);
        int middle = left+(right-left)/2;
        if (wide) label(g,"ID",middle,y+85,60,MUTED);
        label(g,"Шт.",right-24,y+85,22,MUTED);
        for (int n = 0; n < capacity; n++) {
            int index = page*capacity+n;
            if (index >= count()) break;
            var p = parts.get(index);
            int t = rowsY+pitch*n, cy = t+pitch/2-1;
            g.fill(left,t,right,t+pitch-1,index == hover ? HOT : TILE);
            label(g,String.valueOf(p.code()),left+7,cy-4,16,p.code() == 'X' ? GOLD : CYAN);
            g.renderItem(p.icon(),left+24,cy-8);
            label(g,p.label(),left+44,cy-4,(wide ? middle : right-44)-left-50,TEXT);
            if (wide) label(g,p.id(),middle,cy-4,right-middle-47,MUTED);
            String number = Integer.toString(p.count());
            g.drawString(font,number,right-5-font.width(number),cy-4,CYAN,false);
            if (hover == index) tooltip = List.of(Component.literal(p.label()),Component.literal("§7"+p.id()),
                    Component.literal("§bЛКМ · подсветить в 3D"));
        }
        label(g,!apply.active ? "Введите название машины." : selected.active() == null ?
                        "Новая форма для этого сервера." : "Будет заменена текущая форма на сервере.",
                left,footer-29,right-left-88,GOLD);
        String hint = wide ? "Нажмите на строку, чтобы увидеть блоки в 3D." : "ЛКМ по строке · подсветить в 3D";
        if (ZENITH.equals(draft.id())) hint = draft.cabin()==null ? "Кабина по центру · СКМ до выделения для смещения"
                : "Ось от контроллера · "+draft.liftOrigin().subtract(draft.anchor()).toShortString();
        label(g,exportMessage==null ? hint : exportMessage,left,footer-15,right-left-88,MUTED);
    }

    private void drawConfirmation(GuiGraphics g) {
        g.renderItem(selected.icon(),left+4,y+47);
        label(g,selected.label(),left+29,y+51,right-left-34,CYAN);
        label(g,"cointcoregto:"+selected.id(),left+4,y+71,right-left-8,MUTED);
        String warning = selected.custom()
                ? "Машины остановятся. Схему можно вернуть через историю. Рецепты останутся у этого контроллера."
                : "Заводская форма снова появится в EMI и терминале для всех игроков этого сервера.";
        g.drawWordWrap(font,Component.literal(warning),left+4,y+97,right-left-8,GOLD);
        label(g,"Блоки в мире останутся на месте.",left+4,footer-30,right-left-8,TEXT);
    }
}
